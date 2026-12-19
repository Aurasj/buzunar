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

@Entity
data class Plan(@PrimaryKey val id:String, val title:String, val category:String, val kind:String,
    val cents:Long, val start:String, val frequency:String, val step:Int=0, val paused:Boolean=false) {
    fun date(index:Int=step):LocalDate {
        val anchor=LocalDate.parse(start)
        val n=index.toLong()
        return when(frequency){
            "Daily"->anchor.plusDays(n)
            "Weekly"->anchor.plusWeeks(n)
            "Monthly"->anchor.plusMonths(n)
            "Yearly"->anchor.plusYears(n)
            else->error("Invalid frequency")
        }
    }
    fun after(today:LocalDate):Plan{
        var i=step
        while(date(i)<today)i++
        return copy(step=i,paused=false)
    }
}
@Entity
data class Category(@PrimaryKey val name:String,val kind:String,val icon:String,val color:Int)

val migration23=object:androidx.room.migration.Migration(2,3){
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
        db.execSQL("CREATE TABLE Plan (id TEXT NOT NULL PRIMARY KEY,title TEXT NOT NULL,category TEXT NOT NULL,kind TEXT NOT NULL,cents INTEGER NOT NULL,start TEXT NOT NULL,frequency TEXT NOT NULL,step INTEGER NOT NULL,paused INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE Category (name TEXT NOT NULL PRIMARY KEY,kind TEXT NOT NULL,icon TEXT NOT NULL,color INTEGER NOT NULL)")
    }
}

@Entity
data class Pending(@PrimaryKey val key:String,@Embedded(prefix="p_") val item:Entry)

val migration34=object:androidx.room.migration.Migration(3,4){
    override fun migrate(db:androidx.sqlite.db.SupportSQLiteDatabase){
        db.execSQL("""CREATE TABLE IF NOT EXISTS Pending (
            `key` TEXT NOT NULL PRIMARY KEY, p_id TEXT NOT NULL, p_day TEXT NOT NULL,
            p_kind TEXT NOT NULL, p_cents INTEGER NOT NULL, p_title TEXT NOT NULL,
            p_category TEXT NOT NULL, p_note TEXT NOT NULL, p_parent TEXT NOT NULL,
            p_due TEXT NOT NULL, p_created INTEGER NOT NULL)""")
    }
}

