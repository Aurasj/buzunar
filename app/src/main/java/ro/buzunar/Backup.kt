package ro.buzunar

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import org.json.*
import java.io.*
import java.time.LocalDate
import java.security.SecureRandom
import javax.crypto.*
import javax.crypto.spec.*

private const val LIMIT=16*1024*1024
internal fun readCopy(ctx:android.content.Context,target:Uri):ByteArray {
    val out=ByteArrayOutputStream()
    requireNotNull(ctx.contentResolver.openInputStream(target)).use{stream->
        val buf=ByteArray(8192)
        while(true){
            val count=stream.read(buf)
            if(count<0)break
            require(out.size()+count<=LIMIT)
            out.write(buf,0,count)
        }
    }
    return out.toByteArray()
}
internal fun encode(a:Archive,tr:Display,planning:Planning):ByteArray {
    val data=JSONObject().put("version",1).put("ro",tr.ro).put("rate",tr.rate)
        .put("planning",planning.json())
        .put("entries",JSONArray(a.rows.map{e->listOf(e.id,e.day,e.kind,e.cents,e.title,e.category,e.note,e.parent,e.due,e.created)}))
        .put("pending",JSONArray(a.pending.map{it.item}.map{e->listOf(e.id,e.day,e.kind,e.cents,e.title,e.category,e.note,e.parent,e.due,e.created)}))
        .put("receipts",JSONArray(a.seen))
        .put("plans",JSONArray(a.plans.map{p->listOf(p.id,p.title,p.category,p.kind,p.cents,p.start,p.frequency,p.step,p.paused)}))
        .put("categories",JSONArray(a.categories.map{c->listOf(c.name,c.kind,c.icon,c.color)}))
    return data.toString().toByteArray().also{require(it.size<=LIMIT-64)}
}
internal fun decode(bytes:ByteArray):Triple<Archive,Display,Planning>{
    val obj=JSONObject(String(bytes,Charsets.UTF_8))
    require(obj.getInt("version")==1)
    val d=Display(obj.getBoolean("ro"),obj.getString("rate"))
    require(d.rate.isEmpty()||validRate(d.rate))
    fun <T> read(name:String,block:(JSONArray)->T):List<T>{
        val array=obj.getJSONArray(name)
        return List(array.length()){block(array.getJSONArray(it))}
    }
    val entries=read("entries"){v->
        Entry(v.getString(0),v.getString(1),v.getString(2),v.getLong(3),v.getString(4),v.getString(5),
            v.getString(6),v.getString(7),v.getString(8),v.getLong(9))
    }
    require(entries.count{it.kind=="Opening"}==1)
    val indexed=entries.associateBy{it.id}
    require(indexed.size==entries.size)
    val paid=mutableMapOf<String,Long>()
    for(e in entries){
        require(e.id.isNotBlank()&&LocalDate.parse(e.day).year in 1..9999)
        require(e.kind in listOf("Opening","Expense","Income","Lent","Borrowed","Paid","Received"))
        require(e.cents in 0L..999999999999L && (e.kind=="Opening"||e.cents>0))
        if(e.due.isNotBlank())require(LocalDate.parse(e.due)>=LocalDate.parse(e.day))
        if(e.kind=="Paid"||e.kind=="Received"){
            val loan=indexed.getValue(e.parent)
            require(loan.kind==if(e.kind=="Paid")"Borrowed" else "Lent")
            val total=(paid[e.parent]?:0L)+e.cents
            require(total<=loan.cents&&e.day>=loan.day)
            paid[e.parent]=total
        }else require(e.parent.isEmpty())
    }
    val r=obj.getJSONArray("receipts")
    val receipts=List(r.length()){r.getString(it)}
    require(receipts.distinct().size==receipts.size)
    val plans=read("plans"){v->
        Plan(v.getString(0),v.getString(1),v.getString(2),v.getString(3),v.getLong(4),v.getString(5),
            v.getString(6),v.getInt(7),v.getBoolean(8)).also{
            require(it.kind in listOf("Income","Expense") && it.cents in 1L..999999999999L && it.step>=0)
            require(it.date().year in 1900..9999)
        }
    }
    val categories=read("categories"){v->
        Category(v.getString(0),v.getString(1),v.getString(2),v.getInt(3)).also{
            require(it.color in palette.indices && it.icon in cats && it.kind in listOf("Income","Expense"))
        }
    }
    require(plans.distinctBy{it.id}.size==plans.size&&categories.distinctBy{it.name}.size==categories.size)
    val pending=if(!obj.has("pending"))emptyList() else read("pending"){v->
        val e=Entry(v.getString(0),v.getString(1),v.getString(2),v.getLong(3),v.getString(4),v.getString(5),
            v.getString(6),v.getString(7),v.getString(8),v.getLong(9))
        require(e.id.startsWith("dot-") || e.id.startsWith("plan-"))
        require(e.id !in indexed && e.id !in receipts && LocalDate.parse(e.day).year in 1..9999)
        require(e.kind in listOf("Expense","Income","Lent","Borrowed","Paid","Received") && e.cents in 1L..999999999999L)
        if(e.due.isNotEmpty())require(LocalDate.parse(e.due)>=LocalDate.parse(e.day))
        require(e.parent.isNotEmpty()==(e.kind=="Paid"||e.kind=="Received"))
        Pending(e.id,e)
    }
    require(pending.distinctBy{it.key}.size==pending.size)
    return Triple(Archive(entries,receipts,plans,categories,pending),d,obj.optJSONObject("planning")?.let{readPlanning(it)}?:Planning())
}
internal fun crypt(data:ByteArray,pass:String,write:Boolean):ByteArray{
    val salt=if(write)ByteArray(16).also{SecureRandom().nextBytes(it)} else data.copyOfRange(0,16)
    val spec=PBEKeySpec(pass.toCharArray(),salt,600000,256)
    val key=try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}
        finally{spec.clearPassword()}
    val cipher=Cipher.getInstance("AES/GCM/NoPadding")
    val secret=SecretKeySpec(key,"AES")
    key.fill(0)
    if(write){
        cipher.init(Cipher.ENCRYPT_MODE,secret)
        require(cipher.iv.size==12)
        return salt+cipher.iv+cipher.doFinal(data)
    }
    cipher.init(Cipher.DECRYPT_MODE,secret,GCMParameterSpec(128,data.copyOfRange(16,28)))
    return cipher.doFinal(data,28,data.size-28)
}

