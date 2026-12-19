package ro.buzunar

import android.os.Bundle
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

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow

val LocalCategories=staticCompositionLocalOf<Map<String,Category>>{emptyMap()}
val palette=listOf(green,red,Color(0xFFFFD873),Color(0xFF82D4FF),Color(0xFFD8B6FF),Color(0xFFFFA4D9))
@Composable fun iconFor(name:String)=cats[LocalCategories.current[name]?.icon?:name]?:Icons.Default.Label

@Composable fun Categories(dao:Journal){
    val tr=LocalDisplay.current
    val custom=LocalCategories.current
    val scope=rememberCoroutineScope()
    var name by rememberSaveable{mutableStateOf("")}
    var kind by rememberSaveable{mutableStateOf("Expense")}
    var icon by rememberSaveable{mutableStateOf("Groceries")}
    var color by rememberSaveable{mutableStateOf(0)}
    T(tr("Categories","Categorii"))
    Choices(listOf("Expense","Income"),kind){kind=it}
    Field(tr("Name","Nume"),name){name=it.take(40)}
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){
        palette.forEachIndexed{i,c->
            IconButton({color=i},Modifier.background(c,round)){
                if(i==color) Icon(Icons.Default.Check,tr("Selected","Selectată"),tint=black)
            }
        }
    }
    cats.keys.chunked(5).forEach{group->
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
            group.forEach{key->
                IconButton({icon=key},Modifier.background(if(icon==key)palette[color] else gray,round)){
                    Icon(cats.getValue(key),tr.label(key),tint=if(icon==key)black else Color.White)
                }
            }
        }
    }
    val key=name.trim()
    if(key.isNotBlank()&&key !in listOf("Loan","Opening")){
        Go(if(key in custom)tr("Update style","Actualizează stilul") else tr("Save category","Salvează categoria")){
            val item=Category(key,kind,icon,color)
            scope.launch{dao.saveCategory(item);name=""}
        }
        custom[key]?.let{item->
            TextButton({scope.launch{dao.removeCategory(item);name=""}}){Text(tr("Remove preset · keep history","Elimină presetarea · păstrează istoricul"),color=red)}
        }
    }
    custom.values.forEach{item->
        Tile(item.name,tr.label(item.kind),tr("Edit","Editează"),item.name){
            name=item.name;kind=item.kind;icon=item.icon;color=item.color
        }
    }
}

private val periods=listOf("Daily","Weekly","Monthly","Yearly")
@Composable fun Plans(dao:Journal,money:(Long)->String){
    val tr=LocalDisplay.current
    val list by remember{dao.observePlans()}.collectAsState(initial=emptyList())
    val scope=rememberCoroutineScope()
    var adding by rememberSaveable{mutableStateOf(false)}
    var kind by rememberSaveable{mutableStateOf("Expense")}
    var title by rememberSaveable{mutableStateOf("")}
    var amount by rememberSaveable{mutableStateOf("")}
    var cat by rememberSaveable{mutableStateOf("Bills")}
    var start by rememberSaveable{mutableStateOf(LocalDate.now().toString())}
    var frequency by rememberSaveable{mutableStateOf("Monthly")}
    var removal by remember{mutableStateOf<Plan?>(null)}
    var saving by remember{mutableStateOf(false)}
    T(tr("Recurring transactions","Tranzacții recurente"))
    if(!adding)Go(tr("New schedule","Adaugă recurență")){adding=true}
    else {
        Choices(listOf("Expense","Income"),kind){kind=it;cat=if(it=="Income")"Salary" else "Bills"}
        Field(tr("Title","Titlu"),title){title=it}
        OutlinedTextField(amount,{amount=it},Modifier.fillMaxWidth(),singleLine=true,shape=round,
            label={Text(tr("Amount","Sumă")+" · "+tr.label(tr.unit))},keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
        val options=(LocalCategories.current.values.filter{it.kind==kind}.map{it.name}+
            if(kind=="Income")listOf("Salary","Other") else cats.keys.filter{it!="Loan"&&it!="Salary"}).distinct()
        Row(Modifier.horizontalScroll(rememberScrollState())){
            options.forEach{key->FilterChip(selected=cat==key,onClick={cat=key},label={Text(tr.label(key))});Spacer(Modifier.width(6.dp))}
        }
        periods.chunked(2).forEach{Choices(it,frequency){frequency=it}}
        DateField(false,start){start=it}
        val n=parseAmount(amount)?.let{toLei(it,tr.rate)}
        val valid=LocalDate.parse(start)>=LocalDate.now()
        if(!valid)Text(tr("Choose today or a future date.","Alege azi sau o dată viitoare."),color=red)
        Text(tr("Starts on the chosen date. Paused dates are skipped.","Începe la data aleasă. Zilele din pauză sunt omise."))
        if(valid&&title.isNotBlank()&&n!=null&&n>0&&!saving)Go(tr("Save schedule","Salvează recurența")){
            saving=true
            val plan=Plan(UUID.randomUUID().toString(),title.trim(),cat,kind,n,start,frequency)
            scope.launch{
                dao.savePlan(plan)
                dao.postDue(LocalDate.now())
                title="";amount="";adding=false;saving=false
            }
        }
        TextButton({adding=false}){Text(tr("Cancel","Anulează"))}
    }
    list.forEach{p->
        Column(Modifier.fillMaxWidth().background(gray,round).padding(14.dp)){
            T(p.title,18)
            T(money(if(p.kind=="Expense")-p.cents else p.cents),19,if(p.kind=="Expense")red else green)
            Text(tr.label(p.category)+" · "+tr.label(p.frequency)+" · "+if(p.paused)tr("Paused","În pauză") else tr.date(p.date().toString()))
            Row{
                TextButton({scope.launch{
                    dao.savePlan(if(p.paused)p.after(LocalDate.now()) else p.copy(paused=true))
                    dao.postDue(LocalDate.now())
                }}){Text(if(p.paused)tr("Resume","Reia") else tr("Pause","Pauză"))}
                TextButton({removal=p}){Text(tr("Stop","Oprește"),color=red)}
            }
        }
    }
    removal?.let{p->
        AlertDialog(onDismissRequest={removal=null},title={Text(tr("Stop future entries?","Oprești înregistrările viitoare?"))},
            text={Text(tr("Past entries will be kept.","Istoricul rămâne intact."))},
            confirmButton={TextButton({scope.launch{dao.removePlan(p)};removal=null}){Text(tr("Stop","Oprește"))}},
            dismissButton={TextButton({removal=null}){Text(tr("Cancel","Anulează"))}})
    }
}
