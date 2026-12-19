package ro.buzunar

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class FeaturesTest {
    private val base = Plan("1","Rent","Bills","Expense",2000,"2028-01-31","Monthly")

    @Test fun monthEndKeepsAnchor() {
        assertEquals("2028-02-29",base.date(1).toString())
        assertEquals("2028-03-31",base.date(2).toString())
        assertEquals("2029-02-28",base.date(13).toString())
    }
    @Test fun resumeSkipsMissedDates() {
        val today=LocalDate.parse("2028-03-05")
        val plan=base.copy(paused=true).after(today)
        assertFalse(plan.paused)
        assertEquals("2028-03-31",plan.date().toString())
        assertEquals(plan,plan.after(plan.date()))
    }
    @Test fun conversionsRoundInCents(){
        assertEquals(1625L,toLei(325L,"5.00"))
        assertEquals(325L,euro(1625L,"5.00"))
        assertEquals(6L,toLei(1L,"5.50"))
        assertFalse(validRate("0"))
    }
    @Test fun encryptedFileRejectsWrongPassword(){
        val data="Buzunar test".toByteArray()
        val sealedBytes=crypt(data,"demo-pass-123",true)
        assertArrayEquals(data,crypt(sealedBytes,"demo-pass-123",false))
        assertThrows(javax.crypto.AEADBadTagException::class.java){
            crypt(sealedBytes,"incorrect-pass",false)
        }
    }
}
