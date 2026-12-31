@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.savingsbook

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavController
import kotlinx.coroutines.delay

private val KEY_SIZE = 68.dp

@Composable
private fun KeyButton(label: String, enabled: Boolean, small: Boolean = false, onClick: () -> Unit) {
    val content = MaterialTheme.colorScheme.onSurface
    Column(
        Modifier.size(KEY_SIZE).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            label,
            style = if (small) MaterialTheme.typography.labelLarge else MaterialTheme.typography.headlineSmall,
            color = if (enabled) content else content.copy(alpha = 0.38f)
        )
    }
}

/** Bàn phím nhập PIN 6 số kiểu app ngân hàng. Tự gọi onPin khi nhập đủ 6 số. */
@Composable
fun PinPad(
    title: String,
    subtitle: String?,
    error: String?,
    enabled: Boolean,
    showBiometric: Boolean,
    onBiometric: () -> Unit,
    onCancel: (() -> Unit)?,
    onPin: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(pin) {
        if (pin.length == PIN_LENGTH) {
            onPin(pin)
            pin = ""
        }
    }

    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (subtitle != null) {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(PIN_LENGTH) { i ->
                Spacer(
                    Modifier.size(16.dp).clip(CircleShape).background(
                        if (i < pin.length) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            error ?: " ",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))

        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                row.forEach { d ->
                    KeyButton(d, enabled) { if (pin.length < PIN_LENGTH) pin += d }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            when {
                showBiometric -> KeyButton("Vân tay", enabled, small = true) { onBiometric() }
                onCancel != null -> KeyButton("Hủy", true, small = true) { onCancel() }
                else -> Spacer(Modifier.size(KEY_SIZE))
            }
            KeyButton("0", enabled) { if (pin.length < PIN_LENGTH) pin += "0" }
            KeyButton("⌫", enabled) { if (pin.isNotEmpty()) pin = pin.dropLast(1) }
        }
    }
}

/** Màn hình khóa phủ lên toàn bộ app. */
@Composable
fun LockScreen(activity: FragmentActivity, onExit: () -> Unit) {
    val ctx = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    var remaining by remember { mutableStateOf(AppLock.lockoutRemainingSec(ctx)) }
    val bio = remember { AppLock.biometricEnabled(ctx) && BiometricHelper.available(ctx) }

    BackHandler { onExit() }

    LaunchedEffect(remaining) {
        if (remaining > 0) {
            delay(1000)
            remaining = AppLock.lockoutRemainingSec(ctx)
        }
    }
    LaunchedEffect(Unit) {
        if (bio && remaining == 0) BiometricHelper.prompt(activity) { AppLock.unlock() }
    }

    Surface(Modifier.fillMaxSize()) {
        PinPad(
            title = "Sổ tiết kiệm",
            subtitle = if (remaining > 0) "Nhập sai quá nhiều lần. Thử lại sau $remaining giây"
            else "Nhập mã PIN để mở khóa",
            error = error,
            enabled = remaining == 0,
            showBiometric = bio,
            onBiometric = { BiometricHelper.prompt(activity) { AppLock.unlock() } },
            onCancel = null
        ) { pin ->
            if (AppLock.verify(ctx, pin)) {
                AppLock.unlock()
            } else {
                remaining = AppLock.lockoutRemainingSec(ctx)
                error = if (remaining > 0) null else AppLock.failMessage(ctx)
            }
        }
    }
}

private enum class Step { NONE, VERIFY_CHANGE, VERIFY_DISABLE, NEW, CONFIRM }

/** Màn hình Bảo mật: đặt / đổi / tắt PIN, bật tắt vân tay. */
@Composable
fun SecurityScreen(vm: MainViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val activity = ctx as? FragmentActivity
    val enabled = AppLock.enabled
    val bioAvailable = remember { BiometricHelper.available(ctx) }
    var biometric by remember { mutableStateOf(AppLock.biometricEnabled(ctx)) }
    var step by remember { mutableStateOf(Step.NONE) }
    var firstPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun reset() {
        step = Step.NONE
        firstPin = ""
        error = null
    }

    BackHandler(enabled = step != Step.NONE) { reset() }

    if (step != Step.NONE) {
        val (title, subtitle) = when (step) {
            Step.VERIFY_CHANGE -> "Đổi mã PIN" to "Nhập mã PIN hiện tại"
            Step.VERIFY_DISABLE -> "Tắt khóa ứng dụng" to "Nhập mã PIN hiện tại để xác nhận"
            Step.NEW -> (if (enabled) "Đổi mã PIN" else "Đặt mã PIN") to "Nhập mã PIN mới gồm $PIN_LENGTH số"
            else -> "Xác nhận mã PIN" to "Nhập lại mã PIN vừa đặt"
        }
        Surface(Modifier.fillMaxSize()) {
            PinPad(
                title = title, subtitle = subtitle, error = error,
                enabled = true, showBiometric = false, onBiometric = {},
                onCancel = { reset() }
            ) { pin ->
                when (step) {
                    Step.VERIFY_CHANGE -> {
                        if (AppLock.verify(ctx, pin)) {
                            step = Step.NEW; error = null
                        } else error = AppLock.failMessage(ctx)
                    }
                    Step.VERIFY_DISABLE -> {
                        if (AppLock.verify(ctx, pin)) {
                            AppLock.clear(ctx)
                            biometric = false
                            reset()
                            vm.message.value = "Đã tắt khóa ứng dụng"
                        } else error = AppLock.failMessage(ctx)
                    }
                    Step.NEW -> {
                        if (AppLock.isWeak(pin)) {
                            error = "Mã PIN quá dễ đoán, hãy chọn dãy số khác"
                        } else {
                            firstPin = pin; step = Step.CONFIRM; error = null
                        }
                    }
                    Step.CONFIRM -> {
                        if (pin == firstPin) {
                            AppLock.setPin(ctx, pin)
                            reset()
                            vm.message.value = "Đã đặt mã PIN. App sẽ yêu cầu mã PIN khi mở"
                        } else {
                            firstPin = ""; step = Step.NEW
                            error = "Mã PIN nhập lại không khớp, hãy thử lại"
                        }
                    }
                    else -> {}
                }
            }
        }
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Bảo mật") },
                    navigationIcon = {
                        IconButton(onClick = { nav.popBackStack() }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Quay lại")
                        }
                    }
                )
            }
        ) { pad ->
            Column(
                Modifier.padding(pad).padding(16.dp).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Khóa ứng dụng: " + if (enabled) "Đang bật" else "Đang tắt",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (enabled)
                                "App yêu cầu mã PIN mỗi lần mở và khi quay lại sau hơn 30 giây. Ảnh chụp màn hình và xem trước ở danh sách ứng dụng gần đây bị chặn."
                            else
                                "Đặt mã PIN $PIN_LENGTH số để bảo vệ dữ liệu sổ tiết kiệm, giống đăng nhập app ngân hàng.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                if (!enabled) {
                    Button(onClick = { step = Step.NEW }, modifier = Modifier.fillMaxWidth()) {
                        Text("Đặt mã PIN")
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = biometric,
                            enabled = bioAvailable && activity != null,
                            onCheckedChange = { want ->
                                if (want) {
                                    // xác nhận vân tay một lần trước khi bật
                                    activity?.let {
                                        BiometricHelper.prompt(it) {
                                            AppLock.setBiometric(ctx, true)
                                            biometric = true
                                        }
                                    }
                                } else {
                                    AppLock.setBiometric(ctx, false)
                                    biometric = false
                                }
                            }
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Mở khóa bằng vân tay")
                            Text(
                                if (bioAvailable) "Vẫn có thể dùng mã PIN khi vân tay không nhận được"
                                else "Máy chưa đăng ký vân tay hoặc không hỗ trợ. Hãy thêm vân tay trong Cài đặt của máy",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    OutlinedButton(onClick = { step = Step.VERIFY_CHANGE }, modifier = Modifier.fillMaxWidth()) {
                        Text("Đổi mã PIN")
                    }
                    OutlinedButton(
                        onClick = { step = Step.VERIFY_DISABLE },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) { Text("Tắt khóa ứng dụng") }
                }
            }
        }
    }
}
