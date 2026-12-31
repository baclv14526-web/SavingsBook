@file:OptIn(ExperimentalMaterial3Api::class)

package com.example.savingsbook

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import java.text.Collator
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.delay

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

    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val tabs = listOf(
        Triple("home", "Sổ tiết kiệm", R.drawable.ic_tab_savings),
        Triple("banks", "Ngân hàng", R.drawable.ic_tab_bank),
        Triple("stats", "Thống kê", R.drawable.ic_tab_stats),
        Triple("history", "Lịch sử", R.drawable.ic_tab_history)
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            if (route == "home" || route == "banks" || route == "stats" || route == "history") {
                NavigationBar {
                    tabs.forEach { (r, label, icon) ->
                        NavigationBarItem(
                            selected = route == r,
                            onClick = {
                                nav.navigate(r) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(painterResource(icon), contentDescription = label) },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad)) {
            composable("home") { HomeScreen(vm, nav) }
            composable(
                "book/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType })
            ) { e -> BookScreen(vm, e.arguments?.getLong("id") ?: 0L, nav) }
            composable("banks") { BanksScreen(vm, nav) }
            composable("stats") { StatsScreen(vm) }
            composable("history") { HistoryScreen(vm) }
            composable("security") { SecurityScreen(vm, nav) }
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
    val sort by vm.sort.collectAsState()
    val bankMap = remember(banks) { banks.associateBy { it.id } }
    // Sổ đã tất toán luôn nằm cuối, các sổ còn lại sắp theo kiểu đã chọn.
    val bankNames = remember(banks) { banks.associate { it.id to it.name } }
    val sortedBooks = remember(books, sort, bankNames) {
        books.sortedWith(compareBy<SavingsBook> { it.settled }.then(sort.comparator(bankNames)))
    }
    val listState = rememberLazyListState()
    var loading by remember { mutableStateOf(false) }
    var initialized by remember { mutableStateOf(false) }
    var typeFilter by rememberSaveable { mutableStateOf("ALL") }
    val paperCount = books.count { it.type == BookType.PAPER }
    val onlineCount = books.size - paperCount
    val shownBooks = remember(sortedBooks, typeFilter) {
        when (typeFilter) {
            "PAPER" -> sortedBooks.filter { it.type == BookType.PAPER }
            "ONLINE" -> sortedBooks.filter { it.type == BookType.ONLINE }
            else -> sortedBooks
        }
    }
    // Mỗi lần đổi bộ lọc/kiểu sắp xếp: hiện vòng xoay ngắn rồi đưa danh sách về đầu trang.
    LaunchedEffect(sort, typeFilter) {
        if (initialized) {
            loading = true
            delay(450)
            listState.scrollToItem(0)
            loading = false
        }
        initialized = true
    }
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var showTotal by rememberSaveable { mutableStateOf(false) } // mặc định ẩn
    var pendingImport by remember { mutableStateOf<Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) vm.export(uri) }

    val excelLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ExcelExport.MIME)
    ) { uri -> if (uri != null) vm.exportExcel(uri) }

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
                    // Nút sắp xếp
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(painterResource(R.drawable.ic_sort), contentDescription = "Sắp xếp")
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            SortOrder.values().forEach { s ->
                                DropdownMenuItem(
                                    text = { Text((if (s == sort) "✓  " else "     ") + s.label) },
                                    onClick = { sortMenu = false; vm.setSort(s) }
                                )
                            }
                        }
                    }
                    // Menu chính
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Xuất Excel (.xlsx)") }, onClick = {
                                menu = false
                                excelLauncher.launch("sotietkiem_${LocalDate.now()}.xlsx")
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
                            DropdownMenuItem(text = { Text("Bảo mật (PIN / vân tay)") }, onClick = {
                                menu = false; nav.navigate("security")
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
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { nav.navigate("book/0") }) {
                Icon(Icons.Default.Add, contentDescription = "Thêm sổ")
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "ALL" to "Tất cả (${books.size})",
                "PAPER" to "Sổ giấy ($paperCount)",
                "ONLINE" to "Online ($onlineCount)"
            ).forEach { (key, label) ->
                FilterChip(
                    selected = typeFilter == key,
                    onClick = { typeFilter = key },
                    label = { Text(label) }
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                // Tổng tiền theo bộ lọc đang chọn: Tất cả / Sổ giấy / Online
                val total = shownBooks.filter { !it.settled }.sumOf { it.principal }
                val totalLabel = when (typeFilter) {
                    "PAPER" -> "Tổng gốc đang gửi • Sổ giấy"
                    "ONLINE" -> "Tổng gốc đang gửi • Sổ online"
                    else -> "Tổng gốc đang gửi • Tất cả"
                }
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(totalLabel, style = MaterialTheme.typography.labelLarge)
                            Text(
                                if (showTotal) Fmt.money(total) else "******",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        IconButton(onClick = { showTotal = !showTotal }) {
                            Icon(
                                painterResource(
                                    if (showTotal) R.drawable.ic_visibility_off else R.drawable.ic_visibility
                                ),
                                contentDescription = if (showTotal) "Ẩn số tiền" else "Hiện số tiền"
                            )
                        }
                    }
                }
            }
            item {
                Text(
                    "Sắp xếp: ${sort.label}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            if (books.isEmpty()) {
                item { Text("Chưa có sổ nào. Bấm nút + để thêm.", Modifier.padding(8.dp)) }
            }
            if (books.isNotEmpty() && shownBooks.isEmpty()) {
                item { Text("Không có sổ thuộc loại này.", Modifier.padding(8.dp)) }
            }
            itemsIndexed(shownBooks, key = { _, b -> b.id }) { index, b ->
                BookCard(index + 1, b, bankMap[b.bankId]?.name ?: "—") { nav.navigate("book/${b.id}") }
            }
        }
        if (loading) {
            Box(
                Modifier.fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }
        }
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
private fun BookCard(number: Int, b: SavingsBook, bankName: String, onClick: () -> Unit) {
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
                    "$number. ${b.name}",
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
            Text("${b.interestRate}%/năm • ${b.termMonths} tháng • Đến hạn: ${Fmt.date(b.maturityDate)}")
            Text("Gốc: ${Fmt.money(b.principal)} • Lãi: ${Fmt.money(b.expectedInterest)}")
            Text(
                "Tổng khi đến hạn: ${Fmt.money(b.principal + b.expectedInterest)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            if (b.autoRenew) {
                Text(
                    "Tự động gia hạn: Bật",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (b.renewCount > 0) {
                val last = RenewLog.parse(b.renewHistory).lastOrNull()
                Text(
                    "Lịch sử gia hạn: ${b.renewCount} lần" +
                        (last?.let { " • gần nhất ${Fmt.date(it.date)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall
                )
            }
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
    var addCal by remember { mutableStateOf(initial == null) } // sổ mới: mặc định tạo nhắc lịch
    var autoRenew by remember { mutableStateOf(initial?.autoRenew ?: false) }

    val effBankId = bankId ?: banks.firstOrNull()?.id
    val effBank = banks.find { it.id == effBankId }
    val principalV = principal.toLongOrNull()
    val rateV = rate.replace(',', '.').toDoubleOrNull()
    val termV = term.toIntOrNull()
    val maturity = if (termV != null && termV > 0)
        LocalDate.ofEpochDay(start).plusMonths(termV.toLong()).toEpochDay() else null
    val interest = if (principalV != null && rateV != null && termV != null)
        (principalV * rateV / 100.0 * termV / 12.0).toLong() else null

    fun addToCalendar() {
        if (initial == null) return
        val bankName = banks.find { it.id == initial.bankId }?.name ?: initial.name
        vm.addToCalendar(initial, bankName)
    }

    val calendarPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) addToCalendar()
        else vm.message.value = "Cần cấp quyền Lịch để tạo sự kiện"
    }

    val formOk = name.isNotBlank() && effBankId != null && principalV != null && principalV > 0 &&
        rateV != null && termV != null && termV > 0

    fun doSave() {
        if (name.isBlank() || effBankId == null || principalV == null || principalV <= 0 ||
            rateV == null || termV == null || termV <= 0
        ) {
            vm.message.value = "Vui lòng nhập đủ: ngân hàng, tên sổ, tiền gốc, lãi suất, kỳ hạn"
            return
        }
        val base = initial ?: SavingsBook(
            bankId = effBankId, name = "", type = type, principal = 0,
            interestRate = 0.0, termMonths = 1, startDate = start, maturityDate = 0
        )
        val toSave = base.copy(
            bankId = effBankId, name = name.trim(), type = type,
            accountNumber = account.trim(), principal = principalV,
            interestRate = rateV, termMonths = termV,
            startDate = start, note = note.trim(), autoRenew = autoRenew
        )
        vm.saveBook(toSave)
        if (addCal && !toSave.settled) {
            val maturityDay = LocalDate.ofEpochDay(start).plusMonths(termV.toLong()).toEpochDay()
            vm.addToCalendar(
                toSave.copy(maturityDate = maturityDay),
                banks.find { it.id == effBankId }?.name ?: toSave.name
            )
        }
        nav.popBackStack()
    }

    val savePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (!result.values.all { it }) {
            addCal = false
            vm.message.value = "Chưa cấp quyền Lịch: sổ vẫn được lưu nhưng không tạo nhắc lịch"
        }
        doSave()
    }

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

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Ngày đến hạn: ${maturity?.let { Fmt.date(it) } ?: "—"}")
                    Text("Lãi dự kiến (lãi đơn): ${interest?.let { Fmt.money(it) } ?: "—"}")
                    Text(
                        "Tổng tiền khi đến hạn (gốc + lãi)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        if (principalV != null && interest != null) Fmt.money(principalV + interest) else "—",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            OutlinedTextField(
                value = note, onValueChange = { note = it },
                label = { Text("Ghi chú") }, modifier = Modifier.fillMaxWidth()
            )

            if (initial != null && initial.renewCount > 0) {
                val entries = RenewLog.parse(initial.renewHistory).reversed()
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "Lịch sử gia hạn sổ",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text("Đã gia hạn ${initial.renewCount} lần")
                        entries.forEach { e ->
                            Text(
                                "Lần ${e.count} • ${Fmt.date(e.date)}" +
                                    (if (e.newPrincipal > 0)
                                        ": gốc ${Fmt.money(e.oldPrincipal)} → ${Fmt.money(e.newPrincipal)},"
                                    else " →") +
                                    " đáo hạn mới ${Fmt.date(e.newMaturity)}",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                    }
                }
            }

            if (initial?.settled != true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = autoRenew, onCheckedChange = { autoRenew = it })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Tự động gia hạn khi đến hạn")
                        Text(
                            "Sau ngày đáo hạn 1 ngày mà chưa tất toán, app tự gia hạn: gốc mới = gốc + lãi kỳ trước, giữ nguyên lãi suất và số tháng, rồi ghi vào lịch sử gia hạn",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            if (initial?.settled != true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = addCal, onCheckedChange = { addCal = it })
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Tạo nhắc trong Google Calendar khi lưu")
                        Text(
                            "Sự kiện lúc 6:00 sáng ngày đến hạn, tên = tên ngân hàng",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (formOk && addCal && initial?.settled != true && !CalendarHelper.hasPermission(ctx)) {
                        savePermLauncher.launch(CalendarHelper.PERMISSIONS)
                    } else {
                        doSave()
                    }
                }
            ) { Text("Lưu") }

            if (initial != null) {
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { vm.setSettled(initial, !initial.settled); nav.popBackStack() }
                ) { Text(if (initial.settled) "Mở lại sổ (chưa tất toán)" else "Đánh dấu đã tất toán") }

                if (!initial.settled) {
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (CalendarHelper.hasPermission(ctx)) addToCalendar()
                            else calendarPermLauncher.launch(CalendarHelper.PERMISSIONS)
                        }
                    ) { Text("Thêm nhắc vào Google Calendar") }
                }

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
    val books by vm.books.collectAsState()
    val bankSort by vm.bankSort.collectAsState()
    var bankSortMenu by remember { mutableStateOf(false) }
    val sortedBanks = remember(banks, books, bankSort) {
        val collator = Collator.getInstance(Locale("vi", "VN"))
        val nameAsc = Comparator<Bank> { a, b -> collator.compare(a.name, b.name) }
        val count = books.groupingBy { it.bankId }.eachCount()
        val amount = books.filter { !it.settled }
            .groupBy { it.bankId }.mapValues { e -> e.value.sumOf { it.principal } }
        val cmp: Comparator<Bank> = when (bankSort) {
            BankSort.MOST_BOOKS -> compareByDescending<Bank> { count[it.id] ?: 0 }.then(nameAsc)
            BankSort.FEWEST_BOOKS -> compareBy<Bank> { count[it.id] ?: 0 }.then(nameAsc)
            BankSort.NAME_ASC -> nameAsc
            BankSort.NAME_DESC -> nameAsc.reversed()
            BankSort.AMOUNT_DESC -> compareByDescending<Bank> { amount[it.id] ?: 0L }.then(nameAsc)
            BankSort.NEWEST -> compareByDescending<Bank> { it.id }
            BankSort.OLDEST -> compareBy<Bank> { it.id }
        }
        banks.sortedWith(cmp)
    }
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Bank?>(null) }
    var deleting by remember { mutableStateOf<Bank?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ngân hàng") },
                actions = {
                    Box {
                        IconButton(onClick = { bankSortMenu = true }) {
                            Icon(painterResource(R.drawable.ic_sort), contentDescription = "Sắp xếp")
                        }
                        DropdownMenu(
                            expanded = bankSortMenu,
                            onDismissRequest = { bankSortMenu = false }
                        ) {
                            BankSort.values().forEach { s ->
                                DropdownMenuItem(
                                    text = { Text((if (s == bankSort) "✓  " else "     ") + s.label) },
                                    onClick = { bankSortMenu = false; vm.setBankSort(s) }
                                )
                            }
                        }
                    }
                }
            )
        },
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
            item {
                Text(
                    "Tổng số: ${banks.size} ngân hàng • ${bankSort.label}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            if (banks.isEmpty()) {
                item { Text("Chưa có ngân hàng. Bấm nút + để thêm.", Modifier.padding(8.dp)) }
            }
            itemsIndexed(sortedBanks, key = { _, b -> b.id }) { index, b ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${index + 1}.",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.width(36.dp)
                        )
                        Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                            Text(b.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${books.count { it.bankId == b.id }} sổ",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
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
