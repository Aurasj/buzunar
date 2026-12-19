package ro.buzunar

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WidgetTest {
    private val date=LocalDate.of(2026,3,4)
    private fun row(offset:Long,amount:Long,kind:String="Expense")=
        Entry("$offset-$kind",date.plusDays(offset).toString(),kind,amount,"","")
    @Test fun comparisonIncludesZeroDaysAndOnlyCountsPostedRows(){
        val data=listOf(row(-4,500),row(-3,100,"Opening"),row(-2,600),row(0,300),
            row(0,3000,"Income"),row(1,90))
        assertEquals(WidgetSummary(300,2,3,50.0),data.widgetSummary(date))
    }
    @Test fun noBaseline(){
        assertNull(listOf(row(0,500)).widgetSummary(date).change)
        assertNull(listOf(row(-3,100)).widgetSummary(date.minusDays(3)).change)
    }
    @Test fun lowerEqualOrZero(){
        val data=listOf(row(-2,600))
        assertEquals(-100.0,data.widgetSummary(date).change!!,0.001)
        assertEquals(-50.0,(data+row(0,100)).widgetSummary(date).change!!,0.001)
        assertEquals(0.0,(data+row(0,200)).widgetSummary(date).change!!,0.001)
    }
    @Test fun rollingWeekSpansMonthsAndKeepsEmptyDays(){
        val week=listOf(row(-7,1),row(-6,30),row(-6,20),row(-1,500,"Income"),row(0,200),row(1,100))
            .weekExpenses(date)
        assertEquals(date.minusDays(6),week.first().first)
        assertEquals(date,week.last().first)
        assertEquals(listOf(50L,0L,0L,0L,0L,0L,200L),week.map{it.second})
    }
}
