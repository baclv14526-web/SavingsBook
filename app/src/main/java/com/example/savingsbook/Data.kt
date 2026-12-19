package com.example.savingsbook

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Update
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import java.text.Collator
import java.time.LocalDate
import java.util.Locale

enum class BookType(val label: String) {
    PAPER("Sổ giấy"),
    ONLINE("Sổ online")
}

@Entity(tableName = "banks")
data class Bank(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(tableName = "books")
data class SavingsBook(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bankId: Long,
    val name: String,
    val type: BookType,
    val accountNumber: String = "",
    val principal: Long,          // tiền gốc (VND)
    val interestRate: Double,     // %/năm
    val termMonths: Int,          // kỳ hạn (tháng)
    val startDate: Long,          // epochDay
    val maturityDate: Long,       // epochDay
    val note: String = "",
    val settled: Boolean = false, // đã tất toán
    val deletedAt: Long? = null,  // != null => đang trong thùng rác
    val notifiedPre: Boolean = false,
    val notifiedDue: Boolean = false,
    @ColumnInfo(defaultValue = "0") val autoRenew: Boolean = false, // tự động gia hạn khi đến hạn
    @ColumnInfo(defaultValue = "0") val renewCount: Int = 0,        // số lần đã gia hạn
    @ColumnInfo(defaultValue = "''") val renewHistory: String = "" // mỗi dòng: lần,ngày gia hạn,ngày đáo hạn mới
) {
    /** Lãi dự kiến theo lãi đơn cuối kỳ. */
    val expectedInterest: Long
        get() = (principal * interestRate / 100.0 * termMonths / 12.0).toLong()
}

@Dao
interface AppDao {
    @Query("SELECT * FROM banks ORDER BY name COLLATE NOCASE")
    fun banks(): Flow<List<Bank>>

    @Query("SELECT * FROM banks")
    suspend fun banksOnce(): List<Bank>

    @Insert
    suspend fun insertBank(b: Bank): Long

    @Update
    suspend fun updateBank(b: Bank)

    @Delete
    suspend fun deleteBank(b: Bank)

    @Query("SELECT COUNT(*) FROM books WHERE bankId = :bankId")
    suspend fun bookCountForBank(bankId: Long): Int

    @Query("SELECT * FROM books WHERE deletedAt IS NULL ORDER BY settled, maturityDate")
    fun activeBooks(): Flow<List<SavingsBook>>

    @Query("SELECT * FROM books WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun trashBooks(): Flow<List<SavingsBook>>

    @Query("SELECT * FROM books")
    suspend fun allBooksOnce(): List<SavingsBook>

    @Insert
    suspend fun insertBook(b: SavingsBook): Long

    @Update
    suspend fun updateBook(b: SavingsBook)

    @Delete
    suspend fun deleteBook(b: SavingsBook)

    @Query("DELETE FROM books WHERE deletedAt IS NOT NULL AND deletedAt < :threshold")
    suspend fun purgeOlderThan(threshold: Long)

    @Query("SELECT * FROM books WHERE deletedAt IS NULL AND settled = 0 AND maturityDate <= :limitDay")
    suspend fun dueBooks(limitDay: Long): List<SavingsBook>

    @Query("DELETE FROM books")
    suspend fun clearBooks()

    @Query("DELETE FROM banks")
    suspend fun clearBanks()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBanks(list: List<Bank>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBooks(list: List<SavingsBook>)

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun bookById(id: Long): SavingsBook?

    @Query("SELECT * FROM books WHERE deletedAt IS NOT NULL AND deletedAt < :threshold")
    suspend fun expiredTrash(threshold: Long): List<SavingsBook>

    // ----- Lịch sử hoạt động -----
    @Insert
    suspend fun insertHistory(h: HistoryEntry)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistoryList(list: List<HistoryEntry>)

    @Query("SELECT * FROM history ORDER BY time, id")
    suspend fun allHistoryOnce(): List<HistoryEntry>

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("SELECT COUNT(*) FROM history WHERE (:type IS NULL OR type = :type)")
    suspend fun historyCount(type: String?): Int

    @Query("SELECT * FROM history WHERE (:type IS NULL OR type = :type) ORDER BY time DESC, id DESC LIMIT :limit OFFSET :offset")
    suspend fun historyPageDesc(type: String?, limit: Int, offset: Int): List<HistoryEntry>

    @Query("SELECT * FROM history WHERE (:type IS NULL OR type = :type) ORDER BY time ASC, id ASC LIMIT :limit OFFSET :offset")
    suspend fun historyPageAsc(type: String?, limit: Int, offset: Int): List<HistoryEntry>
}

@Database(entities = [Bank::class, SavingsBook::class, HistoryEntry::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext, AppDatabase::class.java, "savings.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
            }
    }
}

const val TRASH_DAYS = 30L
const val DAY_MS = 24L * 60 * 60 * 1000
const val HISTORY_PAGE_SIZE = 20

class Repository(private val db: AppDatabase) {
    private val dao = db.dao()

    val banks = dao.banks()
    val activeBooks = dao.activeBooks()
    val trashBooks = dao.trashBooks()

    // ───────── Lịch sử hoạt động ─────────

    suspend fun log(type: HistoryType, title: String, detail: String = "") =
        dao.insertHistory(
            HistoryEntry(time = System.currentTimeMillis(), type = type, title = title, detail = detail)
        )

    suspend fun historyPage(
        type: HistoryType?, newestFirst: Boolean, page: Int, pageSize: Int
    ): Pair<List<HistoryEntry>, Int> {
        val t = type?.name
        val total = dao.historyCount(t)
        val offset = page * pageSize
        val items = if (newestFirst) dao.historyPageDesc(t, pageSize, offset)
        else dao.historyPageAsc(t, pageSize, offset)
        return items to total
    }

    private suspend fun bankName(id: Long): String =
        dao.banksOnce().find { it.id == id }?.name.orEmpty()

    private fun describe(b: SavingsBook, bank: String): String =
        "$bank • ${b.type.label} • gốc ${Fmt.money(b.principal)} • lãi ${b.interestRate}%/năm" +
            " • ${b.termMonths} tháng • đáo hạn ${Fmt.date(b.maturityDate)}"

    private fun diff(o: SavingsBook, n: SavingsBook, oldBank: String, newBank: String): String {
        val c = mutableListOf<String>()
        if (o.name != n.name) c += "Tên: ${o.name} → ${n.name}"
        if (oldBank != newBank) c += "Ngân hàng: $oldBank → $newBank"
        if (o.type != n.type) c += "Loại: ${o.type.label} → ${n.type.label}"
        if (o.accountNumber != n.accountNumber) c += "Số sổ: ${o.accountNumber} → ${n.accountNumber}"
        if (o.principal != n.principal) c += "Gốc: ${Fmt.money(o.principal)} → ${Fmt.money(n.principal)}"
        if (o.interestRate != n.interestRate) c += "Lãi suất: ${o.interestRate}% → ${n.interestRate}%"
        if (o.termMonths != n.termMonths) c += "Kỳ hạn: ${o.termMonths} → ${n.termMonths} tháng"
        if (o.startDate != n.startDate) c += "Ngày gửi: ${Fmt.date(o.startDate)} → ${Fmt.date(n.startDate)}"
        if (o.autoRenew != n.autoRenew) c += "Tự động gia hạn: ${if (n.autoRenew) "bật" else "tắt"}"
        if (o.note != n.note) c += "Ghi chú đã thay đổi"
        return if (c.isEmpty()) "Không có thay đổi" else c.joinToString("; ")
    }

    // ───────── Ngân hàng ─────────

    suspend fun saveBank(b: Bank) {
        if (b.id == 0L) {
            dao.insertBank(b)
            log(HistoryType.ADD_BANK, b.name)
        } else {
            val old = dao.banksOnce().find { it.id == b.id }
            dao.updateBank(b)
            log(
                HistoryType.EDIT_BANK, b.name,
                if (old != null && old.name != b.name) "Đổi tên: ${old.name} → ${b.name}" else ""
            )
        }
    }

    /** @return false nếu ngân hàng còn sổ (kể cả trong thùng rác). */
    suspend fun deleteBank(b: Bank): Boolean {
        if (dao.bookCountForBank(b.id) > 0) return false
        dao.deleteBank(b)
        log(HistoryType.DELETE_BANK, b.name)
        return true
    }

    // ───────── Sổ tiết kiệm ─────────

    suspend fun saveBook(b: SavingsBook) {
        val maturity = LocalDate.ofEpochDay(b.startDate)
            .plusMonths(b.termMonths.toLong()).toEpochDay()
        val fixed = b.copy(maturityDate = maturity, notifiedPre = false, notifiedDue = false)
        val newBank = bankName(b.bankId)
        if (b.id == 0L) {
            dao.insertBook(fixed)
            log(HistoryType.ADD_BOOK, fixed.name, describe(fixed, newBank))
        } else {
            val old = dao.bookById(b.id)
            dao.updateBook(fixed)
            val detail = if (old != null) diff(old, fixed, bankName(old.bankId), newBank)
            else describe(fixed, newBank)
            log(HistoryType.EDIT_BOOK, fixed.name, detail)
        }
    }

    suspend fun setSettled(b: SavingsBook, settled: Boolean) {
        dao.updateBook(b.copy(settled = settled))
        val bank = bankName(b.bankId)
        if (settled) {
            log(
                HistoryType.SETTLE, b.name,
                describe(b, bank) + " • tổng nhận dự kiến ${Fmt.money(b.principal + b.expectedInterest)}"
            )
        } else {
            log(HistoryType.REOPEN, b.name, describe(b, bank))
        }
    }

    suspend fun moveToTrash(b: SavingsBook) {
        dao.updateBook(b.copy(deletedAt = System.currentTimeMillis()))
        log(HistoryType.TRASH, b.name, describe(b, bankName(b.bankId)))
    }

    suspend fun restore(b: SavingsBook) {
        dao.updateBook(b.copy(deletedAt = null))
        log(HistoryType.RESTORE, b.name, describe(b, bankName(b.bankId)))
    }

    suspend fun deleteForever(b: SavingsBook) {
        dao.deleteBook(b)
        log(HistoryType.DELETE_FOREVER, b.name, describe(b, bankName(b.bankId)))
    }

    /** Xóa vĩnh viễn các sổ nằm trong thùng rác quá 30 ngày và ghi vào lịch sử. */
    suspend fun purgeExpired() {
        val threshold = System.currentTimeMillis() - TRASH_DAYS * DAY_MS
        db.withTransaction {
            val expired = dao.expiredTrash(threshold)
            if (expired.isNotEmpty()) {
                val names = dao.banksOnce().associateBy { it.id }
                dao.purgeOlderThan(threshold)
                expired.forEach {
                    log(HistoryType.AUTO_PURGE, it.name, describe(it, names[it.bankId]?.name.orEmpty()))
                }
            }
        }
    }

    /**
     * Tự động gia hạn: 1 ngày sau ngày đáo hạn, nếu sổ chưa tất toán và đang bật "tự động gia hạn":
     *  - gốc mới = gốc cũ + lãi của kỳ vừa hết (lãi nhập gốc)
     *  - kỳ mới có cùng lãi suất và số tháng với kỳ trước, bắt đầu từ ngày đáo hạn cũ.
     * Nếu app không chạy qua nhiều kỳ, gia hạn bù từng kỳ và ghi từng lần vào lịch sử.
     * @return danh sách sổ vừa được gia hạn (ở trạng thái mới)
     */
    suspend fun renewDue(today: Long): List<SavingsBook> {
        val result = mutableListOf<SavingsBook>()
        val bankNames = dao.banksOnce().associateBy { it.id }
        // chỉ lấy sổ đã quá hạn ít nhất 1 ngày: maturityDate <= today - 1
        dao.dueBooks(today - 1).filter { it.autoRenew }.forEach { b ->
            var cur = b
            var guard = 0
            while (cur.maturityDate < today && guard++ < 1000) {
                val from = cur.maturityDate
                val newPrincipal = cur.principal + cur.expectedInterest
                val next = LocalDate.ofEpochDay(from).plusMonths(cur.termMonths.toLong()).toEpochDay()
                val n = cur.renewCount + 1
                val oldPrincipal = cur.principal
                cur = cur.copy(
                    principal = newPrincipal,
                    startDate = from,
                    maturityDate = next,
                    renewCount = n,
                    renewHistory = RenewLog.append(
                        cur.renewHistory,
                        RenewEntry(n, from + 1, next, oldPrincipal, newPrincipal)
                    ),
                    notifiedPre = false,
                    notifiedDue = false
                )
                log(
                    HistoryType.AUTO_RENEW, cur.name,
                    "Lần $n • ${bankNames[cur.bankId]?.name.orEmpty()} • gốc ${Fmt.money(oldPrincipal)} → " +
                        "${Fmt.money(newPrincipal)} • ${cur.interestRate}%/năm • ${cur.termMonths} tháng • " +
                        "đáo hạn mới ${Fmt.date(next)}"
                )
            }
            dao.updateBook(cur)
            result += cur
        }
        return result
    }

    // ───────── Sao lưu ─────────

    suspend fun snapshot(): BackupData =
        BackupData(dao.banksOnce(), dao.allBooksOnce(), dao.allHistoryOnce())

    suspend fun replaceAll(d: BackupData) {
        db.withTransaction {
            dao.clearBooks()
            dao.clearBanks()
            dao.insertBanks(d.banks)
            dao.insertBooks(d.books)
            // file sao lưu cũ không có lịch sử -> giữ nguyên lịch sử hiện tại
            if (d.history != null) {
                dao.clearHistory()
                dao.insertHistoryList(d.history)
            }
        }
    }
}

enum class SortOrder(val label: String) {
    NEWEST("Mới thêm nhất"),
    OLDEST("Cũ nhất"),
    MATURITY_SOON("Đáo hạn gần nhất"),
    MATURITY_FAR("Đáo hạn xa nhất"),
    AMOUNT_DESC("Số tiền lớn → nhỏ"),
    AMOUNT_ASC("Số tiền nhỏ → lớn"),
    RATE_DESC("Lãi suất cao nhất"),
    RATE_ASC("Lãi suất thấp nhất"),
    BANK_ASC("Ngân hàng A → Z"),
    BANK_DESC("Ngân hàng Z → A"),
    TERM_DESC("Kỳ hạn dài → ngắn"),
    TERM_ASC("Kỳ hạn ngắn → dài"),
    NAME_ASC("Tên sổ A → Z");

    fun comparator(bankNames: Map<Long, String>): Comparator<SavingsBook> {
        val collator = Collator.getInstance(Locale("vi", "VN"))
        val byMaturity = compareBy<SavingsBook> { it.maturityDate }
        val byBank = Comparator<SavingsBook> { x, y ->
            collator.compare(bankNames[x.bankId].orEmpty(), bankNames[y.bankId].orEmpty())
        }
        return when (this) {
            NEWEST -> compareByDescending<SavingsBook> { it.id }
            OLDEST -> compareBy<SavingsBook> { it.id }
            MATURITY_SOON -> byMaturity
            MATURITY_FAR -> compareByDescending<SavingsBook> { it.maturityDate }
            AMOUNT_DESC -> compareByDescending<SavingsBook> { it.principal }
            AMOUNT_ASC -> compareBy<SavingsBook> { it.principal }
            RATE_DESC -> compareByDescending<SavingsBook> { it.interestRate }.then(byMaturity)
            RATE_ASC -> compareBy<SavingsBook> { it.interestRate }.then(byMaturity)
            BANK_ASC -> byBank.then(byMaturity)
            BANK_DESC -> byBank.reversed().then(byMaturity)
            TERM_DESC -> compareByDescending<SavingsBook> { it.termMonths }.then(byMaturity)
            TERM_ASC -> compareBy<SavingsBook> { it.termMonths }.then(byMaturity)
            NAME_ASC -> compareBy<SavingsBook> { it.name.lowercase() }
        }
    }

    companion object {
        fun from(name: String?): SortOrder =
            values().firstOrNull { it.name == name } ?: MATURITY_SOON
    }
}

enum class BankSort(val label: String) {
    MOST_BOOKS("Nhiều sổ nhất"),
    FEWEST_BOOKS("Ít sổ nhất"),
    NAME_ASC("Tên A → Z"),
    NAME_DESC("Tên Z → A"),
    AMOUNT_DESC("Số tiền đang gửi nhiều → ít"),
    NEWEST("Mới thêm nhất"),
    OLDEST("Cũ nhất");

    companion object {
        fun from(name: String?): BankSort =
            values().firstOrNull { it.name == name } ?: MOST_BOOKS
    }
}

/**
 * Một lần gia hạn: số thứ tự, ngày gia hạn (epochDay), ngày đáo hạn mới (epochDay),
 * gốc trước và gốc sau khi cộng lãi (0 nếu là bản ghi cũ không có thông tin).
 */
data class RenewEntry(
    val count: Int,
    val date: Long,
    val newMaturity: Long,
    val oldPrincipal: Long = 0,
    val newPrincipal: Long = 0
)

object RenewLog {
    fun parse(s: String): List<RenewEntry> =
        s.lines().mapNotNull { line ->
            val p = line.split(",")
            val c = p.getOrNull(0)?.toIntOrNull()
            val d = p.getOrNull(1)?.toLongOrNull()
            val m = p.getOrNull(2)?.toLongOrNull()
            if (c == null || d == null || m == null) null
            else RenewEntry(
                c, d, m,
                p.getOrNull(3)?.toLongOrNull() ?: 0L,
                p.getOrNull(4)?.toLongOrNull() ?: 0L
            )
        }

    fun append(s: String, e: RenewEntry): String {
        val line = "${e.count},${e.date},${e.newMaturity},${e.oldPrincipal},${e.newPrincipal}"
        return if (s.isBlank()) line else s + "\n" + line
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE books ADD COLUMN autoRenew INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE books ADD COLUMN renewCount INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE books ADD COLUMN renewHistory TEXT NOT NULL DEFAULT ''")
    }
}

// ───────── Lịch sử hoạt động ─────────

enum class HistoryType(val label: String) {
    ADD_BOOK("Thêm sổ mới"),
    EDIT_BOOK("Sửa sổ"),
    AUTO_RENEW("Tự động gia hạn"),
    SETTLE("Tất toán sổ"),
    REOPEN("Mở lại sổ"),
    TRASH("Chuyển vào thùng rác"),
    RESTORE("Khôi phục sổ"),
    DELETE_FOREVER("Xóa vĩnh viễn"),
    AUTO_PURGE("Tự xóa khỏi thùng rác"),
    ADD_BANK("Thêm ngân hàng"),
    EDIT_BANK("Sửa ngân hàng"),
    DELETE_BANK("Xóa ngân hàng"),
    EXPORT("Xuất dữ liệu"),
    IMPORT("Nhập dữ liệu");

    companion object {
        fun from(name: String?): HistoryType? = values().firstOrNull { it.name == name }
    }
}

@Entity(tableName = "history")
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,            // epoch millis
    val type: HistoryType,
    val title: String,         // tên sổ / tên ngân hàng / tiêu đề thao tác
    val detail: String = ""    // mô tả chi tiết tại thời điểm xảy ra
)

/** Toàn bộ dữ liệu để sao lưu. history = null nghĩa là file cũ không có lịch sử. */
data class BackupData(
    val banks: List<Bank>,
    val books: List<SavingsBook>,
    val history: List<HistoryEntry>?
)

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `history` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`time` INTEGER NOT NULL, " +
                "`type` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, " +
                "`detail` TEXT NOT NULL)"
        )
    }
}
