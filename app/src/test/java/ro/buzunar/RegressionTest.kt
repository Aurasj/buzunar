package ro.buzunar

import org.junit.Test
import org.junit.Assert.*
import java.time.YearMonth

class RegressionTest {
    private val dec=YearMonth.of(2026,12)
    private fun row(kind:String,n:Long)=Entry(kind,"2026-12-19",kind,n,"","")
    private val loan=row("Lent",10000)
    private val received=row("Received",5000).copy(parent=loan.id,day="2027-01-03")
    private val rows=listOf(loan,received,row("Borrowed",3000),row("Paid",1000).copy(parent="Borrowed"))
    @Test fun previousMonthExcludesLaterRepayments(){
        assertEquals(0L,rows.outstanding("Lent",dec.minusMonths(1)))
        assertEquals(10000L,rows.outstanding("Lent",dec))
        assertEquals(5000L,rows.outstanding("Lent",dec.plusMonths(1)))
        assertEquals(2000L,rows.outstanding("Borrowed",dec))
    }
    @Test fun customCategoryIsNotALoan(){
        val all=rows+row("Expense",300).copy(category="Loan")
        assertEquals(-3000L,all.loanFlow())
        assertEquals(-3300L,all.balance(dec.plusMonths(1)))
    }
    @Test fun repaymentsHaveLimits(){
        assertFalse(rows.validRepayment(loan,received.day,5001,null))
        assertFalse(rows.validRepayment(loan,"2026-12-18",5000,null))
        assertTrue(rows.validRepayment(loan,received.day,5000,null))
        assertTrue(rows.validRepayment(loan,received.day,10000,received.id))
    }
    @Test fun exampleLedger(){
        val all=listOf(row("Opening",100000),row("Income",500000),row("Expense",15000),row("Expense",20000).copy(id="fuel"),row("Expense",300).copy(id="bus"))
        assertEquals(564700L,all.balance(dec))
        assertEquals(35300L,all.total("Expense"))
        assertEquals(559700L,(all+loan+received).balance(dec.plusMonths(1)))
        assertEquals(112940L,euro(all.balance(dec),"5,00"))
    }
}
