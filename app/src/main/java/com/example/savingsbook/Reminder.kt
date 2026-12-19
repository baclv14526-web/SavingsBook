package com.example.savingsbook

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Notifier {
    private const val CHANNEL = "maturity"

    fun createChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(
                CHANNEL, "Đến hạn tất toán", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Nhắc khi sổ tiết kiệm sắp/đã đến hạn tất toán"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, id: Int, title: String, text: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return false

        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC) // hiện đầy đủ trên màn hình khóa
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(ctx).notify(id, n)
        return true
    }
}

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val db = AppDatabase.get(applicationContext)
        val dao = db.dao()
        val repo = Repository(db)
        repo.purgeExpired()

        val today = LocalDate.now().toEpochDay()
        val banks = dao.banksOnce().associateBy { it.id }

        // Tự động gia hạn các sổ đến hạn (đã bật gạt "tự động gia hạn") trước khi nhắc tất toán.
        repo.renewDue(today).forEach { b ->
            Notifier.show(
                applicationContext, b.id.toInt() + 1_000_000,
                "Sổ \"${b.name}\" đã tự động gia hạn (lần ${b.renewCount})",
                "${banks[b.bankId]?.name.orEmpty()} • gốc mới ${Fmt.money(b.principal)} • đáo hạn mới ${Fmt.date(b.maturityDate)}"
            )
        }

        dao.dueBooks(today + 3).forEach { b ->
            val days = b.maturityDate - today
            val bank = banks[b.bankId]?.name.orEmpty()
            val info = "$bank • ${Fmt.money(b.principal)} • ${Fmt.date(b.maturityDate)}"
            when {
                days <= 0 && !b.notifiedDue -> {
                    val title = if (days == 0L) "Sổ \"${b.name}\" đến hạn tất toán hôm nay"
                    else "Sổ \"${b.name}\" đã quá hạn ${-days} ngày"
                    val body = if (days == 0L && b.autoRenew)
                        "$info • Nếu chưa tất toán, sổ sẽ tự gia hạn (gốc + lãi) vào ngày mai"
                    else info
                    if (Notifier.show(applicationContext, b.id.toInt(), title, body)) {
                        dao.updateBook(b.copy(notifiedDue = true, notifiedPre = true))
                    }
                }
                days in 1..3 && !b.notifiedPre -> {
                    val shown = Notifier.show(
                        applicationContext, b.id.toInt(),
                        "Sổ \"${b.name}\" còn $days ngày nữa đến hạn", info
                    )
                    if (shown) dao.updateBook(b.copy(notifiedPre = true))
                }
            }
        }
        return Result.success()
    }

    companion object {
        /** Kiểm tra mỗi ngày lúc 8:00. */
        fun schedule(ctx: Context) {
            val now = LocalDateTime.now()
            var next = now.toLocalDate().atTime(8, 0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delay = Duration.between(now, next).toMillis()
            val req = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniquePeriodicWork("maturity_daily", ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        /** Kiểm tra ngay (khi mở app, sau khi thêm/sửa/nhập dữ liệu). */
        fun runNow(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "maturity_now", ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ReminderWorker>().build()
            )
        }
    }
}
