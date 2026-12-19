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

@Composable fun Editor(old:Entry?,all:List<Entry>,parent:String,setup:Boolean,favorites:List<Favorite>,save:(Entry,Boolean)->Unit,delete:(Entry)->Unit){
    val tr=LocalDisplay.current
    val focus=remember{FocusRequester()}
    val focusManager=LocalFocusManager.current
    val loan=all.find{it.id==(old?.parent?:parent)}
    val start=setup||old?.kind=="Opening"
    val payments=remember(old,all){if(old==null)emptyList() else all.filter{it.parent==old.id}}
    var kind by rememberSaveable{mutableStateOf(old?.kind?:when{
        start->"Opening"
        loan!=null->if(loan.kind=="Lent")"Received" else "Paid"
        parent=="new"->"Lent"
        else->"Expense"
    })}
    var star by rememberSaveable{mutableStateOf(old?.favorite()?.let{it in favorites}==true)}
    val lending=kind=="Lent"||kind=="Borrowed"
    var useEur by rememberSaveable{mutableStateOf(old==null && tr.rate.isNotEmpty())}
    var details by rememberSaveable{mutableStateOf(old!=null)}
    val last=all.firstOrNull{it.kind=="Expense"}?.category?:"Groceries"
    var amount by rememberSaveable{mutableStateOf(old?.cents?.toBigDecimal()?.movePointLeft(2)?.toPlainString()?:"")}
    var title by rememberSaveable{mutableStateOf(old?.title?:loan?.title?:"")}
    var cat by rememberSaveable{mutableStateOf(old?.category?:last)}
    var day by rememberSaveable{mutableStateOf(old?.day?:LocalDate.now().toString())}
    var due by rememberSaveable{mutableStateOf(old?.due?:"")}
    var note by rememberSaveable{mutableStateOf(old?.note?:"")}
    var error by rememberSaveable{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    val unit=if(useEur)"EUR" else "RON"
    val n=parseAmount(amount)?.let{toLei(it,if(useEur)tr.rate else "")}
    val submit:()->Unit={
        error=when{
            n==null||(!start&&n==0L)->tr("Check the amount (max. two decimals).","Verifică suma (maximum două zecimale).")
            day>LocalDate.now().toString()->tr("Choose today or earlier.","Alege azi sau o dată anterioară.")
            lending&&title.isBlank()->tr("Enter a name.","Introdu un nume.")
            lending&&due!=""&&due<day->tr("Due date precedes loan.","Scadența este înaintea împrumutului.")
            payments.any{it.day<day}||payments.sumOf{it.cents}>n->tr("Check repayments.","Verifică rambursările.")
            loan!=null&&!all.validRepayment(loan,day,n,old?.id)->tr("Check loan date and remaining amount.","Verifică data și suma rămasă.")
            else->""
        }
        if(error.isEmpty()&&!busy&&n!=null){
            busy=true
            focusManager.clearFocus()
            val category=when{start->"Opening";loan!=null||lending->"Loan";else->cat.trim().ifBlank{"Other"}}
            save(Entry(old?.id?:if(start)"opening" else UUID.randomUUID().toString(),day,kind,n,
                loan?.title?:title.trim().ifBlank{category},category,note,loan?.id?:"",if(lending)due else "",old?.created?:System.currentTimeMillis()),star)
        }
    }
    Column(Modifier.fillMaxSize()){
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            if(!start && loan==null && payments.isEmpty()){
                Choices(listOf("Expense","Income","Loan"),if(lending)"Loan" else kind){
                    if(it=="Loan" && lending || it==kind) return@Choices
                    kind=if(it=="Loan")"Lent" else it
                    cat=if(it=="Income")"Salary" else last
                    error=""
                }
                if(lending){
                    Choices(listOf("Lent","Borrowed"),kind){kind=it}
                }
            }else T(when{
                start->tr("Starting balance","Sold inițial")
                loan!=null->if(loan.kind=="Lent")tr("Money back from ","Bani recuperați de la ")+loan.title else tr("Paid back to ","Bani returnați către ")+loan.title
                else->tr.label(kind)
            })
            OutlinedTextField(amount,{amount=it;error=""},Modifier.fillMaxWidth().focusRequester(focus),
                singleLine=true,shape=round,textStyle=LocalTextStyle.current.copy(fontWeight=FontWeight.Bold,fontSize=28.sp),
                label={Text(tr("Amount in ","Sumă în ")+tr.label(unit))},
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal,imeAction=ImeAction.Done),
                keyboardActions=KeyboardActions(onDone={submit()}))
            if(old==null) LaunchedEffect(Unit){focus.requestFocus()}
            if(tr.rate.isNotEmpty()){
                if(old==null)Choices(listOf("RON","EUR"),unit){useEur=it=="EUR"}
                if(n!=null)Text(if(useEur)Display(tr.ro,"").amount(n) else tr.amount(n),color=green)
            }
            if(lending)Field(tr("Person","Persoană"),title){title=it}
            if(!start && !lending && loan==null){
                val custom=LocalCategories.current.values.filter{it.kind==kind}.map{it.name}
                val options=remember(all,kind,custom){
                    (custom+all.filter{it.kind==kind}.map{it.category}+if(kind=="Income")listOf("Salary","Other") else cats.keys.filter{it!="Salary"&&it!="Loan"}).distinct()
                }
                var more by rememberSaveable(kind){mutableStateOf(false)}
                val optionsShown=remember(options){(listOf(cat)+options).distinct()}
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                    optionsShown.take(6).forEach { name->
                        val selected=cat==name
                        Row(Modifier.clip(round).background(if(selected)tint(name) else gray).clickable{cat=name}.heightIn(min=48.dp).padding(horizontal=12.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                            Icon(iconFor(name),null,tint=if(selected)black else tint(name))
                            T(tr.label(name),15,if(selected)black else Color.White)
                        }
                    }
                }
                TextButton({more=!more}){Text(if(more)tr("Close categories","Închide categoriile") else tr("All categories","Toate categoriile"))}
                if(more){
                    options.chunked(2).forEach{group->Choices(group,cat){cat=it;more=false}}
                    Field(tr("Custom category","Categorie nouă"),cat){cat=it}
                }
            }
            if(!start && loan==null && !lending){
                Row(Modifier.fillMaxWidth().clip(round).clickable{star=!star}.padding(vertical=10.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    Icon(if(star)Icons.Default.Star else Icons.Default.StarBorder,null,tint=if(star)green else Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(if(star)tr("Favorite · one tap on Home","Favorită · o apăsare pe Acasă") else tr("Save as favorite","Salvează la favorite"))
                }
            }
            if(!start)TextButton({details=!details}){
                Text(if(details)tr("Less","Mai puțin") else tr("Details · date, note","Detalii · dată, notiță"))
            }
            if(details||start){
                if(!start&&!lending&&loan==null)Field(tr("Title (optional)","Titlu (opțional)"),title){title=it}
                DateField(false,day){day=it}
                if(lending)DateField(true,due){due=it}
                if(!start)Field(tr("Note (optional)","Notiță (opțional)"),note){note=it}
            }
            if(old!=null&&!start&&payments.isEmpty()){
                TextButton({confirm=true}){T(tr("Delete transaction","Șterge tranzacția"),15,red)}
                if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text(tr("Delete transaction?","Ștergi tranzacția?"))},
                    confirmButton={TextButton({confirm=false;delete(old)}){Text(tr("Delete","Șterge"))}},
                    dismissButton={TextButton({confirm=false}){Text(tr("Cancel","Anulează"))}})
            }
        }
        if(error.isNotEmpty())T(error,15,red)
        Go(if(start)tr("Save balance","Salvează soldul") else tr("Save transaction","Salvează tranzacția"),submit)
        Spacer(Modifier.height(6.dp))
    }
}
@Composable fun DateField(due:Boolean,s:String,set:(String)->Unit){
    val ctx=LocalContext.current
    val tr=LocalDisplay.current
    Tile(if(due)tr("Due date","Scadență") else tr("Date","Dată"),if(s.isEmpty())tr("Optional","Opțional") else tr.date(s),tr("Choose","Alege"),"Bills"){
        val d=LocalDate.parse(s.ifBlank{LocalDate.now().toString()})
        val config=android.content.res.Configuration(ctx.resources.configuration).apply{setLocale(tr.locale)}
        val themed=android.view.ContextThemeWrapper(ctx,android.R.style.Theme_Material_Dialog_Alert)
        themed.applyOverrideConfiguration(config)
        android.app.DatePickerDialog(themed,{_,y,m,day->set(LocalDate.of(y,m+1,day).toString())},d.year,d.monthValue-1,d.dayOfMonth).show()
    }
    if(due&&s!="") TextButton({set("")}){Text(tr("Clear due date","Elimină scadența"))}
}
