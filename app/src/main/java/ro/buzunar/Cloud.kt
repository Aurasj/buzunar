package ro.buzunar

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.*

class Cloud {
    var uploaded by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var linked by mutableStateOf(false)
    var status by mutableStateOf("")
    var consent by mutableStateOf(false)
    var refresh:()->Unit={}
    var ask:()->Unit={}
}

@Composable fun rememberCloud(dao:Journal,ready:Boolean,showConsent:Boolean):Cloud{
    val tr=LocalDisplay.current
    val ctx=LocalContext.current as Activity
    val prefs=remember{ctx.getSharedPreferences("settings",0)}
    val scope=rememberCoroutineScope()
    val cloud=remember{Cloud().apply{
        uploaded=prefs.getString("uploadedVersion",null)
        linked=prefs.getBoolean("sync",false)
        status=prefs.getString("stamp",null)?.let{"Last sync "+it}?:""
    }}
    val auth=remember{Identity.getAuthorizationClient(ctx)}
    fun fail(e:Exception){
        cloud.busy=false
        cloud.status=when(e){
            is SyncFailure->e.explanation
            is ApiException->"Google sign-in failed ("+e.statusCode+"). Check OAuth setup."
            is java.io.IOException->"Network unavailable. Your entries stay on the phone."
            else->"Sync incomplete. Check your connection and retry."
        }
    }
    fun runSync(token:String?){
        if(token==null){fail(SyncFailure("Please authorize Google Sheets."));return}
        scope.launch{
            try{
                cloud.status=withContext(Dispatchers.IO){syncSheet(token,prefs,dao,!cloud.linked)}
                cloud.uploaded=prefs.getString("uploadedVersion",null)
                if(prefs.getInt("lastImported",0)>0)notifyPocket(ctx,"dot",tr("New Dot entries imported","Tranzacții noi importate din Dot"))
            }catch(e:Exception){fail(e)}
            finally{cloud.busy=false;cloud.linked=prefs.getBoolean("sync",false)}
        }
    }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){res->
        if(res.resultCode!=Activity.RESULT_OK)fail(SyncFailure("Google connection cancelled."))
        else try{runSync(auth.getAuthorizationResultFromIntent(res.data).accessToken)}
        catch(e:Exception){fail(e)}
    }
    fun authorize(interactive:Boolean){
        if(cloud.busy)return
        cloud.busy=true
        cloud.status="Connecting…"
        val req=AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
        auth.authorize(req).addOnSuccessListener{result->
            try{
                if(!result.hasResolution())runSync(result.accessToken)
                else if(interactive)launcher.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent)).build())
                else fail(SyncFailure("Tap Sync now in Settings to reconnect."))
            }catch(e:Exception){fail(e)}
        }.addOnFailureListener{fail(it)}
    }
    cloud.refresh={authorize(false)}
    cloud.ask={authorize(true)}
    LaunchedEffect(ready){if(ready && cloud.linked)authorize(false)}
    if(showConsent && cloud.consent)AlertDialog(
        onDismissRequest={cloud.consent=false},
        title={Text(tr("Connect Google Sheets?","Conectezi Google Sheets?"))},
        text={Text(tr("Your balance, transactions, loans, budget, payday estimates and notes will be sent to a Buzunar spreadsheet in the selected Google Drive. Apps with Drive access, including Dot, may read it. New Inbox rows are imported at launch or on refresh. Only edit Inbox in Sheets.","Soldul, tranzacțiile, împrumuturile, bugetul, estimările până la salariu și notițele vor fi salvate în fișierul Buzunar din Google Drive. Aplicațiile cu acces la Drive, inclusiv Dot, îl pot citi. La pornire sau actualizare importăm rândurile noi din Inbox. În Sheets modifică doar Inbox."))},
        confirmButton={TextButton({cloud.consent=false;authorize(true)}){Text(tr("Continue","Continuă"))}},
        dismissButton={TextButton({cloud.consent=false}){Text(tr("Cancel","Anulează"))}}
    )
    return cloud
}
@Composable fun CloudSettings(cloud:Cloud){
    val tr=LocalDisplay.current
    val ctx=LocalContext.current
    val prefs=ctx.getSharedPreferences("settings",0)
    T("Google Sheets",18)
    if(cloud.status.isNotBlank())Text(tr.syncText(cloud.status))
    if(!cloud.busy){
        if(cloud.linked){
            Go(tr("Sync now","Sincronizează acum")){cloud.ask()}
            TextButton({
                val id=prefs.getString("sheet",null)
                ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://docs.google.com/spreadsheets/d/"+id+"/edit")))
            }){Text(tr("Open spreadsheet","Deschide foaia de calcul"))}
            TextButton({
                prefs.edit().putBoolean("sync",false).apply()
                cloud.linked=false
                cloud.status="Sync paused. Your spreadsheet remains in Drive."
            }){Text(tr("Pause sync","Pune sincronizarea pe pauză"))}
        }else Go(if(prefs.contains("sheet"))tr("Resume sync","Reia sincronizarea") else tr("Connect Google Sheets","Conectează Google Sheets")){cloud.consent=true}
    }
}

fun Display.syncText(message:String):String{
    if(!ro)return message
    return when {
        message.startsWith("Synced ")->message.replaceFirst("Synced ","Sincronizat la ").replace(" imported"," importate").replace("Check Inbox rows","Verifică în Inbox rândurile")
        message.startsWith("Last sync ")->message.replaceFirst("Last sync ","Ultima sincronizare la ")
        message.startsWith("Google sign-in failed")->"Conectarea la Google a eșuat. Verifică setările OAuth."
        message.startsWith("Access denied")->"Acces refuzat. Verifică permisiunile Google."
        message.startsWith("Google quota")->"Limita Google a fost atinsă. Încearcă mai târziu."
        message.startsWith("Network unavailable")->"Nu există conexiune. Datele rămân pe telefon."
        message.startsWith("Spreadsheet unavailable")->"Fișier indisponibil. Verifică Google Drive."
        message.startsWith("Sync paused")->"Sincronizare oprită. Fișierul rămâne în Drive."
        message.startsWith("Google connection cancelled")->"Conectare anulată."
        message=="Connecting…"->"Se conectează…"
        message.contains("Inbox")->"Verifică numele coloanelor din Inbox."
        message.isBlank()->""
        else->"Sincronizare incompletă. Încearcă din nou din Setări."
    }
}
