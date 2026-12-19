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

@Composable fun Editor(old:Entry?,all:List<Entry>,parent:String,setup:Boolean,save:(Entry)->Unit,delete:(Entry)->Unit){
    val loan=all.find{it.id==(old?.parent?:parent)}
    val start=setup||old?.kind=="Opening"
    val payments=all.filter{it.parent==old?.id}
    var kind by rememberSaveable{mutableStateOf(old?.kind?:when{
        start->"Opening"
        loan!=null->if(loan.kind=="Lent")"Received" else "Paid"
        parent=="new"->"Lent"
        else->"Expense"
    })}
    val lending=kind=="Lent"||kind=="Borrowed"
    var amount by rememberSaveable{mutableStateOf(old?.cents?.toBigDecimal()?.movePointLeft(2)?.toPlainString()?:"")}
    var title by rememberSaveable{mutableStateOf(old?.title?:loan?.title?:"")}
    var cat by rememberSaveable{mutableStateOf(old?.category?:"Groceries")}
    var day by rememberSaveable{mutableStateOf(old?.day?:LocalDate.now().toString())}
    var due by rememberSaveable{mutableStateOf(old?.due?:"")}
    var note by rememberSaveable{mutableStateOf(old?.note?:"")}
    var error by rememberSaveable{mutableStateOf("")}
    var confirm by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    Hero {
        T(when{setup->"Welcome to Buzunar";start->"Starting balance";loan!=null->"Repayment · "+loan.title;old==null->"New transaction";else->"Edit transaction"},22,black)
        T(if(start)"Enter your starting balance in RON" else kind+" · RON",15,black)
    }
    if(!start && loan==null && payments.isEmpty()){
        Choices(listOf("Expense","Income","Loan"),if(lending)"Loan" else kind){
            if(it=="Loan" && lending || it==kind) return@Choices
            kind=if(it=="Loan")"Lent" else it
            cat=if(it=="Income")"Salary" else "Groceries"
        }
        if(lending)Choices(listOf("Lent","Borrowed"),kind){kind=it}
    }
    Field("Amount in RON",amount){amount=it}
    if(!start && loan==null) Field(if(lending)"Person" else "Title (optional)",title){title=it}
    if(!start && !lending && loan==null){
        var expanded by remember{mutableStateOf(false)}
        Tile("Category",cat,"Change",cat){expanded=!expanded}
        if(expanded){
            (cats.keys.toList()+all.filter{it.kind==kind}.map{it.category}).distinct().filter{it!="Loan"}.chunked(3).forEach { group->
                Choices(group,cat){cat=it;expanded=false}
            }
            Field("Custom category",cat){cat=it}
        }
    }
    DateField("Date",day){day=it}
    if(lending)DateField("Due date",due){due=it}
    if(!start)Field("Note (optional)",note){note=it}
    if(error.isNotEmpty())T(error,15,red)
    Go(if(start)"Save balance" else "Save transaction"){
        val n=parseAmount(amount)
        error=when{
            n==null||(!start&&n==0L)->"Enter a valid amount with at most two decimals."
            day>LocalDate.now().toString()->"Choose today or an earlier date."
            lending&&title.isBlank()->"Enter a name."
            lending&&due!=""&&due<day->"Due date is before the loan."
            payments.any{it.day<day}||payments.sumOf{it.cents}>n->"Check existing repayments."
            loan!=null&&!all.validRepayment(loan,day,n,old?.id)->"Check the loan date and remaining amount."
            else->""
        }
        if(error.isEmpty()&&!busy&&n!=null){
            busy=true
            val category=when{start->"Opening";loan!=null||lending->"Loan";else->cat.trim().ifBlank{"Other"}}
            save(Entry(old?.id?:if(start)"opening" else UUID.randomUUID().toString(),day,kind,n,
                loan?.title?:title.trim().ifBlank{category},category,note,loan?.id?:"",if(lending)due else "",old?.created?:System.currentTimeMillis()))
        }
    }
    if(old!=null&&!start&&payments.isEmpty()){
        TextButton({confirm=true}){T("Delete transaction",15,red)}
        if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Delete permanently?")},
            confirmButton={TextButton({confirm=false;delete(old)}){Text("Delete")}},
            dismissButton={TextButton({confirm=false}){Text("Cancel")}})
    }
}
@Composable fun DateField(label:String,s:String,set:(String)->Unit){
    val ctx=LocalContext.current
    Tile(label,s.ifBlank{"Optional"},"Choose","Bills"){
        val d=LocalDate.parse(s.ifBlank{LocalDate.now().toString()})
        android.app.DatePickerDialog(ctx,{_,y,m,day->set(LocalDate.of(y,m+1,day).toString())},d.year,d.monthValue-1,d.dayOfMonth).show()
    }
    if(label=="Due date"&&s!="") TextButton({set("")}){Text("Clear due date")}
}
