package ro.buzunar

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.*
import java.time.format.DateTimeFormatter
import org.json.*

fun Planning.json()=JSONObject().put("weekly",budget.weekly).put("payday",budget.payday)
    .put("favorites",JSONArray(favorites.map{listOf(it.kind,it.cents,it.category,it.title,it.note)}))
fun readPlanning(obj:JSONObject):Planning {
    val b=Budget(obj.getLong("weekly"),obj.getInt("payday"))
    require(b.weekly in 0L..999999999999L && b.payday in 0..31)
    val a=obj.getJSONArray("favorites")
    val favorites=List(a.length()){i->
        val r=a.getJSONArray(i)
        Favorite(r.getString(0),r.getLong(1),r.getString(2),r.getString(3),r.getString(4)).also{
            require(it.kind in listOf("Expense","Income") && it.cents in 1L..999999999999L)
        }
    }
    return Planning(b,favorites.distinct())
}
fun SharedPreferences.planning()=getString("planning",null)?.let{readPlanning(JSONObject(it))}?:Planning()
fun SharedPreferences.storePlanning(data:Planning){edit().putString("planning",data.json().toString()).apply()}

@Composable fun BudgetSettings(data:Planning,save:(Planning)->Unit){
    val tr=LocalDisplay.current
    val b=data.budget
    val initial=if(tr.rate.isEmpty())b.weekly else euro(b.weekly,tr.rate)
    val original=if(b.weekly>0)initial.toBigDecimal().movePointLeft(2).toPlainString() else ""
    var limit by rememberSaveable{mutableStateOf(original)}
    var payday by rememberSaveable{mutableStateOf(if(b.payday>0)b.payday.toString() else "")}
    val value=if(limit.isBlank())0L else if(limit==original)b.weekly else parseAmount(limit)?.let{toLei(it,tr.rate)}
    val day=if(payday.isBlank())0 else payday.toIntOrNull()
    T(tr("Budget & payday","Buget și salariu"))
    Text(tr("Monday to Sunday. The target never blocks a purchase.","De luni până duminică. Poți depăși bugetul oricând."))
    OutlinedTextField(limit,{limit=it},Modifier.fillMaxWidth(),singleLine=true,shape=round,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
        label={Text(tr("Weekly budget","Buget săptămânal")+" ("+tr.label(tr.unit)+")")})
    OutlinedTextField(payday,{payday=it},Modifier.fillMaxWidth(),singleLine=true,shape=round,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
        label={Text(tr("Payday (1–31)","Ziua salariului (1–31)"))})
    Text(tr("On payday the estimate rolls forward. Short months use their last day. Log your salary separately.",
        "În ziua salariului începe perioada următoare. În lunile scurte folosim ultima zi. Înregistrează salariul separat."))
    Text(tr("We reserve scheduled expenses and loan payments due before payday. Clear a field to turn it off.",
        "Scădem cheltuielile recurente și datoriile scadente înainte de salariu. Golește un câmp ca să dezactivezi opțiunea."))
    Text(tr("When Sheets is connected, Dot can read these estimates at the next sync.",
        "Dacă ai conectat Sheets, Dot poate citi estimările după sincronizare."),color=green)
    if(value!=null && (limit.isBlank()||value>0) && day!=null && (payday.isBlank()||day in 1..31))
        Go(tr("Save","Salvează")){save(data.copy(budget=Budget(value,day)))}
    else Text(tr("Enter a positive amount and a day from 1 to 31.","Verifică suma și ziua salariului (1–31)."),color=red)
}

