@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.savingsbook

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import java.time.LocalDate

// ───────────────────────── Navigation ─────────────────────────

@Composable
fun AppNav(vm: MainViewModel = viewModel()) {
    val nav = rememberNavController()
    val snack = remember { SnackbarHostState() }
    val msg by vm.message.collectAsState()

    LaunchedEffect(msg) {
        msg?.let {
            snack.showSnackbar(it)
            vm.message.value = null
        }
    }

    Scaffold(snackbarHost = { SnackbarHost(snack) }) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") { HomeScreen(vm, nav) }
            composable(
                "book/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { e -> BookScreen(vm, e.arguments?.getLong("id") ?: 0L, nav) }
            composable("banks") { BanksScreen(vm, nav) }
            composable("trash") { TrashScreen(vm, nav) }
        }
    }
}

@Composable
private fun BackIcon(nav: NavController) {
    IconButton(onClick = { nav.popBackStack() }) {
        Icon(Icons.Default.ArrowBack, contentDescription = "Quay lại")
    }
}

// ───────────────────────── Home ─────────────────────────

@Composable
fun HomeScreen(vm: MainViewModel, nav: NavController) {
    val ctx = LocalContext.current
    val books by vm.books.collectAsState()
    val banks by vm.banks.collectAsState()
    val bankMap = remember(banks) { banks.associateBy { it.id } }
    var menu by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) vm.export(uri) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) pendingImport = uri }

    fun openSettings(intent: Intent) {
        try {
            ctx.startActivity(intent)
        } catch (e: Exception) {
            vm.message.value = "Không mở được màn hình cài đặt"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sổ tiết kiệm") },
                actions = {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Ngân hàng") }, onClick = {
                            menu = false; nav.navigate("banks")
                        })
                        DropdownMenuItem(text = { Text("Thùng rác") }, onClick = {
                            menu = false; nav.navigate("trash")
                        })
                        DropdownMenuItem(text = { Text("Xuất dữ liệu (.zip)") }, onClick = {
                            menu = false
                            exportLauncher.launch("sotietkiem_${LocalDate.now()}.zip")
                        })
                        DropdownMenuItem(text = { Text("Nhập dữ liệu (.zip)") }, onClick = {
                            menu = false
                            importLauncher.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/x-zip-compressed",
                                    "application/octet-stream"
                                )
                            )
                        })
                        DropdownMenuItem(text = { Text("Cài đặt thông báo") }, onClick = {
                            menu = false
                            openSettings(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                            )
                        })
                        DropdownMenuItem(text = { Text("Tối ưu pin (để nhắc đúng giờ)") }, onClick = {
                            menu = false
                            openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        })
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { nav.navigate("book/0") }) {
                Icon(Icons.Default.Add, contentDescription = "Thêm sổ")
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                val total = books.filter { !it.settled }.sumOf { it.principal }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Tổng gốc đang gửi", style = MaterialTheme.typography.labelLarge)
                        Text(
                            Fmt.money(total),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (books.isEmpty()) {
                item { Text("Chưa có sổ nào. Bấm nút + để thêm.", Modifier.padding(8.dp)) }
            }
            items(books, key = { it.id }) { b ->
                BookCard(b, bankMap[b.bankId]?.name ?: "—") { nav.navigate("book/${b.id}") }
            }
        }
    }

    pendingImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Nhập dữ liệu?") },
            text = { Text("Toàn bộ dữ liệu hiện tại (sổ, ngân hàng, thùng rác) sẽ bị thay thế bằng dữ liệu trong file.") },
            confirmButton = {
                TextButton(onClick = { vm.import(uri); pendingImport = null }) { Text("Nhập") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun BookCard(b: SavingsBook, bankName: String, onClick: () -> Unit) {
    val daysLeft = b.maturityDate - LocalDate.now().toEpochDay()
    val status = when {
        b.settled -> "Đã tất toán"
        daysLeft < 0 -> "Quá hạn ${-daysLeft} ngày"
        daysLeft == 0L -> "Đến hạn hôm nay"
        else -> "Còn $daysLeft ngày"
    }
    val urgent = !b.settled && daysLeft <= 3

    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    b.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    status,
                    color = if (urgent) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Text("$bankName • ${b.type.label}")
            Text("Gốc: ${Fmt.money(b.principal)} • ${b.interestRate}%/năm • ${b.termMonths} tháng")
            Text("Đến hạn: ${Fmt.date(b.maturityDate)} • Lãi dự kiến: ${Fmt.money(b.expectedInterest)}")
        }
    }
}

// ───────────────────────── Book form ─────────────────────────

