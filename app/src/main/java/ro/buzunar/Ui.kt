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

val green=Color(0xFF91FBB5)
val red=Color(0xFFFF978A)
val black=Color(0xFF120F13)
val gray=Color(0xFF282429)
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
            },listOf(Color(0xFF19CA89),Color(0xFF008859),Color(0xFF00583C))[i])
        }
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=body)
    }
}
@Composable fun Tile(s:String,sub:String,value:String,cat:String,f:()->Unit){
    BoxWithConstraints(Modifier.fillMaxWidth().clip(round).background(gray).clickable(onClick=f).padding(12.dp)){
        val vertical=maxWidth.value/LocalDensity.current.fontScale<330 || value.length>16
        val tone=if(value.startsWith("-"))red else if(value.startsWith("+"))green else Color.White
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
            Icon(iconFor(cat),null,Modifier.size(42.dp).background(tint(cat),RoundedCornerShape(13.dp)).padding(9.dp),tint=black)
            Column(Modifier.weight(1f)){
                Text(s,fontWeight=FontWeight.Bold,fontSize=17.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(sub.isNotBlank()) Text(sub,color=Color.LightGray,fontSize=13.sp)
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
@Composable fun MetricPair(content:@Composable (Int)->Unit){
    BoxWithConstraints(Modifier.fillMaxWidth()){
        if(maxWidth.value/LocalDensity.current.fontScale<278){
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)){content(0);content(1)}
        }else Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            repeat(2){i->Column(Modifier.weight(1f)){content(i)}}
        }
    }
}
@Composable fun Choices(items:List<String>,sel:String,f:(String)->Unit){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(5.dp)){
        items.forEach { s ->
            Box(Modifier.weight(1f).clip(round).background(if(s==sel)green else gray).clickable{f(s)}.heightIn(min=48.dp).padding(horizontal=3.dp,vertical=8.dp),contentAlignment=Alignment.Center){
                T(LocalDisplay.current.label(s),14,if(s==sel)black else Color.White)
            }
        }
    }
}
@Composable fun Field(s:String,v:String,f:(String)->Unit){
    OutlinedTextField(v,f,Modifier.fillMaxWidth(),label={Text(s)},singleLine=true,shape=round)
}
@Composable fun Nav(page:String,go:(String)->Unit){
    val tr=LocalDisplay.current
    BoxWithConstraints(Modifier.fillMaxWidth()){
    val compact=maxWidth.value/LocalDensity.current.fontScale<365
    Row(Modifier.fillMaxWidth().padding(bottom=6.dp).background(Color(0xFF1E2220),RoundedCornerShape(32.dp)).padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
        listOf("Home","History","+","Stats","Settings").forEachIndexed{i,s->
            val c=if(page==s)green else Color.White
            Column(Modifier.weight(1f).clip(round).background(c.copy(alpha=if(page==s).14f else 0f)).clickable{go(s)}.padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally){
                if(i==2)Icon(Icons.Default.Add,tr("Add","Adaugă"),Modifier.size(44.dp).background(green,round).padding(7.dp),tint=black)
                else {
                    Icon(listOf(Icons.Default.Home,Icons.Default.Receipt,Icons.Default.Add,Icons.Default.BarChart,Icons.Default.Settings)[i],tr.label(s),tint=c)
                    if(!compact)Text(tr.label(s),fontSize=12.sp,color=c,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}
}
