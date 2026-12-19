package ro.buzunar

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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

class MainActivity: FragmentActivity(){
    private val lock: AppLock by viewModels()
    private lateinit var prompt: BiometricPrompt

    override fun onResume() {
        super.onResume()
        window.decorView.post {
            if (!isFinishing && !isDestroyed) lock.resume(this, prompt)
        }
    }

    override fun onStop() {
        if (!isChangingConfigurations) lock.background()
        super.onStop()
    }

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
        prompt=lock.attach(this)
        val dao=journal(this)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=green,surface=gray,onPrimary=black,onSurface=Color.White)){
                Surface(Modifier.fillMaxSize(),color=black){ App(dao,lock){ lock.request(this@MainActivity,prompt) } }
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun App(dao:Journal,lock:AppLock,authenticate:()->Unit){
    val ctx=LocalContext.current
    val prefs=remember{ctx.getSharedPreferences("settings",0)}
    var tr by remember { mutableStateOf(Display(prefs.getString("language", "ro")=="ro",prefs.getString("rate","").orEmpty())) }
    var welcome by remember { mutableStateOf(!prefs.contains("language")) }
    fun applyDisplay(next:Display){
        prefs.edit().putString("language",if(next.ro)"ro" else "en").putString("rate",next.rate).apply()
        tr=next
        welcome=false
    }
    CompositionLocalProvider(LocalDisplay provides tr){
    val screens=rememberSaveableStateHolder()
    // Keep the Activity Result registration alive across Google's account chooser.
    var ready by remember { mutableStateOf(false) }
    val cloud=rememberCloud(dao,ready,showConsent=!lock.locked)
    if(lock.locked){
        LockScreen(lock,authenticate)
        return@CompositionLocalProvider
    }
    if(welcome){
        Column(Modifier.safeDrawingPadding().imePadding().widthIn(max=620.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)){
            Icon(painterResource(R.drawable.pocket),null,Modifier.size(54.dp),tint=Color.Unspecified)
            Preferences(tr,true,::applyDisplay)
        }
        return@CompositionLocalProvider
    }
    screens.SaveableStateProvider("ledger"){
        UnlockedApp(dao,lock,authenticate,::applyDisplay,cloud){ ready=true }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun UnlockedApp(dao:Journal,lock:AppLock,authenticate:()->Unit,applyDisplay:(Display)->Unit,cloud:Cloud,onReady:()->Unit){
    val tr=LocalDisplay.current
    val entries by remember { dao.watch() }.collectAsState(initial=null)
    val all=entries?:return
    val scope=(LocalContext.current as MainActivity).lifecycleScope
    var hide by rememberSaveable {mutableStateOf(false)}
    var page by rememberSaveable {mutableStateOf("Home")}
    var period by rememberSaveable {mutableStateOf(YearMonth.now().toString())}
    val m=YearMonth.parse(period)
    val month=remember(all,m){all.month(m)}
    val rows=month.filter{it.kind!="Opening"}
    var edit by rememberSaveable {mutableStateOf("")}
    var parent by rememberSaveable {mutableStateOf("")}
    var back by rememberSaveable {mutableStateOf("Home")}
    val opening=all.find{it.kind=="Opening"}
    LaunchedEffect(opening!=null){if(opening!=null)onReady()}
    fun open(row:Entry?=null,loan:String=""){
        back=page;edit=row?.id?:"";parent=loan;page="Form"
    }
    fun cash(n:Long):String {
        if(hide)return "••••"
        return tr.amount(n)
    }
    BackHandler(opening!=null && page!="Home"){page=if(page=="Form")back else "Home"}
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
    Column(Modifier.safeDrawingPadding().imePadding().widthIn(max=660.dp).fillMaxSize().padding(horizontal=14.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            if(page=="Form") IconButton({page=back}){Icon(Icons.Default.Close,tr("Cancel","Anulează"))}
            Icon(painterResource(R.drawable.pocket),null,Modifier.size(36.dp),tint=Color.Unspecified)
            Spacer(Modifier.width(8.dp));T("Buzunar",25)
            Spacer(Modifier.weight(1f))
            if(opening!=null&&page!="Form") IconButton({hide=!hide}){Icon(if(hide)Icons.Default.VisibilityOff else Icons.Default.Visibility,tr("Toggle amounts","Arată sau ascunde sumele"))}
        }
        key(page,opening==null){
        val refresh=page=="Home" && cloud.linked && opening!=null
        val content:@Composable ()->Unit={
            if(opening==null||page=="Form"){
                Editor(all.find{it.id==edit},all,parent,opening==null,{row->
                    scope.launch {
                        dao.put(row)
                        if(opening!=null && row.kind!="Opening") period=row.day.take(7)
                        page=if(opening==null)"Home" else back
                    }
                },{row->scope.launch{dao.remove(row);page=back}})
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(11.dp)){
                if(page in listOf("History","Stats","Home")){
                    Row(verticalAlignment=Alignment.CenterVertically){
                        IconButton({period=m.minusMonths(1).toString()}){Icon(Icons.Default.ChevronLeft,tr("Previous month","Luna precedentă"))}
                        Box(Modifier.weight(1f).background(gray,round).clickable{period=YearMonth.now().toString()}.padding(10.dp),contentAlignment=Alignment.Center){
                            T(m.format(DateTimeFormatter.ofPattern("MMMM yyyy",tr.locale)),18)
                        }
                        IconButton({period=m.plusMonths(1).toString()}){Icon(Icons.Default.ChevronRight,tr("Next month","Luna următoare"))}
                    }
                }
                when(page){
                    "Home" -> {
                        val bal=cash(all.balance(m))
                        Hero {
                            T(if(m==YearMonth.now())tr("Available balance","Sold disponibil") else tr("Balance at month end","Sold la final de lună"),17,black)
                            Money(bal,34)
                            MetricPair { i->
                                T(if(i==0)tr("Income","Venituri") else tr("Expenses","Cheltuieli"),14,black)
                                Money(cash(month.total(if(i==0)"Income" else "Expense")),18)
                            }
                        }
                        MetricPair { i->
                                val k=if(i==0)"Lent" else "Borrowed"
                                val c=if(k=="Lent")green else red
                                Column(Modifier.fillMaxWidth().clip(round).background(c.copy(alpha=.14f)).clickable{page="Loans"}.padding(13.dp)){
                                    T(if(k=="Lent")tr("Owed to you","Ai de primit") else tr("You owe","Ai de dat"),14,c)
                                    Money(cash(all.outstanding(k,m)),17,Color.White)
                                }
                        }
                        Row(verticalAlignment=Alignment.CenterVertically){
                            Box(Modifier.weight(1f)){T(tr("Recent transactions","Ultimele tranzacții"),18)}
                            TextButton({page="History"}){Text(tr("View all","Vezi tot"))}
                        }
                        if(cloud.status.isNotBlank()) Text(tr.syncText(cloud.status),fontSize=13.sp,color=Color.LightGray)
                        Transactions(rows.take(5),::cash){open(it)}
                    }
                    "History"->History(m,rows,::cash){open(it)}
                    "Stats"->Stats(m,all,::cash){open(it)}
                    "Loans"->{
                        T(tr("Loans · all dates","Împrumuturi · toate datele"))
                        Go(tr("Add loan","Adaugă împrumut")){open(loan="new")}
                        all.filter{it.kind in listOf("Lent","Borrowed")}.forEach { l->
                            val rest=all.remaining(l)
                            Tile(l.title,tr.label(l.kind)+" · "+if(rest==0L)tr("Settled","Achitat") else tr("Due ","Scadent la ")+if(l.due.isEmpty())"—" else tr.date(l.due),cash(rest),"Loan"){open(l)}
                            if(rest>0) TextButton({open(loan=l.id)}){Text(tr("Record repayment","Adaugă rambursare"))}
                            all.filter{it.parent==l.id}.forEach{r->Tile(tr.label(r.kind),tr.date(r.day),cash(r.cents),"Loan"){open(r)}}
                        }
                    }
                    "Settings"->{
                        T(tr("Settings","Setări"))
                        Preferences(tr,false,applyDisplay)
                        LockSettings(lock,authenticate)
                        Tile(tr("Starting balance","Sold inițial"),tr.date(opening.day),cash(opening.cents),"Salary"){open(opening)}
                        Tile(tr("Loans","Împrumuturi"),tr("Manage repayments","Gestionează rambursările"),"","Loan"){page="Loans"}
                        CloudSettings(cloud)
                        Text("Buzunar 0.3.1")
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
}
