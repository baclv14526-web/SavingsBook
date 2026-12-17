package com.example.savingsbook

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneId
import java.util.TimeZone

/** Tạo sự kiện nhắc tất toán trong Google Calendar (lịch mặc định trên điện thoại). */
object CalendarHelper {
    val PERMISSIONS = arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)

    fun hasPermission(ctx: Context): Boolean = PERMISSIONS.all {
        ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED
    }

    fun buildDescription(b: SavingsBook): String {
        val interest = b.expectedInterest
        return listOf(
            "Tên sổ: ${b.name}",
            "Số tiền gửi: ${Fmt.money(b.principal)}",
            "Lãi suất: ${b.interestRate}%/năm",
            "Lãi dự kiến: ${Fmt.money(interest)}",
            "Tổng tiền sau khi cộng lãi: ${Fmt.money(b.principal + interest)}",
            "Kỳ hạn: ${b.termMonths} tháng",
            "Loại sổ: ${b.type.label}"
        ).joinToString("\n")
    }

    /** 6:00 sáng ngày đến hạn theo múi giờ của máy. */
    private fun startMillis(b: SavingsBook): Long =
        LocalDate.ofEpochDay(b.maturityDate).atTime(6, 0)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** @return thông báo kết quả để hiển thị cho người dùng. */
    fun addMaturityEvent(ctx: Context, b: SavingsBook, bankName: String): String {
        return try {
            val start = startMillis(b)
            if (start < System.currentTimeMillis()) {
                return "Ngày đến hạn đã qua, không thể tạo nhắc lịch"
            }
            val calId = findCalendarId(ctx)
                ?: return "Không tìm thấy lịch nào để ghi. Hãy mở Google Calendar và đăng nhập tài khoản Google"

            val title = bankName
            val desc = buildDescription(b)
            if (exists(ctx, calId, title, start, desc)) {
                return "Sự kiện này đã có trong lịch"
            }

            val values = ContentValues().apply {
                put(Events.CALENDAR_ID, calId)
                put(Events.TITLE, title)
                put(Events.DESCRIPTION, desc)
                put(Events.DTSTART, start)
                put(Events.DTEND, start + 30 * 60 * 1000L)
                put(Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(Events.HAS_ALARM, 1)
            }
            val uri = ctx.contentResolver.insert(Events.CONTENT_URI, values)
                ?: return "Không tạo được sự kiện"
            val eventId = ContentUris.parseId(uri)

            // Thông báo đúng 6:00 sáng (0 phút trước giờ bắt đầu)
            ctx.contentResolver.insert(
                Reminders.CONTENT_URI,
                ContentValues().apply {
                    put(Reminders.EVENT_ID, eventId)
                    put(Reminders.MINUTES, 0)
                    put(Reminders.METHOD, Reminders.METHOD_ALERT)
                }
            )
            "Đã thêm vào lịch: ${Fmt.date(b.maturityDate)} lúc 06:00"
        } catch (e: SecurityException) {
            "Chưa được cấp quyền Lịch"
        } catch (e: Exception) {
            "Tạo sự kiện thất bại: ${e.message}"
        }
    }

    private fun findCalendarId(ctx: Context): Long? {
        val projection = arrayOf(Calendars._ID, Calendars.ACCOUNT_TYPE, Calendars.IS_PRIMARY)
        val selection =
            "${Calendars.CALENDAR_ACCESS_LEVEL} >= ${Calendars.CAL_ACCESS_CONTRIBUTOR} " +
                "AND ${Calendars.VISIBLE} = 1"
        var first: Long? = null
        var google: Long? = null
        ctx.contentResolver.query(Calendars.CONTENT_URI, projection, selection, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val type = c.getString(1)
                val primary = c.getInt(2) == 1
                if (first == null) first = id
                if (type == "com.google") {
                    if (primary) return id
                    if (google == null) google = id
                }
            }
        }
        return google ?: first
    }

    private fun exists(ctx: Context, calId: Long, title: String, start: Long, desc: String): Boolean {
        ctx.contentResolver.query(
            Events.CONTENT_URI,
            arrayOf(Events._ID),
            "${Events.CALENDAR_ID}=? AND ${Events.DTSTART}=? AND ${Events.TITLE}=? " +
                "AND ${Events.DESCRIPTION}=? AND ${Events.DELETED}=0",
            arrayOf(calId.toString(), start.toString(), title, desc),
            null
        )?.use { return it.count > 0 }
        return false
    }
}