@Composable
fun BookScreen(vm: MainViewModel, id: Long, nav: NavController) {
    val books by vm.books.collectAsState()
    val initial = if (id == 0L) null else books.find { it.id == id }
    if (id != 0L && initial == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        BookForm(vm, nav, initial)
    }
}

@Composable
private fun BookForm(vm: MainViewModel, nav: NavController, initial: SavingsBook?) {
    val ctx = LocalContext.current
    val banks by vm.banks.collectAsState()

    var bankId by remember { mutableStateOf(initial?.bankId) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var type by remember { mutableStateOf(initial?.type ?: BookType.PAPER) }
    var account by remember { mutableStateOf(initial?.accountNumber ?: "") }
    var principal by remember { mutableStateOf(initial?.principal?.toString() ?: "") }
    var rate by remember { mutableStateOf(initial?.interestRate?.toString() ?: "") }
    var term by remember { mutableStateOf(initial?.termMonths?.toString() ?: "") }
    var start by remember { mutableStateOf(initial?.startDate ?: LocalDate.now().toEpochDay()) }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var bankMenu by remember { mutableStateOf(false) }
    var confirmTrash by remember { mutableStateOf(false) }

    val effBankId = bankId ?: banks.firstOrNull()?.id
    val effBank = banks.find { it.id == effBankId }
    val principalV = principal.toLongOrNull()
    val rateV = rate.replace(',', '.').toDoubleOrNull()
    val termV = term.toIntOrNull()
    val maturity = if (termV != null && termV > 0)
        LocalDate.ofEpochDay(start).plusMonths(termV.toLong()).toEpochDay() else null
    val interest = if (principalV != null && rateV != null && termV != null)
        (principalV * rateV / 100.0 * termV / 12.0).toLong() else null

    fun pickDate() {
        val d = LocalDate.ofEpochDay(start)
        DatePickerDialog(
            ctx,
            { _, y, m, day -> start = LocalDate.of(y, m + 1, day).toEpochDay() },
            d.year, d.monthValue - 1, d.dayOfMonth
        ).show()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (initial == null) "Thêm sổ tiết kiệm" else "Sửa sổ tiết kiệm") },
                navigationIcon = { BackIcon(nav) }
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Ngân hàng
            if (banks.isEmpty()) {
                OutlinedButton(onClick = { nav.navigate("banks") }, modifier = Modifier.fillMaxWidth()) {
                    Text("Chưa có ngân hàng – bấm để thêm")
                }
            } else {
                Box {
                    OutlinedButton(onClick = { bankMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Ngân hàng: ${effBank?.name ?: "Chọn"}")
                    }
                    DropdownMenu(expanded = bankMenu, onDismissRequest = { bankMenu = false }) {
                        banks.forEach { b ->
                            DropdownMenuItem(text = { Text(b.name) }, onClick = {
                                bankId = b.id; bankMenu = false
                            })
                        }
                    }
                }
            }

            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Tên sổ") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                BookType.values().forEach { t ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { type = t }.padding(end = 16.dp)
                    ) {
                        RadioButton(selected = type == t, onClick = { type = t })
                        Text(t.label)
                    }
                }
            }

            OutlinedTextField(
                value = account, onValueChange = { account = it },
                label = { Text("Số sổ / số tài khoản (không bắt buộc)") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = principal,
                onValueChange = { principal = it.filter(Char::isDigit) },
                label = { Text("Tiền gốc (đ)") },
                supportingText = { if (principalV != null) Text(Fmt.money(principalV)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = rate,
                onValueChange = { rate = it.filter { c -> c.isDigit() || c == '.' || c == ',' } },
                label = { Text("Lãi suất (%/năm)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = term,
                onValueChange = { term = it.filter(Char::isDigit) },
                label = { Text("Kỳ hạn (tháng)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )

            OutlinedButton(onClick = { pickDate() }, modifier = Modifier.fillMaxWidth()) {
                Text("Ngày gửi: ${Fmt.date(start)}")
            }

            Text("Ngày đến hạn: ${maturity?.let { Fmt.date(it) } ?: "—"}")
            Text("Lãi dự kiến (lãi đơn): ${interest?.let { Fmt.money(it) } ?: "—"}")

            OutlinedTextField(
                value = note, onValueChange = { note = it },
                label = { Text("Ghi chú") }, modifier = Modifier.fillMaxWidth()
            )

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (name.isBlank() || effBankId == null || principalV == null || principalV <= 0 ||
                        rateV == null || termV == null || termV <= 0
                    ) {
                        vm.message.value = "Vui lòng nhập đủ: ngân hàng, tên sổ, tiền gốc, lãi suất, kỳ hạn"
                    } else {
                        val base = initial ?: SavingsBook(
                            bankId = effBankId, name = "", type = type, principal = 0,
                            interestRate = 0.0, termMonths = 1, startDate = start, maturityDate = 0
                        )
                        vm.saveBook(
                            base.copy(
                                bankId = effBankId, name = name.trim(), type = type,
                                accountNumber = account.trim(), principal = principalV,
                                interestRate = rateV, termMonths = termV,
                                startDate = start, note = note.trim()
                            )
                        )
                        nav.popBackStack()
                    }
                }
            ) { Text("Lưu") }

            if (initial != null) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { vm.setSettled(initial, !initial.settled); nav.popBackStack() }
                ) { Text(if (initial.settled) "Mở lại sổ (chưa tất toán)" else "Đánh dấu đã tất toán") }

                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    onClick = { confirmTrash = true }
                ) { Text("Chuyển vào thùng rác") }
            }
        }
    }

    if (confirmTrash && initial != null) {
        AlertDialog(
            onDismissRequest = { confirmTrash = false },
            title = { Text("Xóa sổ này?") },
            text = { Text("Sổ sẽ được giữ trong thùng rác $TRASH_DAYS ngày, bạn có thể khôi phục trong thời gian đó.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmTrash = false
                    vm.moveToTrash(initial)
                    nav.popBackStack()
                }) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { confirmTrash = false }) { Text("Hủy") } }
        )
    }
}

