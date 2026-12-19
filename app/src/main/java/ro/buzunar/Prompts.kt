package ro.buzunar

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class Attempt(val row:Entry,val old:Entry?,val star:Boolean,val quick:Boolean)

@Composable fun DuplicatePrompt(row:Entry,match:Entry?,queued:Boolean,busy:Boolean,
    accept:()->Unit,reject:()->Unit,later:()->Unit){
    val tr=LocalDisplay.current
    fun label(e:Entry)=if(e.title==e.category)tr.label(e.category) else e.title
    val source=when {
        !queued->tr("New entry","Înregistrare nouă")
        row.id.startsWith("dot-")->"Dot"
        else->tr("Recurring payment","Recurentă")
    }
    AlertDialog(onDismissRequest={if(!busy)later()},
        title={Text(tr("Possible duplicate","Posibilă dublură"))},
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                T(tr.date(row.day)+" · "+tr.amount(row.delta),18)
                Text(tr.label(row.kind)+" · "+tr.label(row.category))
                Text(source+" · "+label(row))
                if(match!=null)Text(tr("Already saved · ","Deja salvată · ")+label(match)+" · "+tr.label(match.category))
                else Text(tr("The original entry changed.","Înregistrarea inițială s-a modificat."))
                Text(tr("Save this entry as well?","Adaugi și această tranzacție?"))
                if(queued)TextButton(onClick=later,enabled=!busy){Text(tr("Review later","Verific mai târziu"))}
            }
        },
        confirmButton={TextButton(onClick=accept,enabled=!busy){Text(tr("Yes, save","Da, adaugă"))}},
        dismissButton={TextButton(onClick=reject,enabled=!busy){
            Text(if(queued)tr("Skip entry","Ignoră tranzacția") else tr("Cancel","Anulează"))
        }})
}
