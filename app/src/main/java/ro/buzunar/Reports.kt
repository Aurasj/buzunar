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

@Composable fun Transactions(rows:List<Entry>,money:(Long)->String,edit:(Entry)->Unit){
    if(rows.isEmpty())Text("No transactions yet. Tap + to add one.")
    rows.forEach { r->
        Tile(r.title,r.category+" · "+r.day+"\n"+r.kind,money(r.delta),r.category){edit(r)}
    }
}
@Composable fun History(m:YearMonth,rows:List<Entry>,money:(Long)->String,edit:(Entry)->Unit){
    var query by rememberSaveable{mutableStateOf("")}
    var mode by rememberSaveable{mutableStateOf("List")}
    var selected by rememberSaveable(m.toString()){mutableStateOf(0)}
    Field("Search transactions",query){query=it}
    Choices(listOf("List","Calendar"),mode){mode=it}
    val list=rows.filter{(it.title+" "+it.category+" "+it.note+" "+it.kind).contains(query,true)}
    if(mode=="Calendar"){
        Row{listOf("Mo","Tu","We","Th","Fr","Sa","Su").forEach{Box(Modifier.weight(1f),contentAlignment=Alignment.Center){T(it,14)}}}
        val offset=m.atDay(1).dayOfWeek.value-1
        (1-offset..42-offset).chunked(7).forEach{week->
            Row{week.forEach{d->
                if(d in 1..m.lengthOfMonth()){
                    val yes=selected==d
                    val has=list.any{it.day==m.atDay(d).toString()}
                    Box(Modifier.weight(1f).clip(round).background(if(yes)green else gray).clickable{selected=if(yes)0 else d}.padding(vertical=9.dp),contentAlignment=Alignment.Center){
                        T(d.toString(),15,if(yes)black else if(has)green else Color.White)
                    }
                } else Spacer(Modifier.weight(1f))
            }}
        }
    }
    val shown=list.filter{mode=="List"||selected==0||it.day==m.atDay(selected).toString()}
    T("Total  "+money(shown.sumOf{it.delta}),17)
    Transactions(shown,money,edit)
}
@Composable fun Stats(m:YearMonth,all:List<Entry>,money:(Long)->String){
    val rows=all.month(m)
    val inc=rows.total("Income")
    val out=rows.total("Expense")
    val prev=all.month(m.minusMonths(1)).total("Expense")
    Hero{
        T("Net savings",18,black)
        T(money(inc-out),27,black)
        if(inc>0)T(String.format(Locale.US,"%.1f%% of income",100.0*(inc-out)/inc),16,black)
    }
    T("Monthly expenses · "+money(out),18)
    rows.filter{it.kind=="Expense"}.groupBy{it.category}.mapValues{it.value.sumOf{r->r.cents}}.toList().sortedByDescending{it.second}.forEach{(cat,v)->
        T(cat+"   "+money(v),16)
        LinearProgressIndicator(progress={v.toFloat()/out},modifier=Modifier.fillMaxWidth().height(9.dp),color=tint(cat))
    }
    T("Previous month · "+money(prev),16)
    if(prev>0)T(String.format(Locale.US,"%+.1f%% spending",100.0*(out-prev)/prev),16,if(out>prev)red else green)
    T("Monthly report")
    listOf("Opening balance" to (all.balance(m.minusMonths(1))+rows.total("Opening")),"Income" to inc,"Expenses" to out,"Loan cash flow" to rows.filter{it.category=="Loan"}.sumOf{it.delta},"Closing balance" to all.balance(m)).forEach{(s,v)->T(s+"   "+money(v),16)}
}
