package ro.buzunar

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class RulesTest {
    private val today=LocalDate.of(2027,1,1)
    private fun entry(id:String,type:String,cents:Long,day:LocalDate=today)=
        Entry(id,day.toString(),type,cents,"Cumpărături","Food",created=1)
    private val expense=entry("manual","Expense",10000)
    private val opening=entry("opening","Opening",100000)
    @Test fun dailyAverageIsNotRemainingAllocation(){
        val view=outlook(listOf(opening,expense),emptyList(),Budget(0,11),today)
        assertEquals(9000L,view.daily)
        assertEquals(0L,view.leftToday)
        assertEquals(6000L,outlook(listOf(opening,expense.copy(cents=4000)),emptyList(),Budget(0,11),today).leftToday)
    }
    @Test fun prepaidItemsDoNotConsumeDailyAllocationTwice(){
        val loan=entry("loan","Borrowed",10000,today.minusDays(1)).copy(due=today.toString())
        val paid=entry("repay","Paid",10000).copy(parent="loan")
        val plan=Plan("p","Bus","Bus","Expense",10000,today.toString(),"Monthly")
        val before=outlook(listOf(opening,loan),listOf(plan),Budget(0,11),today)
        val after=outlook(listOf(opening,loan,paid,expense.copy(id="plan-p-"+today)),listOf(plan.copy(step=1)),Budget(0,11),today)
        assertEquals(before.leftToday,after.leftToday)
        assertEquals(9000L,after.leftToday)
    }
    @Test fun loanRecheckRejectsOverpaymentAndChangedDirection(){
        val loan=entry("loan","Lent",5000)
        val first=entry("one","Received",3000).copy(parent="loan")
        val data=listOf(loan,first)
        assertFalse(data.maySave(first.copy(id="two"),null))
        assertTrue(data.maySave(first.copy(id="two",cents=2000),null))
        assertTrue(data.maySave(first.copy(cents=5000),first))
        assertFalse(data.maySave(loan.copy(kind="Borrowed"),loan))
        assertFalse(data.maySave(loan.copy(cents=1000),loan))
        assertFalse(listOf(first).maySave(first,first))
    }
    @Test fun similarEntriesNeedReviewButSameIdIsIdempotent(){
        val row=listOf("abc",today.toString(),"Expense","100","Other","CUMPARATURI")
        val batch=parseInbox(listOf(row,row),emptySet(),listOf(expense),today)
        assertTrue(batch.entries.isEmpty())
        assertEquals("dot-abc",batch.review.single().id)
        assertFalse(expense.matchesPurchase(expense))
        assertFalse(expense.matchesPurchase(expense.copy(id="2",kind="Income")))
        assertFalse(expense.matchesPurchase(expense.copy(id="2",day=today.plusDays(1).toString())))
        assertFalse(expense.matchesPurchase(expense.copy(id="2",category="Other",title="Coffee")))
        assertTrue(parseInbox(listOf(row),setOf("dot-abc"),emptyList(),today).review.isEmpty())
    }
    @Test fun automaticRolloverPreservesBrowsedMonths(){
        assertEquals("2027-01",activeMonth("2026-12","2026-12",today))
        assertEquals("2026-09",activeMonth("2026-09","2026-12",today))
    }
    @Test fun sundayAndMondayShareTheSameNotificationKey(){
        val end=today.plusDays(2)
        assertNull(summarySunday(end.atTime(19,59)))
        assertEquals(end,summarySunday(end.atTime(20,0)))
        assertEquals(end,summarySunday(end.plusDays(1).atTime(10,0)))
        assertNull(summarySunday(end.plusDays(1).atTime(12,0)))
        val rows=listOf(opening,expense,entry("old","Expense",1200,end.minusDays(7)),entry("next","Income",100,end.plusDays(1)))
        assertEquals(WeekReview(1,10000,1200),rows.weekReview(end))
    }
    @Test fun syncMarkerUsesUploadedState(){
        fun version(list:List<Entry>,b:Budget=Budget())=syncVersion(list,emptyList(),emptyList(),emptyList(),b,today)
        val uploaded=version(listOf(opening,expense))
        assertEquals(uploaded,version(listOf(expense,opening)))
        assertNotEquals(uploaded,version(listOf(opening)))
        assertNotEquals(uploaded,version(listOf(opening,expense.copy(note="edited"))))
        assertNotEquals(uploaded,version(listOf(opening,expense),Budget(900)))
    }
}