data class Archive(val rows:List<Entry>,val seen:List<String>,val plans:List<Plan>,val categories:List<Category>,val pending:List<Pending> = emptyList())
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
    @Query("SELECT * FROM Plan ORDER BY title") fun observePlans():Flow<List<Plan>>
    @Query("SELECT * FROM Category ORDER BY name") fun observeCategories():Flow<List<Category>>
    @Query("SELECT * FROM Category") suspend fun categories():List<Category>
    @Query("SELECT * FROM Plan") suspend fun plans():List<Plan>
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun savePlan(plan:Plan)
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun saveCategory(category:Category)
    @Delete suspend fun removeCategory(category:Category)
    @Delete suspend fun removePlan(plan:Plan)
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun addOnce(row:Entry):Long
    @Query("DELETE FROM Entry") suspend fun clearRows()
    @Query("DELETE FROM Plan") suspend fun clearPlans()
    @Query("DELETE FROM Category") suspend fun clearCategories()
    @Query("DELETE FROM Receipt") suspend fun clearSeen()
    @Query("SELECT * FROM Pending ORDER BY p_created, `key`") fun watchPending():Flow<List<Pending>>
    @Query("SELECT * FROM Pending") suspend fun pending():List<Pending>
    @Query("SELECT id FROM Receipt ORDER BY id") fun watchReceipts():Flow<List<String>>
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun enqueue(item:Pending):Long
    @Delete suspend fun dequeue(item:Pending)
    @Query("DELETE FROM Pending") suspend fun clearPending()
    @Transaction suspend fun archive()=Archive(snapshot(),receipts(),plans(),categories(),pending())
    @Transaction suspend fun saveChecked(row:Entry,original:Entry?,confirmed:Boolean):WriteResult{
        val rows=snapshot()
        if(!rows.maySave(row,original))return WriteResult.CONFLICT
        val changed=original==null || original.copy(note=row.note)!=row
        if(!confirmed && changed && rows.any{it.matchesPurchase(row)})return WriteResult.DUPLICATE
        put(row)
        return WriteResult.SAVED
    }
    @Transaction suspend fun deleteChecked(row:Entry):Boolean {
        val rows=snapshot()
        if(row.kind=="Opening" || row !in rows || rows.any{it.parent==row.id})return false
        remove(row)
        return true
    }
    @Transaction suspend fun resolve(item:Pending,accept:Boolean):Boolean {
        if(item !in pending())return false
        val row=item.item
        if(accept && saveChecked(row,null,true)!=WriteResult.SAVED)return false
        if(row.id.startsWith("dot-"))mark(Receipt(row.id))
        dequeue(item)
        return true
    }
    @Transaction suspend fun restore(data:Archive){
        clearRows();clearSeen();clearPlans();clearCategories();clearPending()
        for(item in data.pending)enqueue(item)
        for(row in data.rows)put(row)
        for(id in data.seen)mark(Receipt(id))
        for(plan in data.plans)savePlan(plan)
        for(category in data.categories)saveCategory(category)
    }
    @Transaction suspend fun postDue(today:LocalDate):Int{
        var count=0
        val active=plans().filter{!it.paused && it.date()<=today}
        if(active.isEmpty())return 0
        val rows=snapshot().toMutableList()
        for(plan in active){
            var i=plan.step
            while(plan.date(i)<=today){
                val day=plan.date(i).toString()
                val row=Entry("plan-"+plan.id+"-"+day,day,plan.kind,plan.cents,plan.title,plan.category)
                if(rows.none{it.id==row.id}){
                    if(rows.any{it.matchesPurchase(row)})enqueue(Pending(row.id,row))
                    else if(addOnce(row)!=-1L){rows.add(row);count++}
                }
                i++
            }
            if(i!=plan.step)savePlan(plan.copy(step=i))
        }
        return count
    }
    @Transaction suspend fun undoFavorite(row:Entry):Boolean {
        if(snapshot().none{it==row})return false
        remove(row)
        return true
    }
    @Transaction suspend fun undoRemoval(row:Entry):Boolean {
        val rows=snapshot()
        if(row.parent.isNotEmpty()){
            val loan=rows.find{it.id==row.parent}?:return false
            if(loan.kind!=(if(row.kind=="Received")"Lent" else "Borrowed") ||
                !rows.validRepayment(loan,row.day,row.cents,null))return false
        }
        return addOnce(row)!=-1L
    }
    @Transaction suspend fun ingest(rows:List<List<String>>):Batch {
        val batch=parseInbox(rows,receipts().toSet()+pending().map{it.key},snapshot(),LocalDate.now())
        for(row in batch.review)enqueue(Pending(row.id,row))
        for(row in batch.entries){
            mark(Receipt(row.id))
            put(row)
        }
        return batch
    }
}
@Database(entities=[Entry::class, Receipt::class, Plan::class, Category::class, Pending::class],version=4,exportSchema=false)
abstract class Ledger:RoomDatabase() {
    abstract fun journal():Journal
}

private val marks = Regex("\\p{M}+")
fun String.searchKey():String = java.text.Normalizer.normalize(trim().lowercase(java.util.Locale.ROOT),
    java.text.Normalizer.Form.NFD).replace(marks,"")

fun List<Entry>.onDay(date:LocalDate):List<Entry> {
    val day = date.toString()
    return filter { it.day == day && it.kind != "Opening" }
}

data class WidgetSummary(val spent:Long,val todayCount:Int,val monthCount:Int,val change:Double?)
fun List<Entry>.widgetSummary(today:LocalDate):WidgetSummary {
    val end=today.toString()
    val monthly=month(YearMonth.from(today)).filter{it.kind!="Opening" && it.day<=end}
    val daily=monthly.onDay(today)
    val spent=daily.total("Expense")
    val past=monthly.total("Expense")-spent
    val change=if(past>0 && today.dayOfMonth>1)
        100.0*(spent.toDouble()*(today.dayOfMonth-1)-past)/past else null
    return WidgetSummary(spent,daily.size,monthly.size,change)
}

fun List<Entry>.weekExpenses(today:LocalDate):List<Pair<LocalDate,Long>> {
    val first=today.minusDays(6)
    val start=first.toString()
    val end=today.toString()
    val totals=asSequence().filter{it.kind=="Expense" && it.day>=start && it.day<=end}
        .groupingBy{it.day}.fold(0L){total,row->total+row.cents}
    return (0L..6L).map{offset->
        val day=first.plusDays(offset)
        day to (totals[day.toString()] ?: 0L)
    }
}