@Composable private fun BackupCard(title:String,description:String,action:String,stop:Boolean=false,click:()->Unit){
    Column(Modifier.fillMaxWidth().background(gray,round).padding(16.dp),
        verticalArrangement=Arrangement.spacedBy(10.dp)){
        T(title,19)
        Text(description,color=Color(0xFFE0E4EB))
        if(stop)OutlinedButton(click,Modifier.fillMaxWidth().heightIn(min=48.dp),shape=round){T(action,16,red)}
        else Go(action,click)
    }
}

@Composable fun Backup(dao:Journal,cloud:Cloud,hasData:Boolean,applyDisplay:(Display)->Unit,applyPlan:(Planning)->Unit){
    val ctx=LocalContext.current
    val tr=LocalDisplay.current
    val scope=rememberCoroutineScope()
    var password by remember{mutableStateOf("")}
    var check by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var preview by remember{mutableStateOf<Triple<Archive,Display,Planning>?>(null)}
    var status by remember{mutableStateOf("")}
    var automatic by rememberSaveable{mutableStateOf(false)}
    var active by remember{mutableStateOf(settings(ctx).contains("autoUri"))}
    var writing by rememberSaveable{mutableStateOf(true)}
    var uri by rememberSaveable{mutableStateOf<Uri?>(null)}
    fun execute(block:suspend ()->Unit){
        if(busy)return
        busy=true
        status=""
        scope.launch{
            try{block()}catch(e:CancellationException){throw e}
            catch(e:Exception){status=tr("Check the file, password and available storage.","Verifică fișierul, parola și spațiul disponibil.")}
            finally{busy=false;password="";check=""}
        }
    }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){file->
        if(file!=null)uri=file
    }
    val importFile=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){file->
        if(file!=null)uri=file
    }
    T(tr("Backup & restore","Copie și restaurare"),22)
    if(status.isNotEmpty())Text(status,Modifier.fillMaxWidth().background(gray,round).padding(14.dp),color=Color.White)
    if(!busy){
        if(uri==null){
            if(hasData){
                BackupCard(tr("Manual backup","Copie manuală"),
                    tr("Save a password-protected file on your phone or in Drive.",
                        "Salvezi o copie protejată cu parolă pe telefon sau în Drive."),
                    tr("Save a copy now","Salvează o copie acum")){
                    status="";automatic=false;writing=true
                    export.launch("Buzunar-"+LocalDate.now()+".buzunar")
                }
                val last=settings(ctx).getString("autoDay","").orEmpty()
                BackupCard(tr("Daily backup","Copie zilnică"),
                    when{
                        !active->tr("Choose a separate file. Buzunar updates it daily when Android allows it.",
                            "Alegi un fișier separat. Buzunar îl actualizează zilnic în fundal, când permite Android.")
                        settings(ctx).getBoolean("copyFailed",false)->tr("Update failed. Check file access or set up daily backup again with a new file.",
                            "Actualizarea a eșuat. Verifică accesul la fișier. Pentru o configurare veche, oprește și reactivează copia zilnică într-un fișier nou.")
                        last.isBlank()->tr("Daily backup is on.","Copia zilnică este activă.")
                        else->tr("Last backup · ","Ultima copie · ")+last
                    },
                    if(active)tr("Turn off daily backup","Oprește copia zilnică") else tr("Set up daily backup","Activează copia zilnică"),active){
                    if(active)execute{disableCopies(ctx);active=false}
                    else {status="";automatic=true;writing=true;export.launch("Buzunar-auto.buzunar")}
                }
            }
            if(hasRecovery(ctx)){
                BackupCard(tr("Local recovery","Copie locală de rezervă"),
                    tr("The last protected file on this phone. Use the daily backup password.",
                        "Pe acest telefon păstrăm o copie verificată. Folosește parola copiei zilnice."),
                    tr("Preview local copy","Verifică copia locală")){
                    status="";automatic=false;writing=false;uri=Uri.EMPTY
                }
            }
            BackupCard(tr("Restore data","Restaurare date"),
                tr("Choose a .buzunar file and enter its password. Current data is replaced only after confirmation.",
                    "Alegi un fișier .buzunar și introduci parola. Datele actuale se înlocuiesc doar după ce confirmi."),
                tr("Choose a backup file","Alege fișierul de restaurat")){
                status="";automatic=false;writing=false;importFile.launch(arrayOf("*/*"))
            }
        }else{
            val target=uri!!
            T(if(!writing)tr("Restore data","Restaurare date") else if(automatic)tr("Daily backup","Copie zilnică") else tr("Manual backup","Copie manuală"),18,green)
            Text(if(writing)tr("Choose at least 10 characters. Keep the password safe. It cannot be recovered.",
                "Alege o parolă de minimum 10 caractere. Păstreaz-o separat. Nu poate fi recuperată.")
                else tr("Enter the password used to save this file.","Introdu parola folosită la salvarea copiei."))
            OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text(tr("Password","Parolă"))},
                singleLine=true,visualTransformation=PasswordVisualTransformation())
            if(writing)OutlinedTextField(check,{check=it},Modifier.fillMaxWidth(),label={Text(tr("Repeat password","Repetă parola"))},
                singleLine=true,visualTransformation=PasswordVisualTransformation())
            if(writing && check.isNotEmpty() && password!=check)Text(tr("Passwords do not match.","Parolele nu coincid."),color=red)
            Button(enabled=password.length>=10&&(!writing||password==check),modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),shape=round,onClick={
                    val pass=password
                    execute{
                        if(writing){
                            require(hasData)
                            val saved=withContext(Dispatchers.IO){
                                val bytes=crypt(encode(dao.archive(),tr,settings(ctx).planning()),pass,true)
                                requireNotNull(ctx.contentResolver.openOutputStream(target,"wt")).use{it.write(bytes)}
                                bytes
                            }
                            uri=null
                            status=tr("Backup saved.","Copie salvată.")
                            if(automatic){
                                active=runCatching{withContext(Dispatchers.IO){enableCopies(ctx,target,pass,saved)}}.isSuccess
                                if(!active)status=tr("File saved once. Choose another location for daily writes.","Fișier salvat o dată. Alege altă locație pentru copiile zilnice.")
                            }
                        }else{
                            preview=withContext(Dispatchers.IO){
                                val bytes=if(target==Uri.EMPTY)recoveryBytes(ctx) else readCopy(ctx,target)
                                decode(crypt(bytes,pass,false))
                            }
                        }
                    }
            }){Text(if(writing)tr("Encrypt and save","Criptează și salvează") else tr("Preview","Verifică fișierul"))}
            TextButton({uri=null;check="";password=""}){Text(tr("Cancel","Anulează"))}
        }
    }else CircularProgressIndicator()
    preview?.let{(a,d,p)->
        AlertDialog(onDismissRequest={preview=null},title={Text(tr("Replace local data?","Înlocuiești datele locale?"))},
            text={Text(tr("Transactions","Tranzacții")+" · "+(a.rows.size-1)+"\n"+
                tr("Schedules","Recurențe")+" · "+a.plans.size+"\n"+
                tr("Current data will be replaced. Sheets sync and daily copies will pause.","Datele actuale vor fi înlocuite. Sincronizarea Sheets și copia zilnică se opresc."))},
            confirmButton={TextButton(enabled=!cloud.busy,onClick={
                preview=null
                execute{
                    withContext(NonCancellable){
                    syncLock.withLock{
                        disableCopies(ctx);active=false
                        settings(ctx).edit().putBoolean("sync",false).remove("stamp").commit()
                        cloud.linked=false
                        cloud.status=""
                        dao.restore(a)
                    }
                    applyPlan(p)
                    applyDisplay(d)
                    uri=null
                    status=d("Restored.","Restaurare finalizată.")
                    refreshWidgets(ctx)
                    }
                }
            }){Text(tr("Restore","Restaurează"))}},
            dismissButton={TextButton({preview=null}){Text(tr("Cancel","Anulează"))}})
    }
}
