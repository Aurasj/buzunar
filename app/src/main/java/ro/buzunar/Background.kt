package ro.buzunar

import android.app.*
import android.appwidget.*
import android.content.*
import android.os.Build
import android.widget.RemoteViews
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.time.*
import java.util.concurrent.TimeUnit

fun settings(ctx:Context)=ctx.getSharedPreferences("settings",0)
fun display(ctx:Context)=Display(settings(ctx).getString("language","ro")=="ro",settings(ctx).getString("rate","").orEmpty())
private fun launch(ctx:Context,add:Boolean=false):PendingIntent {
    val intent=Intent(ctx,MainActivity::class.java).apply{
        flags=Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        if(add)action="ro.buzunar.ADD"
    }
    return PendingIntent.getActivity(ctx,if(add)1 else 0,intent,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
open class PocketWidget:AppWidgetProvider(){
    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray){
        val pending=goAsync()
        CoroutineScope(Dispatchers.IO).launch{
            try{refreshWidgets(context)}finally{pending.finish()}
        }
    }
}
class WideWidget:PocketWidget()

suspend fun refreshWidgets(ctx:Context){
    val manager=AppWidgetManager.getInstance(ctx)
    val tr=display(ctx)
    val data by lazy { MainActivity.journal(ctx) }
    val today=LocalDate.now()
    var snapshot:List<Entry>?=null
    for(wide in listOf(false,true)){
        val cls=if(wide)WideWidget::class.java else PocketWidget::class.java
        val ids=manager.getAppWidgetIds(ComponentName(ctx,cls))
        if(ids.isEmpty())continue
        val rows=snapshot ?: data.snapshot().also{snapshot=it}
        val s=rows.widgetSummary(today)
        val view=RemoteViews(ctx.packageName,if(wide)R.layout.widget_wide else R.layout.widget_small)
        val change=s.change
        val comparison=if(change==null)tr("No baseline yet","Încă nu există medie")
            else {
                val arrow=when{change>0->"↑";change<0->"↓";else->"="}
                val pct=kotlin.math.abs(change)
                val value=if(pct>0 && pct<0.1)tr("<0.1","<0,1") else String.format(tr.locale,if(pct%1.0==0.0)"%.0f" else "%.1f",pct)
                "$arrow $value%"+if(wide)tr(" vs. daily average"," față de media zilnică") else tr(" vs avg"," față de medie")
            }
        view.setTextViewText(R.id.todayLabel,tr("Spent today","Cheltuit azi"))
        view.setTextViewText(R.id.balance,tr.amount(s.spent))
        view.setTextViewText(R.id.trend,comparison)
        view.setTextColor(R.id.trend,when {
            change==null || change==0.0 -> 0xFFC3D0CF.toInt()
            change>0 -> 0xFFFFA89B.toInt()
            else -> 0xFF91FBB5.toInt()
        })
        view.setTextViewText(R.id.dayCount,s.todayCount.toString())
        view.setTextViewText(R.id.monthCount,s.monthCount.toString())
        view.setTextViewText(R.id.dayCaption,if(wide)tr("Entries today","Tranzacții azi") else tr("Today","Azi"))
        view.setTextViewText(R.id.monthCaption,if(wide)tr("This month","Luna aceasta") else tr("This month","Luna asta"))
        view.setContentDescription(R.id.dayCount,tr("Transactions today","Tranzacții azi")+" "+s.todayCount)
        view.setContentDescription(R.id.monthCount,tr("Transactions this month","Tranzacții luna aceasta")+" "+s.monthCount)
        if(wide){
            val week=rows.weekExpenses(today)
            view.setImageViewBitmap(R.id.weekChart,weekChart(week,tr))
            view.setContentDescription(R.id.weekChart,week.joinToString(", "){tr.date(it.first.toString())+" "+tr.amount(it.second)})
        }
        view.setOnClickPendingIntent(R.id.pocket,launch(ctx))
        view.setOnClickPendingIntent(R.id.add,launch(ctx,true))
        view.setContentDescription(R.id.add,tr("Add","Adaugă"))
        manager.updateAppWidget(ids,view)
    }
}
private fun weekChart(week:List<Pair<LocalDate,Long>>,tr:Display):android.graphics.Bitmap {
    val bitmap=android.graphics.Bitmap.createBitmap(420,240,android.graphics.Bitmap.Config.ARGB_8888)
    val canvas=android.graphics.Canvas(bitmap)
    val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{
        textAlign=android.graphics.Paint.Align.CENTER
        typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL)
        textSize=33f
    }
    val max=week.maxOf{it.second}.coerceAtLeast(1L)
    val labels=if(tr.ro)listOf("Lu","Ma","Mi","Jo","Vi","Sâ","Du") else listOf("Mo","Tu","We","Th","Fr","Sa","Su")
    week.forEachIndexed{i,(date,amount)->
        val x=30f+60f*i
        val current=i==week.lastIndex
        val height=if(amount==0L)0f else (150f*amount/max).coerceAtLeast(12f)
        paint.color=0xFF30423F.toInt()
        canvas.drawRoundRect(x-16,14f,x+16,164f,16f,16f,paint)
        paint.color=if(current)0xFF91FBB5.toInt() else 0xFF70AE99.toInt()
        if(height>0f)canvas.drawRoundRect(x-16,164f-height,x+16,164f,16f,16f,paint)
        if(!current)paint.color=0xFFC3D0CF.toInt()
        canvas.drawText(labels[date.dayOfWeek.value-1],x,218f,paint)
    }
    return bitmap
}

