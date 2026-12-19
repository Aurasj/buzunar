package ro.buzunar

import org.junit.Test
import org.junit.Assert.*
import java.time.*

class PlannerTest {
    private val today=LocalDate.of(2026,1,1)
    private fun row(kind:String,cents:Long,day:LocalDate=today)=Entry(kind,day.toString(),kind,cents,"name","category")
    @Test fun crossYearWeekAndOverrun(){
        val rows=listOf(row("Expense",500,today.minusDays(3)),row("Expense",50,today.minusDays(4)),
            row("Expense",200),row("Income",800),row("Expense",100,today.plusDays(1)))
        val f=outlook(rows,emptyList(),Budget(600),today)
        assertEquals(700L,f.weeklySpent)
        assertEquals(200L,f.todaySpent)
        assertEquals(50L,f.available)
        assertNull(f.payday)
    }
    @Test fun paydayClampsAndRolls(){
        assertEquals(LocalDate.of(2024,2,29),Budget(0,31).nextPayday(LocalDate.of(2024,1,31)))
        assertEquals(LocalDate.of(2025,3,31),Budget(0,31).nextPayday(LocalDate.of(2025,2,28)))
    }
    @Test fun reservesOnlyUnpaidBeforePayday(){
        val loan=row("Borrowed",1200).copy(due="2026-01-03")
        val rows=listOf(row("Opening",10000),loan,row("Paid",200).copy(parent=loan.id))
        val p=Plan("p","Bus","Transport","Expense",300,"2026-01-02","Daily")
        val f=outlook(rows,listOf(p,p.copy(paused=true),p.copy(kind="Income")),Budget(200,4),today)
        assertEquals(600L,f.scheduled)
        assertEquals(1000L,f.due)
        assertEquals(9400L,f.available)
        assertEquals(3133L,f.daily)
    }
    @Test fun deficitAndNoDoubleCharge(){
        val p=Plan("a","Bus","Transport","Expense",200,today.toString(),"Daily")
        val f=outlook(listOf(row("Expense",200).copy(id="plan-a-"+today)),listOf(p),Budget(0,3),today)
        assertEquals(200L,f.scheduled)
        assertEquals(-400L,f.available)
        assertEquals(0L,f.daily)
    }
    @Test fun favoriteCreatesDistinctRows(){
        val f=row("Expense",240).favorite()
        assertNotEquals(f.transaction(today).id,f.transaction(today).id)
        assertEquals(f,f.transaction(today).favorite())
    }
    @Test fun monthsUseSameCutoff(){
        val data=listOf(row("Income",500),row("Expense",50),row("Expense",10,today.plusDays(1)))
        assertEquals(450L,data.totalsThrough(YearMonth.from(today),1).net)
    }
}
