package ro.buzunar

import android.net.Uri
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
internal fun encode(a:Archive,tr:Display):ByteArray {
    val data=JSONObject().put("version",1).put("ro",tr.ro).put("rate",tr.rate)
        .put("entries",JSONArray(a.rows.map{e->listOf(e.id,e.day,e.kind,e.cents,e.title,e.category,e.note,e.parent,e.due,e.created)}))
        .put("receipts",JSONArray(a.seen))
        .put("plans",JSONArray(a.plans.map{p->listOf(p.id,p.title,p.category,p.kind,p.cents,p.start,p.frequency,p.step,p.paused)}))
        .put("categories",JSONArray(a.categories.map{c->listOf(c.name,c.kind,c.icon,c.color)}))
    return data.toString().toByteArray().also{require(it.size<=LIMIT-64)}
}
private fun decode(bytes:ByteArray):Pair<Archive,Display>{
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
    return Archive(entries,receipts,plans,categories) to d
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

@Composable fun Backup(dao:Journal,cloud:Cloud,hasData:Boolean,applyDisplay:(Display)->Unit){
    val ctx=LocalContext.current
    val tr=LocalDisplay.current
    val scope=rememberCoroutineScope()
    var password by remember{mutableStateOf("")}
    var check by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var preview by remember{mutableStateOf<Pair<Archive,Display>?>(null)}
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
    Text(tr("Save your copy on the phone or in Drive. Keep the password safe. It cannot be recovered.",
        "Salvează copia pe telefon sau în Drive. Păstrează parola separat. Nu o vei putea recupera."),color=androidx.compose.ui.graphics.Color.White)
    if(!busy){
        if(uri==null){
            if(hasData){
            T(tr("Daily backup","Copie zilnică"),17,green)
            if(active){
                Text(if(settings(ctx).getBoolean("copyFailed",false))tr("Daily copy failed. Check storage access.","Copia zilnică a eșuat. Verifică accesul la fișier.")
                    else tr("Last daily copy · ","Ultima copie zilnică · ")+settings(ctx).getString("autoDay",""))
                TextButton({execute{disableCopies(ctx);active=false}}){Text(tr("Stop daily copies","Oprește copiile zilnice"))}
            }else{
                Text(tr("Daily copies update one separate file when Android allows background work. Choose a provider that permits ongoing access.",
                    "Buzunar actualizează un fișier separat în fundal. Alege o locație care permite acces permanent."))
                TextButton({automatic=true;writing=true;export.launch("Buzunar-auto.buzunar")}){Text(tr("Set up daily copy","Configurează copia zilnică"))}
            }
            T(tr("Manual backup","Copie manuală"),17,green)
            Go(tr("Export backup","Exportă copia")){
                automatic=false;writing=true
                export.launch("Buzunar-"+LocalDate.now()+".buzunar")
            }
            }
            TextButton({automatic=false;writing=false;importFile.launch(arrayOf("*/*"))}){Text(tr("Restore file","Restaurează din fișier"))}
        }else{
            val target=uri!!
            OutlinedTextField(password,{password=it},label={Text(tr("Password · 10+ characters","Parolă · minimum 10 caractere"))},
                singleLine=true,visualTransformation=PasswordVisualTransformation())
            if(writing)OutlinedTextField(check,{check=it},label={Text(tr("Repeat password","Repetă parola"))},
                singleLine=true,visualTransformation=PasswordVisualTransformation())
            if(password.length>=10&&(!writing||password==check)){
                Go(if(writing)tr("Encrypt and save","Criptează și salvează") else tr("Preview","Verifică fișierul")){
                    val pass=password
                    execute{
                        if(writing){
                            require(hasData)
                            withContext(Dispatchers.IO){
                                val bytes=crypt(encode(dao.archive(),tr),pass,true)
                                requireNotNull(ctx.contentResolver.openOutputStream(target,"wt")).use{it.write(bytes)}
                            }
                            uri=null
                            status=tr("Backup saved.","Copie salvată.")
                            if(automatic){
                                active=runCatching{withContext(Dispatchers.IO){enableCopies(ctx,target,pass)}}.isSuccess
                                if(!active)status=tr("File saved once. Choose another location for daily writes.","Fișier salvat o dată. Alege altă locație pentru copiile zilnice.")
                            }
                        }else{
                            preview=withContext(Dispatchers.IO){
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
                                decode(crypt(out.toByteArray(),pass,false))
                            }
                        }
                    }
                }
            }
            TextButton({uri=null;check="";password=""}){Text(tr("Cancel","Anulează"))}
        }
    }else CircularProgressIndicator()
    if(status.isNotEmpty())Text(status)
    preview?.let{(a,d)->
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
