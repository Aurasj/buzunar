package ro.buzunar

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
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
    var privateAmounts by mutableStateOf(true)
    var quickAdd by mutableStateOf(false)
    override fun onNewIntent(intent:android.content.Intent){
        super.onNewIntent(intent)
        quickAdd=intent.action=="ro.buzunar.ADD"
    }
    private val lock: AppLock by viewModels()
    private lateinit var prompt: BiometricPrompt

    var today by mutableStateOf(LocalDate.now())
        private set
    fun toggleAmounts(){
        if(privateAmounts) lock.request(this,prompt,reveal=true) else privateAmounts=true
    }
    override fun onResume() {
        super.onResume()
        today=LocalDate.now()
        window.decorView.post {
            if (!isFinishing && !isDestroyed) lock.resume(this, prompt)
        }
    }

    override fun onStop() {
        if(!isChangingConfigurations) privateAmounts=true
        if (!isChangingConfigurations) lock.background()
        super.onStop()
    }

    companion object {
        @Volatile private var database:Ledger? = null
        fun journal(ctx:android.content.Context):Journal = synchronized(this) {
            val db=database ?: Room.databaseBuilder(ctx.applicationContext,Ledger::class.java,"buzunar.db").addMigrations(migration12,migration23,migration34).build().also{database=it}
            db.journal()
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        quickAdd=savedInstanceState==null&&intent.action=="ro.buzunar.ADD"
        schedulePocket(this)
        lifecycleScope.launch {
            this@MainActivity.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                while(true){
                    today=LocalDate.now()
                    kotlinx.coroutines.delay(1000L*(60-LocalTime.now().second))
                }
            }
        }
        enableEdgeToEdge()
        prompt=lock.attach(this)
        val dao=journal(this)
        setContent {
            MaterialTheme(colorScheme=darkColorScheme(primary=green,surface=gray,onPrimary=black,onSurface=Color.White,background=black,onBackground=Color.White,onSurfaceVariant=Color(0xFFE0E4EB),outline=Color(0xFFB3BCC6),secondary=green,onSecondary=black)){
                Surface(Modifier.fillMaxSize(),color=black,contentColor=Color.White){ App(dao,lock){ lock.request(this@MainActivity,prompt) } }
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
    val activity=LocalContext.current as MainActivity
    val scope=activity.lifecycleScope
    val prefs=settings(activity)
    var planning by remember{mutableStateOf(prefs.planning())}
    val plans by remember{dao.observePlans()}.collectAsState(initial=emptyList())
    val pending by remember{dao.watchPending()}.collectAsState(initial=emptyList())
    val processed by remember{dao.watchReceipts()}.collectAsState(initial=emptyList())
    val localVersion by produceState<String?>(null,all,plans,processed,pending,planning.budget,activity.today,cloud.linked){
        val b=planning.budget
        val date=activity.today
        val schedules=plans
        val ids=processed
        val review=pending
        value=if(cloud.linked)kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default){
            syncVersion(all,schedules,ids,review,b,date)
        } else null
    }
    val dirty=cloud.linked && localVersion!=null && localVersion!=cloud.uploaded
    val forecast=remember(all,plans,planning.budget,activity.today){outlook(all,plans,planning.budget,activity.today)}
    fun updatePlan(p:Planning){planning=p;prefs.storePlanning(p)}
    val undo=remember{SnackbarHostState()}
    val uiScope=rememberCoroutineScope()
    fun offerUndo(message:String,action:suspend ()->Boolean){
        undo.currentSnackbarData?.dismiss()
        uiScope.launch{
            if(undo.showSnackbar(message,tr("Undo","Anulează"),duration=SnackbarDuration.Long)==SnackbarResult.ActionPerformed){
                if(!action())undo.showSnackbar(tr("This transaction has changed.","Tranzacția a fost modificată."))
            }
        }
    }
    val custom by remember{dao.observeCategories()}.collectAsState(initial=emptyList())
    LaunchedEffect(all,tr,activity.today){refreshWidgets(activity)}
    CompositionLocalProvider(LocalCategories provides custom.associateBy{it.name}){
    val hide=activity.privateAmounts
    var page by rememberSaveable {mutableStateOf("Home")}
    var period by rememberSaveable {mutableStateOf(YearMonth.now().toString())}
    var lastMonth by rememberSaveable{mutableStateOf(YearMonth.from(activity.today).toString())}
    LaunchedEffect(activity.today){
        period=activeMonth(period,lastMonth,activity.today)
        lastMonth=YearMonth.from(activity.today).toString()
    }
    val m=YearMonth.parse(period)
    val month=remember(all,m){all.month(m)}
    val rows=month.filter{it.kind!="Opening"}
    var edit by rememberSaveable {mutableStateOf("")}
    var parent by rememberSaveable {mutableStateOf("")}
    var back by rememberSaveable {mutableStateOf("Home")}
    val opening=all.find{it.kind=="Opening"}
    LaunchedEffect(opening!=null,activity.today){
        if(opening!=null){
            if(dao.postDue(activity.today)>0)notifyPocket(activity,"posted",tr("Recurring entries recorded","Tranzacții recurente înregistrate"))
            onReady()
        }
    }
    var saving by remember{mutableStateOf(false)}
    var attempt by remember{mutableStateOf<Attempt?>(null)}
    var deferred by remember{mutableStateOf(false)}
    LaunchedEffect(pending.isEmpty()){if(pending.isEmpty())deferred=false}
    fun conflict(){
        uiScope.launch{undo.showSnackbar(tr("Entry changed or repayment exceeds the balance. Check the loan.",
            "Date modificate sau rambursare peste sold. Verifică împrumutul."))}
    }
    fun submit(input:Attempt,confirmed:Boolean=false){
        if(saving)return
        saving=true
        scope.launch{
            try{
                val row=input.row
                when(dao.saveChecked(row,input.old,confirmed)){
                    WriteResult.DUPLICATE->attempt=input
                    WriteResult.CONFLICT->conflict()
                    WriteResult.SAVED->{
                        if(input.quick){
                            offerUndo(tr("Added · ","Adăugat · ")+row.title){dao.undoFavorite(row)}
                        }else{
                            val list=planning.favorites.filterNot{it==input.old?.favorite()}
                            val next=if(input.star && row.kind in listOf("Expense","Income"))(list+row.favorite()).distinct() else list
                            if(next!=planning.favorites)updatePlan(planning.copy(favorites=next))
                            if(opening!=null && row.kind!="Opening")period=row.day.take(7)
                            page=if(opening==null)"Home" else back
                        }
                    }
                }
            }finally{saving=false}
        }
    }
    fun decide(item:Pending,accept:Boolean){
        if(saving)return
        saving=true
        scope.launch{
            try{
                if(!dao.resolve(item,accept)){deferred=true;conflict()}
            }finally{saving=false}
        }
    }
    val manual=attempt
    val queued=pending.firstOrNull()
    if(manual!=null){
        DuplicatePrompt(manual.row,all.find{it.matchesPurchase(manual.row)},false,saving,
            {attempt=null;submit(manual,true)},{attempt=null},{attempt=null})
    }else if(queued!=null && !deferred && page=="Home" && !cloud.busy && opening!=null){
        DuplicatePrompt(queued.item,all.find{it.matchesPurchase(queued.item)},true,saving,
            {decide(queued,true)},{decide(queued,false)},{deferred=true})
    }
    fun open(row:Entry?=null,loan:String=""){
        back=page;edit=row?.id?:"";parent=loan;page="Form"
    }
    LaunchedEffect(activity.quickAdd){
        if(activity.quickAdd){
            activity.quickAdd=false
            if(opening!=null&&page!="Form")open()
        }
    }
    fun cash(n:Long):String {
        if(hide)return "••••"
        return tr.amount(n)
    }
    val subPage=page in listOf("Backup","Categories","Plans","Alerts","Budget")
    fun leave(){page=when{page=="Form"->back;page=="Budget"->back;subPage&&opening!=null->"Settings";else->"Home"}}
    BackHandler(page!="Home"){leave()}
    Box(Modifier.fillMaxSize(),contentAlignment=Alignment.TopCenter){
    Column(Modifier.safeDrawingPadding().imePadding().widthIn(max=660.dp).fillMaxSize().padding(horizontal=14.dp)){
        Row(Modifier.padding(top=6.dp),verticalAlignment=Alignment.CenterVertically){
            if(subPage) IconButton({leave()}){Icon(Icons.Default.ArrowBack,tr("Back","Înapoi"))}
            if(page=="Form") IconButton({page=back}){Icon(Icons.Default.Close,tr("Cancel","Anulează"))}
            Icon(painterResource(R.drawable.pocket),null,Modifier.size(36.dp),tint=Color.Unspecified)
            Spacer(Modifier.width(8.dp));T("Buzunar",25)
            Spacer(Modifier.weight(1f))
            if(opening==null&&page=="Home") TextButton({page="Backup"}){Text(tr("Restore","Restaurare"))}
            if(opening!=null && page in listOf("Home","Loans","Settings","Stats")){
                IconButton(onClick={activity.toggleAmounts()},modifier=Modifier.size(48.dp),
                    colors=IconButtonDefaults.iconButtonColors(containerColor=if(hide)gray else green,contentColor=if(hide)Color.White else black)){
                    Icon(if(hide)Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        if(hide)tr("Show balances","Arată soldurile") else tr("Hide balances","Ascunde soldurile"),
                        modifier=Modifier.size(25.dp))
                }
            }
        }
        if(hide && !lock.busy && lock.message.isNotBlank() && page in listOf("Home","Stats","Loans"))
            Text(lock.message,color=red)
        if(page=="Home" && opening!=null && pending.isNotEmpty()){
            TextButton({deferred=false}){Text(tr("Review possible duplicates","Verifică posibilele dubluri")+" ("+pending.size+")")}
        }
        if(page in listOf("Home","Settings") && opening!=null && dirty && !cloud.busy){
            TextButton({cloud.ask()}){Text(tr("Unsynced changes · Sync now","Modificări nesincronizate · Sincronizează acum"),color=Color(0xFFFFD873))}
        }
        key(page,opening==null&&page!="Backup"){
        val refresh=page=="Home" && cloud.linked && opening!=null
        val content:@Composable ()->Unit={
            if(subPage){
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                    when(page){
                        "Backup"->Backup(dao,cloud,opening!=null,applyDisplay,{undo.currentSnackbarData?.dismiss();updatePlan(it)})
                        "Budget"->BudgetSettings(planning){
                            updatePlan(it)
                            page=back
                            if(cloud.linked && !cloud.busy)cloud.refresh()
                        }
                        "Categories"->Categories(dao)
                        "Plans"->Plans(dao,tr::amount)
                        "Alerts"->BackgroundSettings()
                    }
                }
            }else if(opening==null||page=="Form"){
                val original=all.find{it.id==edit}
                Editor(original,all,parent,opening==null,planning.favorites,saving,{row,star->
                    submit(Attempt(row,original,star,false))
                },{row->
                    if(!saving){
                        saving=true
                        scope.launch{
                            try{
                                if(dao.deleteChecked(row)){
                                    page=back
                                    offerUndo(tr("Transaction deleted","Tranzacție ștearsă")){dao.undoRemoval(row)}
                                }else conflict()
                            }finally{saving=false}
                        }
                    }
                })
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
                        }
                        MetricCards(
                            Metric(tr("Income","Venituri"),cash(month.total("Income")),green),
                            Metric(tr("Expenses","Cheltuieli"),cash(month.total("Expense")),red)
                        )
                        MetricCards(
                            Metric(tr("Owed to you","Ai de recuperat"),cash(all.outstanding("Lent",m)),green),
                            Metric(tr("You owe","Ai de restituit"),cash(all.outstanding("Borrowed",m)),red)
                        ){page="Loans"}
                        if(m==YearMonth.from(activity.today)){
                            SpendingCard(planning.budget,forecast,hide){back=page;page="Budget"}
                        }
                        if(planning.favorites.isNotEmpty()){
                            T(tr("Favorites","Favorite"),17)
                            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                planning.favorites.forEach{f->
                                    val title=if(f.title==f.category)tr.label(f.category) else f.title
                                    AssistChip(onClick={
                                        submit(Attempt(f.transaction(LocalDate.now()),null,false,true))
                                    },label={Text(title+" · "+tr.amount(if(f.kind=="Expense")-f.cents else f.cents))},
                                        leadingIcon={Icon(Icons.Default.Star,null,tint=green)})
                                }
                            }
                        }
                        T(tr("Today’s transactions","Tranzacții de azi"),18)
                        if(cloud.status.isNotBlank()) Text(tr.syncText(cloud.status),fontSize=13.sp,color=Color.LightGray)
                        val daily=remember(all,activity.today){all.onDay(activity.today)}
                        if(daily.isEmpty())Text(tr("No transactions today.","Nicio tranzacție azi."))
                        else Transactions(daily,tr::amount){open(it)}
                    }
                    "History"->History(m,rows,tr::amount){open(it)}
                    "Stats"->Stats(m,all,::cash)
                    "Loans"->{
                        T(tr("Loans · all dates","Împrumuturi · toate datele"))
                        Go(tr("Add loan","Adaugă împrumut")){open(loan="new")}
                        all.filter{it.kind in listOf("Lent","Borrowed")}.forEach { l->
                            val rest=all.remaining(l)
                            Tile(l.title,tr.label(l.kind)+" · "+if(rest==0L)tr("Settled","Achitat") else tr("Due ","Scadent la ")+if(l.due.isEmpty())"—" else tr.date(l.due),cash(rest),"Loan"){open(l)}
                            if(rest>0) TextButton({open(loan=l.id)}){Text(if(l.kind=="Lent")tr("They paid me back","Mi-a dat bani înapoi") else tr("I paid them back","Am dat bani înapoi"))}
                            all.filter{it.parent==l.id}.forEach{r->Tile(tr.label(r.kind),tr.date(r.day),cash(r.cents),"Loan"){open(r)}}
                        }
                    }
                    "Settings"->{
                        T(tr("Settings","Setări"))
                        Tile(tr("Budget & payday","Buget și salariu"),tr("Weekly target and daily allowance","Limită săptămânală și disponibil zilnic"),"","Salary"){back=page;page="Budget"}
                        if(planning.favorites.isNotEmpty()){
                            T(tr("Favorites","Favorite"),17)
                            planning.favorites.forEach{f->
                                Row(verticalAlignment=Alignment.CenterVertically){
                                    Box(Modifier.weight(1f)){Text((if(f.title==f.category)tr.label(f.category) else f.title)+" · "+tr.amount(if(f.kind=="Expense")-f.cents else f.cents))}
                                    TextButton({updatePlan(planning.copy(favorites=planning.favorites-f))}){Text(tr("Remove","Elimină"))}
                                }
                            }
                        }
                        Tile(tr("Backup & restore","Copie și restaurare"),tr("Encrypted file","Fișier criptat"),"","Bills"){page="Backup"}
                        Tile(tr("Recurring","Recurente"),tr("Automatic entries","Înregistrări automate"),"","Salary"){page="Plans"}
                        Tile(tr("Categories","Categorii"),tr("Icons and colors","Pictograme și culori"),"","Groceries"){page="Categories"}
                        Tile(tr("Notifications & widgets","Notificări și widgeturi"),tr("Alerts and privacy","Alerte și confidențialitate"),"","Health"){page="Alerts"}
                        Preferences(tr,false,applyDisplay)
                        LockSettings(lock,authenticate)
                        Tile(tr("Starting balance","Sold inițial"),tr.date(opening.day),cash(opening.cents),"Salary"){open(opening)}
                        Tile(tr("Loans","Împrumuturi"),tr("Manage repayments","Gestionează rambursările"),"","Loan"){page="Loans"}
                        CloudSettings(cloud)
                        Text("Buzunar 0.5.0")
                    }
                }
            }
        }}
        if(refresh) PullToRefreshBox(isRefreshing=cloud.busy,onRefresh={cloud.ask()},modifier=Modifier.weight(1f)){content()}
        else Box(Modifier.weight(1f)){content()}
        }
        SnackbarHost(undo)
        if(opening!=null&&page!="Form")Nav(page){if(it=="+")open() else page=it}
    }
}
}
}