private const val CHANNEL="buzunar_reminders"
fun notifyPocket(ctx:Context,key:String,body:String):Boolean{
    val prefs=settings(ctx)
    if(!prefs.getBoolean("alerts",false)||!NotificationManagerCompat.from(ctx).areNotificationsEnabled())return false
    val manager=ctx.getSystemService(NotificationManager::class.java)?:return false
    manager.createNotificationChannel(NotificationChannel(CHANNEL,"Buzunar",NotificationManager.IMPORTANCE_DEFAULT))
    val msg=NotificationCompat.Builder(ctx,CHANNEL).setSmallIcon(R.drawable.pocket).setContentTitle("Buzunar")
        .setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(body)).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setAutoCancel(true).setContentIntent(launch(ctx)).build()
    if(manager.getNotificationChannel(CHANNEL)?.importance==NotificationManager.IMPORTANCE_NONE)return false
    return try{manager.notify(key,1,msg);true}catch(_:SecurityException){false}
}

private val weeklyLock=kotlinx.coroutines.sync.Mutex()
private suspend fun weeklySummary(ctx:Context,dao:Journal)=weeklyLock.withLock{
    val sunday=summarySunday(LocalDateTime.now())?:return@withLock
    val prefs=settings(ctx)
    if(!prefs.getBoolean("alerts",false) || !prefs.getBoolean("weekly",true) ||
        prefs.getString("lastSunday",null)==sunday.toString())return@withLock
    val rows=dao.snapshot()
    if(rows.none{it.kind=="Opening"})return@withLock
    val w=rows.weekReview(sunday)
    val tr=display(ctx)
    val count=if(w.count==1)tr("1 transaction","1 tranzacție") else w.count.toString()+tr(" transactions"," tranzacții")
    val trend=when{
        w.expenses==0L->tr("No expenses","Fără cheltuieli")
        w.previous==0L->tr("No previous spending","Fără cheltuieli săptămâna trecută")
        w.expenses==w.previous->tr("Spending unchanged","Cheltuieli neschimbate")
        else->tr("Spending ","Cheltuieli ")+String.format(tr.locale,"%+.1f%%",100.0*(w.expenses-w.previous)/w.previous)+
            tr(" vs last week"," față de săptămâna trecută")
    }
    if(notifyPocket(ctx,"weekly",tr("Weekly summary","Rezumat săptămânal")+" · "+count+" · "+trend))
        prefs.edit().putString("lastSunday",sunday.toString()).apply()
    Unit
}

private fun scheduleSummary(ctx:Context){
    val now=ZonedDateTime.now()
    val sunday=now.toLocalDate().plusDays(7L-now.dayOfWeek.value)
    val target=sunday.atTime(20,0).atZone(now.zone)
    val next=if(target.isAfter(now))target else target.plusWeeks(1)
    val job=OneTimeWorkRequestBuilder<WeeklyWorker>()
        .setInitialDelay(Duration.between(now,next).toMillis(),TimeUnit.MILLISECONDS).build()
    WorkManager.getInstance(ctx).enqueueUniqueWork("weekly-"+next.toLocalDate(),ExistingWorkPolicy.KEEP,job)
}
class WeeklyWorker(ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params){
    override suspend fun doWork():Result{
        val ctx=applicationContext
        scheduleSummary(ctx)
        if(settings(ctx).getBoolean("alerts",false)){
            val dao=MainActivity.journal(ctx)
            dao.postDue(LocalDate.now())
            weeklySummary(ctx,dao)
        }
        return Result.success()
    }
}

