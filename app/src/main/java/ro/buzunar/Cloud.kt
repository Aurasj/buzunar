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
    var busy by mutableStateOf(false)
    var linked by mutableStateOf(false)
    var status by mutableStateOf("")
    var consent by mutableStateOf(false)
    var ask:()->Unit={}
}

@Composable fun rememberCloud(dao:Journal,ready:Boolean):Cloud{
    val ctx=LocalContext.current as Activity
    val prefs=remember{ctx.getSharedPreferences("settings",0)}
    val scope=rememberCoroutineScope()
    val cloud=remember{Cloud().apply{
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
    cloud.ask={authorize(true)}
    LaunchedEffect(ready){if(ready && cloud.linked)authorize(false)}
    if(cloud.consent)AlertDialog(
        onDismissRequest={cloud.consent=false},
        title={Text("Connect Google Sheets?")},
        text={Text("Your balance, transactions, loans and notes will be sent to a Buzunar spreadsheet in the selected Google Drive. Apps with Drive access, including Dot, may read it. New Inbox rows are imported at launch or on refresh. Only edit Inbox in Sheets.")},
        confirmButton={TextButton({cloud.consent=false;authorize(true)}){Text("Continue")}},
        dismissButton={TextButton({cloud.consent=false}){Text("Cancel")}}
    )
    return cloud
}
@Composable fun CloudSettings(cloud:Cloud){
    val ctx=LocalContext.current
    val prefs=ctx.getSharedPreferences("settings",0)
    T("Google Sheets",18)
    if(cloud.status.isNotBlank())Text(cloud.status)
    if(!cloud.busy){
        if(cloud.linked){
            Go("Sync now"){cloud.ask()}
            TextButton({
                val id=prefs.getString("sheet",null)
                ctx.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://docs.google.com/spreadsheets/d/"+id+"/edit")))
            }){Text("Open spreadsheet")}
            TextButton({
                prefs.edit().putBoolean("sync",false).apply()
                cloud.linked=false
                cloud.status="Sync paused. Your spreadsheet remains in Drive."
            }){Text("Pause sync")}
        }else Go(if(prefs.contains("sheet"))"Resume sync" else "Connect Google Sheets"){cloud.consent=true}
    }
}
