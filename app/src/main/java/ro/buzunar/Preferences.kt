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

private val romanianLabels=mapOf(
    "Daily" to "Zilnic","Weekly" to "Săptămânal","Monthly" to "Lunar","Yearly" to "Anual",
    "Expense" to "Cheltuială", "Income" to "Venit", "Opening" to "Sold inițial",
    "Loan" to "Împrumut", "Lent" to "Am dat cu împrumut", "Borrowed" to "Am luat cu împrumut",
    "Received" to "Recuperat", "Paid" to "Restituit", "Other" to "Altele",
    "Groceries" to "Cumpărături", "Fuel" to "Combustibil", "Dining" to "Restaurant",
    "Bills" to "Facturi", "Health" to "Sănătate", "Salary" to "Salariu",
    "Home" to "Acasă", "History" to "Istoric", "Stats" to "Statistici", "Settings" to "Setări",
    "List" to "Listă", "Calendar" to "Calendar", "RON" to "lei"
)
data class Display(val ro:Boolean,val rate:String) {
    val locale=if(ro) Locale.forLanguageTag("ro-RO") else Locale.US
    val unit=if(rate.isEmpty())"RON" else "EUR"
    operator fun invoke(en:String,romanian:String)=if(ro)romanian else en
    fun label(key:String)=if(ro) (romanianLabels[key]?:key) else key
    fun amount(cents:Long):String{
        val value=if(rate.isEmpty())cents else euro(cents,rate)
        return String.format(locale,"%,.2f",value.toBigDecimal().movePointLeft(2))+" "+label(unit)
    }
    fun date(iso:String)=LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("d MMM yyyy",locale))
}
val LocalDisplay=staticCompositionLocalOf { Display(false,"") }
fun validRate(s:String)=s.matches(Regex("[0-9]{1,3}([.][0-9]{1,6})?")) && s.toDouble()>=0.1
fun toLei(amount:Long,rate:String):Long?=if(rate.isBlank())amount else runCatching{
    amount.toBigDecimal().multiply(rate.toBigDecimal()).setScale(0,java.math.RoundingMode.HALF_UP).longValueExact()
}.getOrNull()?.takeIf{it<=999999999999L}

@Composable fun Preferences(initial:Display,first:Boolean,save:(Display)->Unit){
    var ro by rememberSaveable(initial.ro){mutableStateOf(initial.ro)}
    var eur by rememberSaveable(initial.unit){mutableStateOf(initial.unit=="EUR")}
    var fx by rememberSaveable(initial.rate){mutableStateOf(initial.rate)}
    val rate=fx.trim().replace(',','.')
    val tr=Display(ro,if(eur && validRate(rate))rate else "")
    if(first)Hero{
        T(tr("Welcome to Buzunar","Bine ai venit în Buzunar"),25,black)
        T(tr("You can change these later in Settings.","Poți schimba oricând aceste opțiuni în Setări."),15,black)
    }
    T(tr("Language","Limbă"),16)
    Choices(listOf("Română","English"),if(ro)"Română" else "English"){ro=it=="Română"}
    T(tr("Currency","Monedă"),16)
    Choices(listOf("RON","EUR"),if(eur)"EUR" else "RON"){eur=it=="EUR"}
    if(eur){
        OutlinedTextField(fx,{fx=it},Modifier.fillMaxWidth(),singleLine=true,shape=round,
            label={Text(tr("1 EUR in RON · manual rate","1 EUR în lei · curs manual"))},
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal))
        Text(tr("Enter new amounts in EUR. The ledger and Dot keep RON. Changing the rate updates all displayed equivalents.",
            "Introduci sumele în EUR. Registrul și Dot păstrează lei. Cursul schimbă echivalentul afișat pentru tot istoricul."),color=Color.LightGray)
    }
    val valid=!eur||validRate(rate)
    if(valid)T(tr("Preview","Exemplu")+" · "+tr.amount(10000),16,green)
    if(first || ro!=initial.ro || eur!=(initial.unit=="EUR") || (eur&&rate!=initial.rate)){
        Button({save(tr)},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=valid,shape=round){
            Text(if(first)tr("Continue","Continuă") else tr("Apply changes","Aplică modificările"))
        }
    }
}