class PocketWorker(ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params){
    override suspend fun doWork():Result{
        val ctx=applicationContext
        val dao=MainActivity.journal(ctx)
        val today=LocalDate.now()
        val count=dao.postDue(today)
        weeklySummary(ctx,dao)
        refreshWidgets(ctx)
        dailyCopy(ctx,dao)
        val prefs=settings(ctx)
        if(!prefs.getBoolean("alerts",false))return Result.success()
        val tr=display(ctx)
        if(count>0)notifyPocket(ctx,"posted",tr("Recurring entries recorded","Tranzacții recurente înregistrate"))
        val tomorrow=today.plusDays(1)
        val rows=dao.snapshot()
        fun once(key:String,text:String){
            if(prefs.getString(key,null)==today.toString())return
            notifyPocket(ctx,key,text)
            prefs.edit().putString(key,today.toString()).apply()
        }
        if(dao.plans().any{!it.paused&&it.date()==tomorrow})
            once("scheduled",tr("Recurring transaction tomorrow","Ai o tranzacție recurentă mâine"))
        if(rows.any{it.kind in listOf("Lent","Borrowed") && it.due in listOf(today.toString(),tomorrow.toString()) && rows.remaining(it)>0})
            once("loans",tr("Loan due today or tomorrow","Ai o scadență azi sau mâine"))
        if(today.dayOfMonth==1&&rows.month(YearMonth.now().minusMonths(1)).isNotEmpty())
            once("report",tr("Last month’s report is ready","Raportul lunii trecute este disponibil"))
        return Result.success()
    }
}
fun schedulePocket(ctx:Context){
    scheduleSummary(ctx)
    val job=PeriodicWorkRequestBuilder<PocketWorker>(6,TimeUnit.HOURS).build()
    WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("pocket-maintenance",ExistingPeriodicWorkPolicy.KEEP,job)
}

@Composable fun BackgroundSettings(){
    val ctx=LocalContext.current
    val tr=LocalDisplay.current
    val prefs=settings(ctx)
    var enabled by remember{mutableStateOf(prefs.getBoolean("alerts",false)&&NotificationManagerCompat.from(ctx).areNotificationsEnabled())}
    var weekly by remember{mutableStateOf(prefs.getBoolean("weekly",true))}
    var denied by remember{mutableStateOf(false)}
    fun setAlerts(value:Boolean){
        enabled=value
        prefs.edit().putBoolean("alerts",value).apply()
        if(!value)NotificationManagerCompat.from(ctx).cancelAll()
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        denied=!granted
        setAlerts(granted)
    }
    T(tr("Notifications","Notificări"))
    Text(tr("Upcoming payments, loans, monthly reports and new Dot imports. No amounts in alerts.",
        "Plăți programate, scadențe, rapoarte lunare și importuri Dot. Fără sume în notificări."))
    Switch(checked=enabled,onCheckedChange={on->
        if(on&&Build.VERSION.SDK_INT>=33)permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else {denied=on&&!NotificationManagerCompat.from(ctx).areNotificationsEnabled();setAlerts(on&&!denied)}
    })
    if(denied)Text(tr("Allow notifications in Android settings.","Permite notificările în setările Android."))
    T(tr("Weekly summary","Rezumat săptămânal"),17)
    Text(tr("Sunday around 8 pm. Transaction count and spending change, without amounts.",
        "Duminică în jurul orei 20. Numărul de tranzacții și evoluția cheltuielilor, fără sume."))
    Switch(checked=enabled && weekly,enabled=enabled,onCheckedChange={
        weekly=it
        prefs.edit().putBoolean("weekly",it).apply()
        if(!it)NotificationManagerCompat.from(ctx).cancel("weekly",1)
    })
    T(tr("Widgets","Widgeturi"))
    Text(tr("Long press the home screen → Widgets → Buzunar. Choose 2×2 or 4×2.",
        "Ține apăsat pe ecranul principal → Widgeturi → Buzunar. Alege 2×2 sau 4×2."))
    Text(tr("Widgets show today’s spending without authentication. The arrow compares it with the average over completed days this month, including days with no spending.",
        "Cheltuielile de azi se văd pe widget fără autentificare. Săgeata le compară cu media zilelor încheiate din luna aceasta, inclusiv zilele fără cheltuieli."))
}
