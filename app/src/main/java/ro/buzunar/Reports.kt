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

@Composable fun Transactions(rows:List<Entry>,money:(Long)->String,edit:(Entry)->Unit){
    val tr=LocalDisplay.current
    var limit by rememberSaveable{mutableStateOf(30)}
    if(rows.isEmpty())Text(tr("No transactions here yet.","Nicio tranzacție aici."))
    rows.take(limit).forEach { r->
        val title=if(r.title==r.category)tr.label(r.category) else r.title
        val subtitle=listOfNotNull(if(r.title!=r.category && r.category!="Loan")tr.label(r.category) else null,
            tr.label(r.kind),tr.date(r.day)).joinToString(" · ")
        val value=money(r.delta)
        Tile(title,subtitle,if(r.delta>0 && !value.startsWith("•"))"+"+value else value,r.category){edit(r)}
    }
    if(rows.size>limit)TextButton({limit+=30}){Text(tr("Show more","Arată mai multe"))}
}
@Composable fun History(m:YearMonth,rows:List<Entry>,money:(Long)->String,edit:(Entry)->Unit){
    val tr=LocalDisplay.current
    var query by rememberSaveable{mutableStateOf("")}
    var mode by rememberSaveable{mutableStateOf("List")}
    var selected by rememberSaveable(m.toString()){mutableStateOf(0)}
    Field(tr("Search transactions","Caută tranzacții"),query){query=it}
    Choices(listOf("List","Calendar"),mode){mode=it}
    val list=rows.filter{(it.title+" "+it.category+" "+it.note+" "+tr.label(it.kind)+" "+tr.label(it.category)).contains(query,true)}
    if(mode=="Calendar"){
        Row{(if(tr.ro)listOf("Lu","Ma","Mi","Jo","Vi","Sâ","Du") else listOf("Mo","Tu","We","Th","Fr","Sa","Su")).forEach{Box(Modifier.weight(1f),contentAlignment=Alignment.Center){T(it,14)}}}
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
    val shown=list.filter{mode=="List"||selected !in 1..m.lengthOfMonth()||it.day==m.atDay(selected).toString()}
    T("Total  "+money(shown.sumOf{it.delta}),17)
    Transactions(shown,money,edit)
}

@Composable fun Stats(m:YearMonth,all:List<Entry>,money:(Long)->String,edit:(Entry)->Unit){
    val tr=LocalDisplay.current
    val rows=remember(m,all){all.month(m)}
    val inc=rows.total("Income")
    val out=rows.total("Expense")
    val today=LocalDate.now()
    val days=if(m==YearMonth.from(today))today.dayOfMonth else m.lengthOfMonth()
    val previous=m.minusMonths(1)
    val prev=all.month(previous).filter{m!=YearMonth.from(today)||it.day.takeLast(2).toInt()<=days}.total("Expense")
    val groups=remember(rows){rows.filter{it.kind=="Expense"}.groupBy{it.category}
        .mapValues{it.value.sumOf{row->row.cents}}.toList().sortedByDescending{it.second}}
    var expanded by rememberSaveable(m.toString()){mutableStateOf(false)}
    var selected by rememberSaveable(m.toString()){mutableStateOf("")}
    val visible=!money(0L).startsWith("•")
    Hero{
        T(tr("Monthly expenses","Cheltuieli lunare"),17,black)
        Money(money(out),34)
        if(visible && prev>0){
            val change=String.format(tr.locale,"%+.1f%%",100.0*(out-prev)/prev)
            val label=if(m==YearMonth.from(today))tr("vs. last month to date","față de luna trecută până azi")
                else tr("vs. previous month","față de luna anterioară")
            T(change+" "+label,14,black)
        }
    }
    MetricPair { i->
        Column(Modifier.fillMaxWidth().background(gray,round).padding(14.dp)){
            T(if(i==0)tr("Income","Venituri") else tr("Net savings","Venituri − cheltuieli"),14)
            Money(money(if(i==0)inc else inc-out),21,if(i==1&&inc<out)red else green)
        }
    }
    if(groups.isNotEmpty()){
        T(tr("Where your money went","Pe ce ai cheltuit"),19)
        groups.take(if(expanded)groups.size else 3).forEach{(cat,v)->
            Column(Modifier.fillMaxWidth().clip(round).background(gray).clickable{selected=if(selected==cat)"" else cat}.padding(14.dp),
                verticalArrangement=Arrangement.spacedBy(9.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Icon(cats[cat]?:Icons.Default.Label,null,tint=tint(cat))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)){T(tr.label(cat),16)}
                    if(visible)T(String.format(tr.locale,"%.0f%%",100.0*v/out),14,tint(cat))
                    Icon(if(selected==cat) Icons.Default.ExpandLess else Icons.Default.ExpandMore,tr("Transactions","Tranzacții"))
                }
                Money(money(v),20,Color.White)
                if(visible)LinearProgressIndicator(progress={v.toFloat()/out},modifier=Modifier.fillMaxWidth().height(6.dp).clip(round),color=tint(cat))
            }
            if(selected==cat)key(cat){Transactions(rows.filter{it.kind=="Expense" && it.category==cat},money,edit)}
        }
    }else Text(tr("No spending recorded this month.","Nicio cheltuială înregistrată luna aceasta."))
    Go(if(expanded)tr("Show less","Restrânge") else tr("Full breakdown","Vezi toate detaliile")){
        expanded=!expanded
        selected=""
    }
    if(expanded){
        T(tr("Monthly report","Raport lunar"))
        val avg=out.toBigDecimal().divide(days.toBigDecimal(),0,java.math.RoundingMode.HALF_UP).longValueExact()
        listOf(tr("Daily spending","Media zilnică") to avg,
            tr("Largest expense","Cea mai mare cheltuială") to (rows.filter{it.kind=="Expense"}.maxOfOrNull{it.cents}?:0L),
            tr("Opening balance","Sold inițial") to (all.balance(previous)+rows.total("Opening")),
            tr("Loan cash flow","Efectul împrumuturilor") to rows.loanFlow(),
            tr("Closing balance","Sold final") to all.balance(m)).forEach{(s,v)->
            T(s+"   "+money(v),16)
        }
        if(visible&&inc>0)T(tr("Savings rate","Rata de economisire")+" · "+String.format(tr.locale,"%.1f%%",100.0*(inc-out)/inc),16)
        T(tr("Transactions","Tranzacții"))
        Transactions(rows.filter{it.kind!="Opening"},money,edit)
    }
}