// ───────────────────────── Banks ─────────────────────────

@Composable
fun BanksScreen(vm: MainViewModel, nav: NavController) {
    val banks by vm.banks.collectAsState()
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Bank?>(null) }
    var deleting by remember { mutableStateOf<Bank?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Ngân hàng") }, navigationIcon = { BackIcon(nav) }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; showDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "Thêm ngân hàng")
            }
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (banks.isEmpty()) {
                item { Text("Chưa có ngân hàng. Bấm nút + để thêm.", Modifier.padding(8.dp)) }
            }
            items(banks, key = { it.id }) { b ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(b.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { editing = b; showDialog = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "Sửa")
                        }
                        IconButton(onClick = { deleting = b }) {
                            Icon(Icons.Default.Delete, contentDescription = "Xóa")
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        var text by remember(editing) { mutableStateOf(editing?.name ?: "") }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editing == null) "Thêm ngân hàng" else "Sửa ngân hàng") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("Tên ngân hàng") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (text.isNotBlank()) {
                        vm.saveBank((editing ?: Bank(name = "")).copy(name = text.trim()))
                        showDialog = false
                    }
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Hủy") } }
        )
    }

    deleting?.let { b ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Xóa ngân hàng \"${b.name}\"?") },
            text = { Text("Chỉ xóa được khi ngân hàng này không còn sổ nào (kể cả trong thùng rác).") },
            confirmButton = {
                TextButton(onClick = { vm.deleteBank(b); deleting = null }) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Hủy") } }
        )
    }
}

// ───────────────────────── Trash ─────────────────────────

@Composable
fun TrashScreen(vm: MainViewModel, nav: NavController) {
    val trash by vm.trash.collectAsState()
    val banks by vm.banks.collectAsState()
    val bankMap = remember(banks) { banks.associateBy { it.id } }
    var deleting by remember { mutableStateOf<SavingsBook?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Thùng rác") }, navigationIcon = { BackIcon(nav) }) }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { Text("Sổ trong thùng rác tự xóa vĩnh viễn sau $TRASH_DAYS ngày.") }
            if (trash.isEmpty()) item { Text("Thùng rác trống.", Modifier.padding(8.dp)) }
            items(trash, key = { it.id }) { b ->
                val left = TRASH_DAYS - (System.currentTimeMillis() - (b.deletedAt ?: 0L)) / DAY_MS
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(b.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${bankMap[b.bankId]?.name ?: "—"} • ${Fmt.money(b.principal)}")
                        Text("Tự xóa sau ${left.coerceAtLeast(0)} ngày")
                        Row {
                            TextButton(onClick = { vm.restore(b) }) { Text("Khôi phục") }
                            TextButton(onClick = { deleting = b }) { Text("Xóa vĩnh viễn") }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { b ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Xóa vĩnh viễn?") },
            text = { Text("Sổ \"${b.name}\" sẽ bị xóa và không thể khôi phục.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteForever(b); deleting = null }) { Text("Xóa") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Hủy") } }
        )
    }
}
