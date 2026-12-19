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
    val index=remember(rows,tr){rows.map{
        (it.title+" "+it.category+" "+it.note+" "+tr.label(it.kind)+" "+tr.label(it.category)).searchKey()
    }}
    val list=remember(rows,index,query){
        val term=query.searchKey()
        rows.filterIndexed{i,_->index[i].contains(term)}
    }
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
    val days=shown.groupBy{it.day}
    if(days.isEmpty())Text(tr("No matching transactions.","Nicio tranzacție găsită."))
    days.entries.forEachIndexed { index,(day,entries)->
        key(day){
            var open by rememberSaveable(mode,selected,query){
                mutableStateOf(index==0 || query.isNotBlank())
            }
            val date=LocalDate.parse(day)
            val label=date.format(DateTimeFormatter.ofPattern(if(tr.ro)"EEEE, d MMM" else "EEE, MMM d",tr.locale))
                .replaceFirstChar{it.titlecase(tr.locale)}
            HorizontalDivider(color=Color(0xFF383D43))
            Row(Modifier.fillMaxWidth().clip(round).clickable{open=!open}.padding(horizontal=8.dp,vertical=10.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Column(Modifier.weight(1f)){
                    T(label,16,green)
                    Text(if(entries.size==1)tr("1 transaction","1 tranzacție")
                        else entries.size.toString()+tr(" transactions"," tranzacții"),fontSize=13.sp,color=Color.LightGray)
                }
                Box(Modifier.widthIn(max=140.dp)){T(money(entries.sumOf{it.delta}),15)}
                Icon(if(open)Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    if(open)tr("Collapse day","Restrânge ziua") else tr("Expand day","Extinde ziua"),tint=green)
            }
            if(open)Transactions(entries,money,edit)
        }
    }
}

@Composable fun Stats(m:YearMonth,all:List<Entry>,money:(Long)->String){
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
    MetricCards(
        Metric(tr("Income","Venituri"),money(inc),green),
        Metric(if(!visible)tr("Net savings","Economii nete") else if(inc>=out)tr("Net savings","Economii") else tr("Deficit","Deficit"),money(inc-out),if(!visible)Color.White else if(inc>=out)green else red)
    )
    var compare by rememberSaveable{mutableStateOf(false)}
    OutlinedButton({compare=!compare},Modifier.fillMaxWidth(),shape=round){
        Text(if(compare)tr("Close comparison","Închide comparația") else tr("Compare months","Compară lunile"))
    }
    if(compare)CompareMonths(m,all,money)
    if(groups.isNotEmpty()){
        T(tr("Where your money went","Pe ce ai cheltuit"),19)
        groups.take(if(expanded)groups.size else 3).forEach{(cat,v)->
            Column(Modifier.fillMaxWidth().clip(round).background(gray).padding(14.dp),
                verticalArrangement=Arrangement.spacedBy(9.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Icon(iconFor(cat),null,tint=tint(cat))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)){T(tr.label(cat),16)}
                    T(String.format(tr.locale,"%.0f%%",100.0*v/out),14,tint(cat))
                }
                Money(tr.amount(v),20,Color.White)
                LinearProgressIndicator(progress={v.toFloat()/out},modifier=Modifier.fillMaxWidth().height(6.dp).clip(round),color=tint(cat))
            }
        }
    }else Text(tr("No spending recorded this month.","Nicio cheltuială înregistrată luna aceasta."))
    Go(if(expanded)tr("Show less","Restrânge") else tr("Full breakdown","Vezi toate detaliile")){
        expanded=!expanded
    }
    if(expanded){
        val avg=out.toBigDecimal().divide(days.toBigDecimal(),0,java.math.RoundingMode.HALF_UP).longValueExact()
        Column(Modifier.fillMaxWidth().background(gray,round).padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            T(tr("Monthly report","Raport lunar"),20)
            ReportLine(if(rows.any{it.kind=="Opening"})tr("Starting balance","Sold la începerea evidenței") else tr("Opening balance","Sold la începutul lunii"),tr.amount(all.balance(previous)+rows.total("Opening")))
            ReportLine(tr("Income","Venituri"),money(inc),green)
            ReportLine(tr("Expenses","Cheltuieli"),money(out),red)
            ReportLine(tr("Net loan flow","Flux net din împrumuturi"),tr.amount(rows.loanFlow()))
            HorizontalDivider(color=Color(0xFF50535C))
            ReportLine(tr("Closing balance","Sold final"),tr.amount(all.balance(m)),green,true)
        }
        Column(Modifier.fillMaxWidth().background(gray,round).padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)){
            T(tr("Spending insights","Indicatori lunari"),18)
            ReportLine(tr("Daily average","Media zilnică"),tr.amount(avg))
            ReportLine(tr("Largest expense","Cheltuiala maximă"),tr.amount(rows.filter{it.kind=="Expense"}.maxOfOrNull{it.cents}?:0L))
            if(inc>0)ReportLine(tr("Savings rate","Rata de economisire"),
                String.format(tr.locale,"%.1f%%",100.0*(inc-out)/inc),if(inc>=out)green else red)
        }
    }
}

@Composable private fun ReportLine(label:String,value:String,tone:Color=Color.White,highlight:Boolean=false){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val size=if(highlight)19 else 16
        val available=maxWidth.value/LocalDensity.current.fontScale
        if(available<280 || value.length*size*.61f>available*.54f){
            Column(verticalArrangement=Arrangement.spacedBy(4.dp)){
                Text(label,color=Color(0xFFE1E5EB),fontSize=15.sp)
                T(value,size,tone)
            }
        }else{
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text(label,Modifier.weight(1f).padding(end=10.dp),fontSize=15.sp,lineHeight=20.sp,color=Color(0xFFE1E5EB))
                T(value,size,tone)
            }
        }
    }
}
