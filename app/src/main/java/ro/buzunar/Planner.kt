package ro.buzunar

import java.time.*
import java.time.temporal.ChronoUnit

data class Favorite(val kind:String,val cents:Long,val category:String,val title:String,val note:String) {
    fun transaction(today:LocalDate)=Entry(java.util.UUID.randomUUID().toString(),today.toString(),kind,cents,title,category,note)
}
fun Entry.favorite()=Favorite(kind,cents,category,title,note)
data class Budget(val weekly:Long=0,val payday:Int=0)
data class Planning(val budget:Budget=Budget(),val favorites:List<Favorite> = emptyList())
data class Outlook(val monday:LocalDate,val weeklySpent:Long,val todaySpent:Long,val payday:LocalDate?,
    val days:Int,val scheduled:Long,val due:Long,val available:Long,val unreservedToday:Long=0) {
    val daily get()=if(days>0)available.coerceAtLeast(0)/days else 0L
    val leftToday get()=if(days>0)((available+unreservedToday)/days-unreservedToday).coerceAtLeast(0) else 0L
}
fun Budget.nextPayday(today:LocalDate):LocalDate? {
    if(payday !in 1..31)return null
    fun date(m:YearMonth)=m.atDay(minOf(payday,m.lengthOfMonth()))
    val month=YearMonth.from(today)
    return date(month).takeIf{it>today}?:date(month.plusMonths(1))
}
fun outlook(rows:List<Entry>,plans:List<Plan>,b:Budget,today:LocalDate):Outlook {
    val monday=today.minusDays(today.dayOfWeek.value-1L)
    val start=monday.toString()
    val posted=rows.filter{it.day<=today.toString()}
    val next=b.nextPayday(today)
    var scheduled=0L
    var due=0L
    if(next!=null){
        val ids=posted.mapTo(hashSetOf()){it.id}
        for(p in plans){
            if(p.paused || p.kind!="Expense")continue
            var i=p.step
            var day=p.date(i)
            while(day<next){
                if("plan-"+p.id+"-"+day !in ids)scheduled+=p.cents
                day=p.date(++i)
            }
        }
        due=posted.filter{it.kind=="Borrowed" && it.due.isNotBlank() && it.due<next.toString()}
            .sumOf{posted.remaining(it).coerceAtLeast(0)}
    }
    // Scheduled expenses and repayments already reserved are not ordinary daily spending.
    val loans=posted.filter{it.kind=="Borrowed"}.associateBy{it.id}
    val todayRows=posted.onDay(today)
    val unreserved=todayRows.sumOf{e->
        when(e.kind){
            "Expense" -> if(e.id.startsWith("plan-"))0L else e.cents
            "Lent" -> e.cents
            "Paid" -> {
                val deadline=loans[e.parent]?.due.orEmpty()
                if(deadline.isNotEmpty() && next!=null && deadline<next.toString())0L else e.cents
            }
            else -> 0L
        }
    }
    return Outlook(monday,posted.filter{it.day>=start}.total("Expense"),posted.onDay(today).total("Expense"),
        next,if(next==null)0 else ChronoUnit.DAYS.between(today,next).toInt(),scheduled,due,
        posted.sumOf{it.delta}-scheduled-due,unreserved)
}
data class MonthTotals(val income:Long,val expenses:Long) {
    val net get()=income-expenses
}
fun List<Entry>.totalsThrough(month:YearMonth,day:Int):MonthTotals {
    val last=month.atDay(minOf(day,month.lengthOfMonth())).toString()
    val rows=this.month(month).filter{it.day<=last}
    return MonthTotals(rows.total("Income"),rows.total("Expense"))
}
