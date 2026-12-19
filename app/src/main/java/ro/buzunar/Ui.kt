package ro.buzunar

import android.os.Bundle
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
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

val green=Color(0xFF91FBB5)
val red=Color(0xFFFF978A)
val black=Color(0xFF120F13)
val gray=Color(0xFF25272B)
val round=RoundedCornerShape(19.dp)
val cats=mapOf("Groceries" to Icons.Default.ShoppingCart,"Fuel" to Icons.Default.LocalGasStation,"Transport" to Icons.Default.DirectionsBus,"Dining" to Icons.Default.Restaurant,"Bills" to Icons.Default.Receipt,"Health" to Icons.Default.Favorite,"Salary" to Icons.Default.Wallet,"Loan" to Icons.Default.Handshake,"Other" to Icons.Default.Label)
@Composable fun tint(s:String)=LocalCategories.current[s]?.let{palette[it.color]}?:listOf(Color(0xFFFFD873),red,Color(0xFF89CCFF),Color(0xFFDCACFF),green,red,green,green,green)[cats.keys.indexOf(s).coerceAtLeast(0)]
@Composable fun T(s:String,n:Int=20,c:Color=Color.White){
    Text(s,color=c,fontSize=n.sp,lineHeight=(n+4).sp,fontWeight=FontWeight.Bold)
}
@Composable fun Go(s:String,f:()->Unit){
    Button(f,Modifier.fillMaxWidth().heightIn(min=52.dp),shape=round){T(s,17,black)}
}
@Composable fun Hero(body:@Composable ColumnScope.()->Unit){
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFFB4FFBE),green,Color(0xFF49DEAA))))){
        Canvas(Modifier.matchParentSize()){
            val w=size.width
            val h=size.height
            for(i in 0..2) drawPath(Path().apply{
                moveTo(w*(.72f+i*.10f),0f)
                cubicTo(w*.68f,h*.38f,w*(1.12f+i*.04f),h*.16f,w*(.93f+i*.03f),h)
                lineTo(w,h);lineTo(w,0f);close()
            },listOf(Color(0xFF19CA89),Color(0xFF40DA92),Color(0xFF22C988))[i])
        }
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=body)
    }
}
@Composable fun Tile(s:String,sub:String,value:String,cat:String,f:()->Unit){
    BoxWithConstraints(Modifier.fillMaxWidth().clip(round).background(gray).clickable(onClick=f).padding(12.dp)){
        val vertical=maxWidth.value/LocalDensity.current.fontScale<292 || value.length>16
        val tone=if(value.startsWith("-"))red else if(value.startsWith("+"))green else Color.White
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Icon(iconFor(cat),null,Modifier.size(42.dp).background(tint(cat),RoundedCornerShape(13.dp)).padding(9.dp),tint=black)
            Column(Modifier.weight(1f)){
                Text(s,fontWeight=FontWeight.Bold,fontSize=17.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(sub.isNotBlank()) Text(sub,color=Color(0xFFD8DDE1),fontSize=14.sp,lineHeight=19.sp)
                if(vertical&&value.isNotEmpty())T(value,17,tone)
            }
            if(!vertical&&value.isNotEmpty())T(value,16,tone)
        }
    }
}
@Composable fun Money(s:String,size:Int=30,color:Color=black){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val fit=maxWidth.value/(LocalDensity.current.fontScale*s.length.coerceAtLeast(1)*.63f)
        T(s,fit.toInt().coerceIn(minOf(16,size),size),color)
    }
}
data class Metric(val label:String,val value:String,val accent:Color)
@Composable fun MetricCards(a:Metric,b:Metric,action:(()->Unit)?=null){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val available=maxWidth.value/LocalDensity.current.fontScale
        val length=maxOf(a.value.length,b.value.length)
        val stack=available<300 || length*10f>(available-10)/2-24
        val size=if(stack)22 else if(length>11)18 else 21
        val card:@Composable (Metric,Modifier)->Unit={metric,mod->
            Column(mod.clip(round).background(gray)
                .then(if(action!=null)Modifier.clickable(onClick=action) else Modifier)
                .padding(horizontal=13.dp,vertical=14.dp),verticalArrangement=Arrangement.SpaceBetween){
                Text(metric.label,fontSize=15.sp,lineHeight=20.sp,fontWeight=FontWeight.Medium,color=Color(0xFFE7EBEF))
                Spacer(Modifier.height(7.dp))
                T(metric.value,size,metric.accent)
            }
        }
        if(stack)Column(verticalArrangement=Arrangement.spacedBy(9.dp)){
            card(a,Modifier.fillMaxWidth());card(b,Modifier.fillMaxWidth())
        }else Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            card(a,Modifier.weight(1f).fillMaxHeight());card(b,Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable fun Choices(items:List<String>,sel:String,f:(String)->Unit){
    Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Max),
        horizontalArrangement=Arrangement.spacedBy(6.dp)){
        items.forEach { s ->
            val selected=s==sel
            val bg by animateColorAsState(if(selected)green else gray,label="choice")
            Box(Modifier.weight(1f).fillMaxHeight().clip(round).background(bg)
                .selectable(selected,role=Role.RadioButton,onClick={f(s)})
                .heightIn(min=48.dp).padding(horizontal=4.dp,vertical=9.dp),contentAlignment=Alignment.Center){
                Text(LocalDisplay.current.label(s),fontSize=14.sp,lineHeight=18.sp,textAlign=TextAlign.Center,
                    color=if(selected)black else Color.White,fontWeight=FontWeight.Bold)
            }
        }
    }
}
@Composable fun Field(s:String,v:String,f:(String)->Unit){
    OutlinedTextField(v,f,Modifier.fillMaxWidth(),label={Text(s)},singleLine=true,shape=round)
}
@Composable fun Nav(page:String,go:(String)->Unit){
    val tr=LocalDisplay.current
    val current=when(page){
        "Backup","Categories","Plans","Alerts","Loans"->"Settings"
        else->page
    }
    val icons=listOf(Icons.Default.Home,Icons.Default.ReceiptLong,Icons.Default.Add,Icons.Default.BarChart,Icons.Default.Settings)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal=3.dp,vertical=6.dp)){
        val available=maxWidth.value/LocalDensity.current.fontScale
        val compact=available<292
        val font=if(available<345)11 else 12
        val shape=RoundedCornerShape(26.dp)
        Row(Modifier.fillMaxWidth().clip(shape).background(Brush.verticalGradient(listOf(Color(0x20FFFFFF),Color(0x0CFFFFFF))))
            .border(1.dp,Color(0x33FFFFFF),shape).selectableGroup().padding(horizontal=4.dp,vertical=7.dp),
            verticalAlignment=Alignment.CenterVertically){
            listOf("Home","History","+","Stats","Settings").forEachIndexed{i,dest->
                if(dest=="+"){
                    Box(Modifier.size(50.dp).clip(RoundedCornerShape(25.dp)).background(Brush.linearGradient(listOf(Color(0xFFBCFFD4),green,Color(0xFF56DBAA))))
                        .clickable(role=Role.Button){go(dest)},contentAlignment=Alignment.Center){
                        Icon(Icons.Default.Add,tr("Add","Adaugă"),Modifier.size(31.dp),tint=black)
                    }
                }else{
                    val active=current==dest
                    val bg by animateColorAsState(if(active)green.copy(alpha=.19f) else Color.Transparent,label="active tab")
                    val fg by animateColorAsState(if(active)green else Color(0xFFD4D9DF),label="tab label")
                    Column(Modifier.weight(1f).clip(round).selectable(active,role=Role.Tab,onClick={go(dest)})
                        .heightIn(min=48.dp).padding(vertical=2.dp),horizontalAlignment=Alignment.CenterHorizontally,
                        verticalArrangement=Arrangement.Center){
                        Box(Modifier.widthIn(max=50.dp).fillMaxWidth(.90f).height(32.dp)
                            .background(bg,RoundedCornerShape(16.dp)),contentAlignment=Alignment.Center){
                            Icon(icons[i],if(compact)tr.label(dest) else null,Modifier.size(23.dp),tint=fg)
                        }
                        if(!compact)Text(tr.label(dest),fontSize=font.sp,lineHeight=16.sp,color=fg,
                            fontWeight=if(active)FontWeight.Bold else FontWeight.Medium,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
