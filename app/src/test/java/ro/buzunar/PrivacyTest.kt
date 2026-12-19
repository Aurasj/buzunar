package ro.buzunar

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PrivacyTest {
    @Test fun historyMatchesBothWays() {
        assertEquals("Cumpărături în oraș".searchKey(), "cumparaturi in oras".searchKey())
        assertEquals("Şoseaua Ţării".searchKey(), "ȘOSEAUA ȚĂRII".searchKey())
        assertEquals("iași".searchKey(), " IASI ".searchKey())
    }
    @Test fun dailyEntriesExcludeOpeningAndOtherDays() {
        val today=LocalDate.of(2026,1,1)
        val item=Entry("1",today.toString(),"Expense",300,"Bus","Transport")
        val list=listOf(item.copy(kind="Opening"),item.copy(day="2025-12-31"),item,item.copy(day="2026-01-02"))
        assertEquals(listOf(item),list.onDay(today))
    }
}
