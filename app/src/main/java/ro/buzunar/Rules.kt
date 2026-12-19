package ro.buzunar

import java.time.*

enum class WriteResult { SAVED, DUPLICATE, CONFLICT }

fun Entry.matchesPurchase(other:Entry):Boolean {
    if(id==other.id || kind=="Opening" || kind!=other.kind || day!=other.day || cents!=other.cents)return false
    if(parent.isNotBlank() || other.parent.isNotBlank())return parent==other.parent
    val sameTitle=title.isNotBlank() && title.searchKey()==other.title.searchKey()
    return sameTitle || (kind in listOf("Expense","Income") && category.isNotBlank() &&
        category.searchKey()==other.category.searchKey())
}

fun List<Entry>.maySave(row:Entry,original:Entry?):Boolean {
    if(firstOrNull{it.id==row.id}!=original)return false
    if(row.kind=="Opening")return none{it.kind=="Opening" && it.id!=row.id}
    if(row.cents<=0)return false
    if(row.kind=="Received" || row.kind=="Paid"){
        val loan=find{it.id==row.parent}?:return false
        return loan.kind==(if(row.kind=="Paid")"Borrowed" else "Lent") &&
            validRepayment(loan,row.day,row.cents,row.id)
    }
    if(row.parent.isNotEmpty())return false
    val payments=filter{it.parent==row.id}
    if(payments.isEmpty())return true
    val expected=when(row.kind){"Lent"->"Received";"Borrowed"->"Paid";else->return false}
    return payments.all{it.kind==expected && it.day>=row.day} && payments.sumOf{it.cents}<=row.cents
}

fun activeMonth(selected:String,last:String,today:LocalDate):String =
    if(selected==last) YearMonth.from(today).toString() else selected

fun summarySunday(now:LocalDateTime):LocalDate?=when{
    now.dayOfWeek==DayOfWeek.SUNDAY && now.hour>=20 -> now.toLocalDate()
    now.dayOfWeek==DayOfWeek.MONDAY && now.hour<12 -> now.toLocalDate().minusDays(1)
    else -> null
}
data class WeekReview(val count:Int,val expenses:Long,val previous:Long)
fun List<Entry>.weekReview(end:LocalDate):WeekReview{
    val from=end.minusDays(6).toString()
    val until=end.toString()
    val prior=end.minusDays(13).toString()
    val current=filter{it.day in from..until && it.kind!="Opening"}
    return WeekReview(current.size,current.total("Expense"),filter{it.day>=prior && it.day<from}.total("Expense"))
}
