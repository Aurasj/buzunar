package ro.buzunar

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.time.*
import java.math.RoundingMode

@Entity
data class Entry(
    @PrimaryKey val id: String,
    val day: String,
    val kind: String,
    val cents: Long,
    val title: String,
    val category: String,
    val note: String = "",
    val parent: String = "",
    val due: String = "",
    val created: Long = System.currentTimeMillis()
) {
    val delta get() = when(kind) {
        "Expense", "Lent", "Paid" -> -cents
        else -> cents
    }
}
fun parseAmount(raw:String):Long? = runCatching {
    val s = raw.trim().replace(',', '.')
    require(Regex("[0-9]{1,10}([.][0-9]{1,2})?").matches(s))
    s.toBigDecimal().movePointRight(2).longValueExact()
}.getOrNull()
fun euro(cents:Long,rate:String) = cents.toBigDecimal().divide(rate.replace(',','.').toBigDecimal(),0,RoundingMode.HALF_UP).longValueExact()
fun List<Entry>.remaining(loan:Entry) = loan.cents - filter { it.parent == loan.id }.sumOf { it.cents }
fun List<Entry>.month(month:YearMonth) = filter { it.day.startsWith(month.toString()) }
fun List<Entry>.total(kind:String) = filter { it.kind == kind }.sumOf { it.cents }
fun List<Entry>.balance(month:YearMonth) = filter { it.day <= month.atEndOfMonth().toString() }.sumOf { it.delta }

fun List<Entry>.loanFlow() = filter { it.kind in setOf("Lent","Borrowed","Received","Paid") }.sumOf { it.delta }

fun List<Entry>.outstanding(kind:String, month:YearMonth):Long {
    val repayment = when(kind) {
        "Lent" -> "Received"
        "Borrowed" -> "Paid"
        else -> error("Unknown loan direction")
    }
    val cutoff = month.atEndOfMonth().toString()
    return sumOf {
        when {
            it.day > cutoff -> 0L
            it.kind == kind -> it.cents
            it.kind == repayment -> -it.cents
            else -> 0L
        }
    }
}

fun List<Entry>.validRepayment(loan:Entry, day:String, amount:Long, editingId:String?):Boolean {
    val paid = filter { it.parent == loan.id && it.id != editingId }.sumOf { it.cents }
    return day >= loan.day && amount > 0 && amount <= loan.cents - paid
}

@Entity
data class Receipt(@PrimaryKey val id:String)

val migration12=object:androidx.room.migration.Migration(1,2){
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
        db.execSQL("CREATE TABLE IF NOT EXISTS Receipt (id TEXT NOT NULL PRIMARY KEY)")
    }
}

@Dao
interface Journal {
    @Query("SELECT * FROM Entry ORDER BY day DESC, created DESC")
    fun watch(): Flow<List<Entry>>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row:Entry)
    @Delete suspend fun remove(row:Entry)
    @Query("SELECT * FROM Entry ORDER BY day, created") suspend fun snapshot():List<Entry>
    @Query("SELECT id FROM Receipt") suspend fun receipts():List<String>
    @Insert suspend fun mark(receipt:Receipt)
    @Transaction suspend fun ingest(rows:List<List<String>>):Batch {
        val batch=parseInbox(rows,receipts().toSet(),snapshot(),LocalDate.now())
        for(row in batch.entries){
            mark(Receipt(row.id))
            put(row)
        }
        return batch
    }
}
@Database(entities=[Entry::class, Receipt::class],version=2,exportSchema=false)
abstract class Ledger:RoomDatabase() {
    abstract fun journal():Journal
}
