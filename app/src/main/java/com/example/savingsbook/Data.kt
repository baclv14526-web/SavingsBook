package com.example.savingsbook

import android.content.Context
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
    val notifiedDue: Boolean = false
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
}

@Database(entities = [Bank::class, SavingsBook::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext, AppDatabase::class.java, "savings.db"
                ).build().also { instance = it }
            }
    }
}

const val TRASH_DAYS = 30L
const val DAY_MS = 24L * 60 * 60 * 1000

class Repository(private val db: AppDatabase) {
    private val dao = db.dao()

    val banks = dao.banks()
    val activeBooks = dao.activeBooks()
    val trashBooks = dao.trashBooks()

    suspend fun saveBank(b: Bank) {
        if (b.id == 0L) dao.insertBank(b) else dao.updateBank(b)
    }

    /** @return false nếu ngân hàng còn sổ (kể cả trong thùng rác). */
    suspend fun deleteBank(b: Bank): Boolean {
        if (dao.bookCountForBank(b.id) > 0) return false
        dao.deleteBank(b)
        return true
    }

    suspend fun saveBook(b: SavingsBook) {
        val maturity = LocalDate.ofEpochDay(b.startDate)
            .plusMonths(b.termMonths.toLong()).toEpochDay()
        val fixed = b.copy(maturityDate = maturity, notifiedPre = false, notifiedDue = false)
        if (b.id == 0L) dao.insertBook(fixed) else dao.updateBook(fixed)
    }

    suspend fun setSettled(b: SavingsBook, settled: Boolean) =
        dao.updateBook(b.copy(settled = settled))

    suspend fun moveToTrash(b: SavingsBook) =
        dao.updateBook(b.copy(deletedAt = System.currentTimeMillis()))

    suspend fun restore(b: SavingsBook) =
        dao.updateBook(b.copy(deletedAt = null))

    suspend fun deleteForever(b: SavingsBook) = dao.deleteBook(b)

    suspend fun purgeExpired() =
        dao.purgeOlderThan(System.currentTimeMillis() - TRASH_DAYS * DAY_MS)

    suspend fun snapshot(): Pair<List<Bank>, List<SavingsBook>> =
        dao.banksOnce() to dao.allBooksOnce()

    suspend fun replaceAll(banks: List<Bank>, books: List<SavingsBook>) {
        db.withTransaction {
            dao.clearBooks()
            dao.clearBanks()
            dao.insertBanks(banks)
            dao.insertBooks(books)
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
