package ro.buzunar

import android.os.Bundle
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.activity.*
import androidx.activity.compose.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.room.Room
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.*
import kotlinx.coroutines.launch

class MainActivity: ComponentActivity(){
    companion object {
        @Volatile private var database:Ledger? = null
        private fun journal(ctx:android.content.Context):Journal = synchronized(this) {
            val db=database ?: Room.databaseBuilder(ctx.applicationContext,Ledger::class.java,"buzunar.db").addMigrations(migration12).build().also{database=it}
            db.journal()
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val dao=journal(this)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=green,surface=gray,onPrimary=black,onSurface=Color.White)){
                Surface(Modifier.fillMaxSize(),color=black){ App(dao) }
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun App(dao:Journal){
    val entries by remember { dao.watch() }.collectAsState(initial=null)
    val all=entries?:return
    val ctx=LocalContext.current
    val prefs=remember{ctx.getSharedPreferences("settings",0)}
    val scope=rememberCoroutineScope()
    var rate by remember { mutableStateOf(prefs.getString("rate","")?:"") }
    var hide by rememberSaveable {mutableStateOf(false)}
    var page by rememberSaveable {mutableStateOf("Home")}
    var period by rememberSaveable {mutableStateOf(YearMonth.now().toString())}
    val m=YearMonth.parse(period)
    val month=all.month(m)
    val rows=month.filter{it.kind!="Opening"}
    var edit by rememberSaveable {mutableStateOf("")}
    var parent by rememberSaveable {mutableStateOf("")}
    var back by rememberSaveable {mutableStateOf("Home")}
    val opening=all.find{it.kind=="Opening"}
    val cloud=rememberCloud(dao,opening!=null)
    fun open(row:Entry?=null,loan:String=""){
        back=page;edit=row?.id?:"";parent=loan;page="Form"
    }
    fun cash(n:Long):String {
        if(hide)return "••••"
        val x=if(rate.isEmpty()) n else euro(n,rate)
        return String.format(Locale.US,"%,.2f",x.toBigDecimal().movePointLeft(2))+if(rate.isEmpty())" RON" else " EUR"
    }
    BackHandler(opening!=null && page!="Home"){page=if(page=="Form")back else "Home"}
    Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=14.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            if(page=="Form") IconButton({page=back}){Icon(Icons.Default.Close,"Cancel")}
            Icon(painterResource(R.drawable.pocket),null,Modifier.size(36.dp),tint=Color.Unspecified)
            Spacer(Modifier.width(8.dp));T("Buzunar",25)
            Spacer(Modifier.weight(1f))
            if(opening!=null&&page!="Form") IconButton({hide=!hide}){Icon(if(hide)Icons.Default.VisibilityOff else Icons.Default.Visibility,"Toggle amounts")}
        }
        key(page,opening==null){
        val refresh=page=="Home" && cloud.linked && opening!=null
        val content:@Composable ()->Unit={
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(11.dp)){
            if(opening==null||page=="Form"){
                Editor(all.find{it.id==edit},all,parent,opening==null,{row->
                    scope.launch {
                        dao.put(row)
                        if(opening!=null && row.kind!="Opening") period=row.day.take(7)
                        page=if(opening==null)"Home" else back
                    }
                },{row->scope.launch{dao.remove(row);page=back}})
            } else {
                if(page in listOf("History","Stats","Home")){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        IconButton({period=m.minusMonths(1).toString()}){Icon(Icons.Default.ChevronLeft,"Previous month")}
                        Box(Modifier.weight(1f).background(gray,round).clickable{period=YearMonth.now().toString()}.padding(10.dp),contentAlignment=Alignment.Center){
                            T(m.format(DateTimeFormatter.ofPattern("MMMM yyyy",Locale.US)),18)
                        }
                        IconButton({period=m.plusMonths(1).toString()}){Icon(Icons.Default.ChevronRight,"Next month")}
                    }
                }
                when(page){
                    "Home" -> {
                        val bal=cash(all.balance(m))
                        Hero {
                            T(if(m==YearMonth.now())"Available balance" else "Balance at month end",17,black)
                            T(bal,if(bal.length>13)24 else 32,black)
                            Row{
                                listOf("Income","Expense").forEach { kind->
                                    Column(Modifier.weight(1f)){
                                        T(if(kind=="Income")"Income" else "Expenses",14,black)
                                        T(cash(month.total(kind)),16,black)
                                    }
                                }
                            }
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            listOf("Lent","Borrowed").forEach { k->
                                val c=if(k=="Lent")green else red
                                Column(Modifier.weight(1f).clip(round).background(c.copy(alpha=.14f)).clickable{page="Loans"}.padding(13.dp)){
                                    T(if(k=="Lent")"Owed to you" else "You owe",14,c)
                                    T(cash(all.outstanding(k,m)),17)
                                }
                            }
                        }
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.weight(1f)){T("Recent transactions",18)}
                            TextButton({page="History"}){Text("View all")}
                        }
                        if(cloud.status.isNotBlank()) Text(cloud.status,fontSize=13.sp)
                        Transactions(rows.take(5),::cash){open(it)}
                    }
                    "History"->History(m,rows,::cash){open(it)}
                    "Stats"->Stats(m,all,::cash)
                    "Loans"->{
                        T("Loans · all dates")
                        Go("Add loan"){open(loan="new")}
                        all.filter{it.kind in listOf("Lent","Borrowed")}.forEach { l->
                            val rest=all.remaining(l)
                            Tile(l.title,l.kind+" · "+if(rest==0L)"Settled" else "Due "+l.due.ifEmpty{"—"},cash(rest),"Loan"){open(l)}
                            if(rest>0) TextButton({open(loan=l.id)}){Text("Record repayment")}
                            all.filter{it.parent==l.id}.forEach{r->Tile(r.kind,r.day,cash(r.cents),"Loan"){open(r)}}
                        }
                    }
                    "Settings"->{
                        T("Settings")
                        CloudSettings(cloud)
                        Tile("Starting balance",opening.day,cash(opening.cents),"Salary"){open(opening)}
                        Tile("Loans","Manage repayments","","Loan"){page="Loans"}
                        T("Display currency")
                        var fx by rememberSaveable{mutableStateOf(rate.ifBlank{"5.00"})}
                        Field("1 EUR in RON · manual rate",fx){fx=it}
                        Text("Entries stay in RON. Select EUR to apply the rate.")
                        Choices(listOf("RON","EUR"),if(rate.isBlank())"RON" else "EUR"){currency->
                            val s=fx.replace(',','.')
                            if(currency=="RON" || (s.matches(Regex("[0-9]{1,3}([.][0-9]{1,6})?")) && s.toDouble()>=0.1)){
                                rate=if(currency=="RON")"" else s
                                prefs.edit().putString("rate",rate).apply()
                            } else android.widget.Toast.makeText(ctx,"Invalid rate",0).show()
                        }
                        Text("Buzunar 0.2.0")
                    }
                }
            }
        }}
        if(refresh) PullToRefreshBox(isRefreshing=cloud.busy,onRefresh={cloud.ask()},modifier=Modifier.weight(1f)){content()}
        else Box(Modifier.weight(1f)){content()}
        }
        if(opening!=null&&page!="Form")Nav(page){if(it=="+")open() else page=it}
    }
}
