package com.example.savingsbook

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Repository(AppDatabase.get(app))

    val banks = repo.banks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val books = repo.activeBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val trash = repo.trashBooks.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Kiểu sắp xếp danh sách sổ (được nhớ lại sau khi tắt app). */
    val sort = MutableStateFlow(SortOrder.from(prefs.getString("sort", null)))

    /** Kiểu sắp xếp danh sách ngân hàng (mặc định: nhiều sổ nhất trước). */
    val bankSort = MutableStateFlow(BankSort.from(prefs.getString("bank_sort", null)))

    fun setBankSort(s: BankSort) {
        bankSort.value = s
        prefs.edit().putString("bank_sort", s.name).apply()
    }

    fun setSort(s: SortOrder) {
        sort.value = s
        prefs.edit().putString("sort", s.name).apply()
    }

    /** Thông báo ngắn hiển thị bằng Snackbar. */
    val message = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch { repo.purgeExpired() }
    }

    private fun refreshReminders() = ReminderWorker.runNow(getApplication())

    fun saveBank(b: Bank) = viewModelScope.launch { repo.saveBank(b) }

    fun deleteBank(b: Bank) = viewModelScope.launch {
        if (!repo.deleteBank(b)) {
            message.value = "Không thể xóa: ngân hàng này còn sổ tiết kiệm (kể cả trong thùng rác)"
        }
    }

    fun saveBook(b: SavingsBook) = viewModelScope.launch {
        repo.saveBook(b)
        refreshReminders()
    }

    fun setSettled(b: SavingsBook, v: Boolean) = viewModelScope.launch { repo.setSettled(b, v) }

    fun moveToTrash(b: SavingsBook) = viewModelScope.launch {
        repo.moveToTrash(b)
        message.value = "Đã chuyển vào thùng rác (giữ $TRASH_DAYS ngày)"
    }

    fun restore(b: SavingsBook) = viewModelScope.launch {
        repo.restore(b)
        refreshReminders()
        message.value = "Đã khôi phục"
    }

    fun deleteForever(b: SavingsBook) = viewModelScope.launch { repo.deleteForever(b) }

    suspend fun historyPage(type: HistoryType?, newestFirst: Boolean, page: Int) =
        repo.historyPage(type, newestFirst, page, HISTORY_PAGE_SIZE)

    fun addToCalendar(b: SavingsBook, bankName: String) = viewModelScope.launch(Dispatchers.IO) {
        message.value = CalendarHelper.addMaturityEvent(getApplication(), b, bankName)
    }

    /** Xuất danh sách sổ (không gồm sổ trong thùng rác) ra file Excel, theo thứ tự đang chọn. */
    fun exportExcel(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val snap = repo.snapshot()
            val names = snap.banks.associate { it.id to it.name }
            val rows = snap.books.filter { it.deletedAt == null }
                .sortedWith(compareBy<SavingsBook> { it.settled }.then(sort.value.comparator(names)))
            ExcelExport.write(getApplication(), uri, rows, names)
            repo.log(HistoryType.EXPORT, "Xuất danh sách sổ ra file Excel", "${rows.size} sổ")
            message.value = "Đã xuất ${rows.size} sổ ra file Excel"
        } catch (e: Exception) {
            message.value = "Xuất Excel thất bại: ${e.message}"
        }
    }

    fun export(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val d = repo.snapshot()
            Backup.write(getApplication(), uri, d.banks, d.books, d.history ?: emptyList())
            val summary = "${d.books.size} sổ, ${d.banks.size} ngân hàng"
            repo.log(HistoryType.EXPORT, "Xuất dữ liệu ra file .zip", summary)
            message.value = "Đã xuất $summary"
        } catch (e: Exception) {
            message.value = "Xuất thất bại: ${e.message}"
        }
    }

    fun import(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val d = Backup.read(getApplication(), uri)
            repo.replaceAll(d)
            val summary = "${d.books.size} sổ, ${d.banks.size} ngân hàng"
            repo.log(HistoryType.IMPORT, "Nhập dữ liệu từ file .zip", summary)
            refreshReminders()
            message.value = "Đã nhập $summary"
        } catch (e: Exception) {
            message.value = "Nhập thất bại: ${e.message}"
        }
    }
}