@Composable fun SpendingCard(b:Budget,o:Outlook,hidden:Boolean,edit:()->Unit){
    val tr=LocalDisplay.current
    fun cash(n:Long)=if(hidden)"••••" else tr.amount(n)
    if(b.weekly==0L && o.payday==null){
        TextButton(edit,Modifier.fillMaxWidth()){Text(tr("Set weekly budget & payday","Setează bugetul și ziua salariului"))}
        return
    }
    var expanded by rememberSaveable(o.monday.toString(),b.weekly){mutableStateOf(false)}
    val details=b.weekly==0L || expanded
    Column(Modifier.fillMaxWidth().clip(round).background(gray)){
        if(b.weekly>0){
            val ratio=o.weeklySpent.toDouble()/b.weekly
            val over=o.weeklySpent>b.weekly
            val toggle=if(expanded)tr("Collapse budget","Restrânge bugetul")
                else tr("Show budget details","Arată detaliile bugetului")
            Column(Modifier.fillMaxWidth().clickable(onClickLabel=toggle,role=androidx.compose.ui.semantics.Role.Button){
                expanded=!expanded
            }.padding(15.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
                T(tr("Weekly budget","Buget săptămânal"),17)
                Box(Modifier.fillMaxWidth().height(9.dp).clip(round).background(Color(0xFF464C50))){
                    Box(Modifier.fillMaxHeight().fillMaxWidth(if(over)1f else ratio.toFloat()).background(green))
                    if(over)Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth((1-1/ratio).toFloat().coerceAtLeast(.01f)).background(red))
                }
            }
        }
        if(details){
            Column(Modifier.fillMaxWidth().padding(start=15.dp,end=15.dp,top=if(b.weekly>0)0.dp else 15.dp,bottom=6.dp),
                verticalArrangement=Arrangement.spacedBy(9.dp)){
                if(b.weekly>0){
                    val over=o.weeklySpent>b.weekly
                    T(String.format(tr.locale,"%.1f%%",100.0*o.weeklySpent/b.weekly),16,if(over)red else green)
                    if(hidden)Text(tr("Tap the eye to see amounts.","Apasă pe ochi pentru a vedea sumele."))
                    else {
                        Text(cash(o.weeklySpent)+" / "+cash(b.weekly),fontSize=15.sp)
                        if(over)Text(tr("Over target by ","Depășire de ")+cash(o.weeklySpent-b.weekly),color=red)
                        else Text(tr("Left this week · ","Mai ai săptămâna asta · ")+cash(b.weekly-o.weeklySpent),color=green)
                    }
                }
                if(o.payday!=null){
                    if(b.weekly>0)HorizontalDivider(color=Color(0xFF44484E))
                    T(tr("Until payday","Până la salariu")+" · "+tr.date(o.payday.toString()),16)
                    if(o.available<0 && !hidden)T(tr("Shortfall ","Deficit ")+cash(-o.available),18,red)
                    else {
                        T(tr("Left today · ","Mai ai azi · ")+cash(o.leftToday),19,green)
                        Text(tr("Daily average · ","Media pe zi · ")+cash(o.daily),fontSize=14.sp)
                    }
                    Text(tr("Available ","Disponibil ")+cash(o.available)+" · "+o.days+(if(o.days==1)tr(" day"," zi") else tr(" days"," zile")),fontSize=14.sp)
                    if(!hidden)Text(tr("Reserved for payments · ","Rezervat pentru plăți · ")+cash(o.due+o.scheduled),fontSize=14.sp)
                }
                TextButton(onClick=edit,modifier=Modifier.fillMaxWidth()){
                    Text(tr("Edit budget & payday","Modifică bugetul și ziua salariului"))
                }
            }
        }
    }
}

@Composable fun CompareMonths(m:YearMonth,all:List<Entry>,money:(Long)->String){
    val tr=LocalDisplay.current
    var offset by rememberSaveable(m.toString()){mutableStateOf(1)}
    val previous=m.minusMonths(offset.toLong())
    val today=LocalDate.now()
    val cutoff=if(m==YearMonth.from(today))today.dayOfMonth else 31
    val a=all.totalsThrough(m,cutoff)
    val b=all.totalsThrough(previous,cutoff)
    val fmt=DateTimeFormatter.ofPattern("MMM yyyy",tr.locale)
    Column(Modifier.fillMaxWidth().background(gray,round).padding(14.dp),verticalArrangement=Arrangement.spacedBy(9.dp)){
        T(tr("Compare months","Comparație între luni"),18)
        Row(verticalAlignment=Alignment.CenterVertically){
            IconButton({offset++}){Icon(Icons.Default.ChevronLeft,tr("Earlier","Mai devreme"))}
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center){T(previous.format(fmt)+" → "+m.format(fmt),15)}
            IconButton({offset--},enabled=offset>1){Icon(Icons.Default.ChevronRight,tr("Later","Mai târziu"))}
        }
        if(cutoff<31)Text(tr("Through day ","Până în ziua ")+cutoff,fontSize=14.sp)
        if(all.none{it.day<=previous.atEndOfMonth().toString()})Text(tr("No records yet for that period.","Nu există încă date pentru acea perioadă."))
        else {
            @Composable fun line(name:String,old:Long,now:Long,expense:Boolean=false){
                val diff=now-old
                HorizontalDivider(color=Color(0xFF464C50))
                T(name,15)
                val value=money(now)
                if(!value.startsWith("•")){
                    Text(money(old)+" → "+value,fontSize=15.sp)
                    val pct=if(old>0)String.format(tr.locale," (%+.1f%%)",100.0*diff/old) else ""
                    Text((if(diff>0)"+" else "")+money(diff)+pct,color=if(diff==0L)Color.LightGray else if((diff>0) xor expense)green else red)
                }else Text(value)
            }
            line(tr("Income","Venituri"),b.income,a.income)
            line(tr("Expenses","Cheltuieli"),b.expenses,a.expenses,true)
            line(tr("Net savings","Economii nete"),b.net,a.net)
        }
    }
}
