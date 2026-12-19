package ro.buzunar

import android.content.SharedPreferences
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal val syncLock=Mutex()
class SyncFailure(val explanation:String):Exception()
private fun call(token:String,path:String="",post:JSONObject?=null):JSONObject {
    val c=URL("https://sheets.googleapis.com/v4/spreadsheets"+path).openConnection() as HttpsURLConnection
    try {
        c.instanceFollowRedirects=false
        c.connectTimeout=15000
        c.readTimeout=30000
        c.setRequestProperty("Authorization","Bearer "+token)
        if(post!=null){
            c.requestMethod="POST"
            c.doOutput=true
            c.setRequestProperty("Content-Type","application/json; charset=utf-8")
            c.outputStream.use{it.write(post.toString().toByteArray())}
        }
        if(c.responseCode !in 200..299)throw SyncFailure(when(c.responseCode){
            401,403->"Access denied. Check the Google account and Sheets API."
            404->"Spreadsheet unavailable. Check your Google account and Drive."
            429->"Google quota reached. Try again later."
            else->"Sheets error "+c.responseCode+". Try again."
        })
        return JSONObject(c.inputStream.bufferedReader().use{it.readText()})
    } finally { c.disconnect() }
}

private fun obj(vararg pairs:Pair<String,Any>)=JSONObject(mapOf(*pairs))
private fun grid(rows:List<List<String>>)=JSONArray(rows.map { row->
    obj("values" to JSONArray(row.map{obj("userEnteredValue" to obj("stringValue" to it))}))
})
private val ledgerHeader=listOf("ID","Date","Type","RON","Category","Title","Note","LoanID","Due","ChangeRON")
private fun sheet(title:String,id:Int,header:List<String>)=obj(
    "properties" to obj("title" to title,"sheetId" to id,"gridProperties" to obj("frozenRowCount" to 1,"columnCount" to 12,"rowCount" to 10000)),
    "data" to JSONArray().put(obj("rowData" to grid(listOf(header))))
)
private fun update(id:Int,rows:List<List<String>>)=obj("updateCells" to obj(
    "range" to obj("sheetId" to id,"startRowIndex" to 0,"startColumnIndex" to 0,"endColumnIndex" to 10),
    "rows" to grid(rows),"fields" to "userEnteredValue"
))
private fun amount(cents:Long)=cents.toBigDecimal().movePointLeft(2).toPlainString()

suspend fun syncSheet(token:String,prefs:SharedPreferences,dao:Journal,create:Boolean):String=syncLock.withLock{
    var id=prefs.getString("sheet",null)
    if(id==null){
        if(!create)throw SyncFailure("Connect Google Sheets first.")
        val sheets=JSONArray().put(sheet("Summary",101,listOf("Metric","Value")))
            .put(sheet("Ledger",102,ledgerHeader)).put(sheet("Inbox",103,inboxHeader))
            .put(sheet("Processed",104,listOf("ID")))
        id=call(token,post=obj("properties" to obj("title" to "Buzunar"),"sheets" to sheets)).getString("spreadsheetId")
        check(prefs.edit().putString("sheet",id).putBoolean("sync",true).commit())
    }
    require(id.matches(Regex("[a-zA-Z0-9_-]+")))
    val path="/"+id
    val values=call(token,path+"/values/Inbox!A1:I?valueRenderOption=FORMULA").optJSONArray("values")
        ?:throw SyncFailure("Missing Inbox header.")
    fun line(n:Int):List<String>{
        val row=values.getJSONArray(n)
        return List(row.length()){row.optString(it,"")}
    }
    if(line(0)!=inboxHeader)throw SyncFailure("Check Inbox column names.")
    val batch=dao.ingest((1 until values.length()).map{line(it)})
    prefs.edit().putInt("lastImported",batch.entries.size).apply()
    val rows=dao.snapshot()
    val seen=dao.receipts()
    val details=listOf(ledgerHeader)+rows.map{e->listOf(e.id,e.day,e.kind,amount(e.cents),e.category,e.title,e.note,e.parent,e.due,amount(e.delta))}
    val stamp=LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    val summary=listOf(listOf("Metric","Value"),listOf("Last sync (phone)",stamp),
        listOf("Balance RON",amount(rows.sumOf{it.delta})),
        listOf("Owed to you RON",amount(rows.total("Lent")-rows.total("Received"))),
        listOf("You owe RON",amount(rows.total("Borrowed")-rows.total("Paid"))),
        listOf("Rejected Inbox rows",batch.rejected.joinToString().ifEmpty{"None"}))
    val requests=JSONArray().put(update(101,summary)).put(update(102,details))
        .put(update(104,listOf(listOf("ID"))+seen.map{listOf(it.removePrefix("dot-"))}))
    call(token,path+":batchUpdate",obj("requests" to requests))
    prefs.edit().putString("stamp",stamp).apply()
    "Synced "+stamp+" · "+batch.entries.size+" imported"+if(batch.rejected.isEmpty())"" else " · Check Inbox rows "+batch.rejected.take(10).joinToString()
}
