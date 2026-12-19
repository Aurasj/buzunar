package ro.buzunar
import org.junit.Test
import org.junit.Assert.*
import java.time.YearMonth

class LedgerTest {
    @Test fun money(){
        assertEquals(303L,parseAmount("3,03"))
        assertNull(parseAmount("3.135"))
        assertNull(parseAmount("-1"))
        assertEquals(169000L,euro(845000,"5.00"))
    }
    @Test fun totals(){
        fun row(kind:String,n:Long)=Entry(kind,"2026-12-19",kind,n,"","")
        val loan=row("Lent",20000)
        val rows=listOf(row("Opening",410000),row("Income",650000),row("Expense",215000),loan,row("Received",5000).copy(parent=loan.id))
        assertEquals(15000L,rows.remaining(loan))
        assertEquals(830000L,rows.balance(YearMonth.of(2027,1)))
        assertEquals(0L,rows.balance(YearMonth.of(2026,11)))
        assertEquals(650000L,rows.total("Income"))
        assertEquals(215000L,rows.total("Expense"))
    }
}
