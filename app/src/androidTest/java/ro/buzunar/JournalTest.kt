package ro.buzunar

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class JournalTest {
    private fun database()=Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),Ledger::class.java).build()
    @Test fun simultaneousRepaymentsAndDelete()=runBlocking {
        val db=database()
        try {
            val dao=db.journal()
            val today=LocalDate.now().toString()
            val loan=Entry("loan",today,"Lent",5000,"Mihai","Loan")
            dao.put(loan)
            val ui=async(Dispatchers.IO){dao.saveChecked(Entry("local",today,"Received",3000,"Mihai","Loan",parent="loan"),null,false)}
            val dot=async(Dispatchers.IO){dao.ingest(listOf(listOf("p",today,"Received","30","Loan","","","loan")))}
            ui.await()
            dot.await()
            assertEquals(2000L,dao.snapshot().remaining(loan))
            assertFalse(dao.deleteChecked(loan))
        }finally{db.close()}
    }
    @Test fun duplicateDecisionsSurviveSyncAndBackup()=runBlocking {
        val db=database()
        try {
            val dao=db.journal()
            val today=LocalDate.now()
            dao.put(Entry("opening",today.toString(),"Opening",50000,"Opening","Opening"))
            val item=Entry("one",today.toString(),"Expense",300,"Bus","Transport")
            dao.put(item)
            val other=item.copy(id="two")
            assertEquals(WriteResult.DUPLICATE,dao.saveChecked(other,null,false))
            assertEquals(WriteResult.SAVED,dao.saveChecked(other,null,true))
            val input=listOf(listOf("trip",today.toString(),"Expense","3","Transport","Bus"))
            dao.ingest(input)
            dao.ingest(input)
            val copy=decode(encode(dao.archive(),Display(true,""),Planning())).first
            dao.restore(copy)
            assertTrue(dao.resolve(dao.pending().single(),false))
            dao.ingest(input)
            assertTrue(dao.pending().isEmpty())
            dao.savePlan(Plan("bus","Bus","Transport","Expense",300,today.toString(),"Weekly"))
            dao.postDue(today)
            assertTrue(dao.resolve(dao.pending().single(),true))
            assertEquals(900L,dao.snapshot().total("Expense"))
        }finally{db.close()}
    }
}
