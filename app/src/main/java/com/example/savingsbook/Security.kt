package com.example.savingsbook

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

const val PIN_LENGTH = 6

/**
 * Khóa ứng dụng bằng mã PIN 6 số (+ vân tay tùy chọn).
 * PIN không được lưu nguyên văn: chỉ lưu muối + băm PBKDF2.
 */
object AppLock {
    private const val PREFS = "security"
    private const val GRACE_MS = 30_000L      // quay lại app trong 30 giây thì không cần nhập lại
    private const val MAX_TRIES = 5           // sai 5 lần liên tiếp thì khóa tạm thời
    private const val LOCK_STEP_MS = 30_000L  // mỗi đợt sai thêm: khóa lâu hơn 30 giây

    var locked by mutableStateOf(false)
        private set
    var enabled by mutableStateOf(false)
        private set

    private var initialized = false
    private var stoppedAt = 0L

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hasPin(ctx: Context): Boolean = prefs(ctx).contains("hash")

    /** Gọi trong onCreate: lần đầu tiến trình chạy thì app ở trạng thái khóa nếu đã đặt PIN. */
    fun init(ctx: Context) {
        enabled = hasPin(ctx)
        if (!initialized) {
            initialized = true
            locked = enabled
        }
    }

    fun onBackground() {
        stoppedAt = SystemClock.elapsedRealtime()
    }

    fun onForeground() {
        if (enabled && !locked && stoppedAt != 0L &&
            SystemClock.elapsedRealtime() - stoppedAt > GRACE_MS
        ) {
            locked = true
        }
    }

    fun unlock() {
        locked = false
        stoppedAt = 0L
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 100_000, 256))
            .encoded

    fun setPin(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(ctx).edit()
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
            .putInt("fails", 0)
            .putLong("lockUntil", 0L)
            .apply()
        enabled = true
    }

    fun clear(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        enabled = false
        locked = false
    }

    fun isWeak(pin: String): Boolean =
        pin.all { it == pin[0] } || pin == "123456" || pin == "654321" || pin == "012345"

    fun lockoutRemainingSec(ctx: Context): Int {
        val left = prefs(ctx).getLong("lockUntil", 0L) - System.currentTimeMillis()
        return if (left > 0) ((left + 999) / 1000).toInt() else 0
    }

    fun attemptsLeft(ctx: Context): Int = MAX_TRIES - (prefs(ctx).getInt("fails", 0) % MAX_TRIES)

    fun failMessage(ctx: Context): String {
        val r = lockoutRemainingSec(ctx)
        return if (r > 0) "Nhập sai quá nhiều lần. Thử lại sau $r giây"
        else "Mã PIN không đúng. Còn ${attemptsLeft(ctx)} lần thử"
    }

    fun verify(ctx: Context, pin: String): Boolean {
        if (lockoutRemainingSec(ctx) > 0) return false
        val p = prefs(ctx)
        val saltS = p.getString("salt", null)
        val hashS = p.getString("hash", null)
        if (saltS == null || hashS == null) return false
        val expected = Base64.decode(hashS, Base64.NO_WRAP)
        val actual = hash(pin, Base64.decode(saltS, Base64.NO_WRAP))
        if (MessageDigest.isEqual(expected, actual)) {
            p.edit().putInt("fails", 0).putLong("lockUntil", 0L).apply()
            return true
        }
        val fails = p.getInt("fails", 0) + 1
        val e = p.edit().putInt("fails", fails)
        if (fails % MAX_TRIES == 0) {
            val level = minOf(fails / MAX_TRIES, 10)
            e.putLong("lockUntil", System.currentTimeMillis() + level * LOCK_STEP_MS)
        }
        e.apply()
        return false
    }

    fun biometricEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean("biometric", false)

    fun setBiometric(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("biometric", on).apply()
    }
}

object BiometricHelper {
    private const val AUTH = BiometricManager.Authenticators.BIOMETRIC_STRONG

    /** Máy có cảm biến vân tay và đã đăng ký ít nhất một vân tay. */
    fun available(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(activity: FragmentActivity, onSuccess: () -> Unit) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Mở khóa Sổ tiết kiệm")
            .setSubtitle("Dùng vân tay để đăng nhập")
            .setNegativeButtonText("Dùng mã PIN")
            .setAllowedAuthenticators(AUTH)
            .build()
        prompt.authenticate(info)
    }
}
