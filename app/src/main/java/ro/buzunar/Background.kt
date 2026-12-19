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
    var snapshot:WidgetSummary?=null
    for(wide in listOf(false,true)){
        val cls=if(wide)WideWidget::class.java else PocketWidget::class.java
        val ids=manager.getAppWidgetIds(ComponentName(ctx,cls))
        if(ids.isEmpty())continue
        val s=snapshot ?: data.snapshot().widgetSummary(LocalDate.now()).also{snapshot=it}
        val view=RemoteViews(ctx.packageName,if(wide)R.layout.widget_wide else R.layout.widget_small)
        val change=s.change
        val comparison=if(change==null)tr("No average yet","Fără medie")
            else {
                val arrow=when{change>0->"↑";change<0->"↓";else->"="}
                val pct=kotlin.math.abs(change)
                val value=if(pct>0 && pct<0.1)"<0.1" else String.format(tr.locale,"%.1f",pct)
                "$arrow $value%"+if(wide)tr(" vs. daily average"," față de media zilnică") else tr(" vs avg"," vs medie")
            }
        view.setTextViewText(R.id.todayLabel,tr("Spent today","Cheltuit azi"))
        view.setTextViewText(R.id.balance,tr.amount(s.spent))
        view.setTextViewText(R.id.trend,comparison)
        view.setTextColor(R.id.trend,if(change!=null && change>0)0xFF85271D.toInt() else 0xFF124734.toInt())
        val counts=if(wide)tr("Transactions   ·   ${s.todayCount} today   ·   ${s.monthCount} this month",
            "Tranzacții   ·   ${s.todayCount} azi   ·   ${s.monthCount} luna asta")
            else tr("Tx: ${s.todayCount} today · ${s.monthCount} mo.","Tr.: ${s.todayCount} azi · ${s.monthCount} lună")
        view.setTextViewText(R.id.detail,counts)
        view.setOnClickPendingIntent(R.id.pocket,launch(ctx))
        view.setOnClickPendingIntent(R.id.add,launch(ctx,true))
        view.setContentDescription(R.id.add,tr("Add","Adaugă"))
        manager.updateAppWidget(ids,view)
    }
}
private const val CHANNEL="buzunar_reminders"
fun notifyPocket(ctx:Context,key:String,body:String){
    val prefs=settings(ctx)
    if(!prefs.getBoolean("alerts",false)||!NotificationManagerCompat.from(ctx).areNotificationsEnabled())return
    val manager=ctx.getSystemService(NotificationManager::class.java)?:return
    manager.createNotificationChannel(NotificationChannel(CHANNEL,"Buzunar",NotificationManager.IMPORTANCE_DEFAULT))
    val msg=NotificationCompat.Builder(ctx,CHANNEL).setSmallIcon(R.drawable.pocket).setContentTitle("Buzunar")
        .setContentText(body).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setAutoCancel(true).setContentIntent(launch(ctx)).build()
    try{manager.notify(key,1,msg)}catch(_:SecurityException){return}
}

class PocketWorker(ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params){
    override suspend fun doWork():Result{
        val ctx=applicationContext
        val dao=MainActivity.journal(ctx)
        val today=LocalDate.now()
        val count=dao.postDue(today)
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
    val job=PeriodicWorkRequestBuilder<PocketWorker>(6,TimeUnit.HOURS).build()
    WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("pocket-maintenance",ExistingPeriodicWorkPolicy.KEEP,job)
}

@Composable fun BackgroundSettings(){
    val ctx=LocalContext.current
    val tr=LocalDisplay.current
    val prefs=settings(ctx)
    var enabled by remember{mutableStateOf(prefs.getBoolean("alerts",false)&&NotificationManagerCompat.from(ctx).areNotificationsEnabled())}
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
    T(tr("Widgets","Widgeturi"))
    Text(tr("Long press the home screen → Widgets → Buzunar. Choose 2×2 or 4×2.",
        "Ține apăsat pe ecranul principal → Widgeturi → Buzunar. Alege 2×2 sau 4×2."))
    Text(tr("Widgets show today’s spending without authentication. The arrow compares it with the average over completed days this month, including days with no spending.",
        "Cheltuielile de azi se văd pe widget fără autentificare. Săgeata le compară cu media zilelor încheiate din luna aceasta, inclusiv zilele fără cheltuieli."))
}
