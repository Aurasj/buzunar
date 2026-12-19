package ro.buzunar

import org.junit.Test
import org.junit.Assert.*
import java.time.LocalDate

class InboxTest {
    private val today=LocalDate.of(2026,12,19)
    private val bus=listOf("bus-1",today.toString(),"Expense","3,25","Transport","Bus")
    @Test fun importIsIdempotent(){
        val batch=parseInbox(listOf(bus,bus),emptySet(),emptyList(),today)
        assertEquals(-325L,batch.entries.single().delta)
        assertTrue(parseInbox(listOf(bus),setOf("dot-bus-1"),emptyList(),today).entries.isEmpty())
    }
    @Test fun rejectInvalidRows(){
        val invalid=listOf(bus.take(3)+"=A1",bus.take(3)+"0",listOf("new","2026-12-20","Income","70"),listOf("x","y"))
        val result=parseInbox(invalid+listOf(bus),emptySet(),emptyList(),today)
        assertEquals(listOf(2,3,4,5),result.rejected)
        assertEquals(1,result.entries.size)
    }
    @Test fun partialRepayment(){
        val loan=listOf("m1",today.toString(),"Lent","50","","Mihai")
        val pay=listOf("m2",today.toString(),"Received","30","","","","dot-m1")
        val result=parseInbox(listOf(loan,pay,listOf("m3")+pay.drop(1)),emptySet(),emptyList(),today)
        assertEquals(listOf(4),result.rejected)
        assertEquals(-2000L,result.entries.loanFlow())
    }
}
