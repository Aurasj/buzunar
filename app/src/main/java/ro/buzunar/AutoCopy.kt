package ro.buzunar

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val alias="buzunar.auto.v1"
private val copyLock=Mutex()
private fun deviceKey():SecretKey {
    val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
    (store.getKey(alias,null) as? SecretKey)?.let{return it}
    val generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore")
    generator.init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
    return generator.generateKey()
}

private fun recoveryFile(ctx:Context)=android.util.AtomicFile(java.io.File(ctx.noBackupFilesDir,"last-good.buzunar"))
fun hasRecovery(ctx:Context)=recoveryFile(ctx).baseFile.exists()
suspend fun recoveryBytes(ctx:Context)=copyLock.withLock{recoveryFile(ctx).readFully()}

private fun storeRecovery(ctx:Context,bytes:ByteArray){
    val file=recoveryFile(ctx)
    val output=file.startWrite()
    try{
        output.write(bytes)
        output.fd.sync()
        file.finishWrite(output)
    }catch(t:Throwable){file.failWrite(output);throw t}
    check(file.readFully().contentEquals(bytes))
}
private fun verifyCopy(ctx:Context,uri:Uri,bytes:ByteArray){
    check(readCopy(ctx,uri).contentEquals(bytes))
}
suspend fun enableCopies(ctx:Context,uri:Uri,password:String,bytes:ByteArray)=copyLock.withLock{
    val c=Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.ENCRYPT_MODE,deviceKey())
    val wrapped=Base64.encodeToString(c.iv+c.doFinal(password.toByteArray()),Base64.NO_WRAP)
    verifyCopy(ctx,uri,bytes)
    decode(crypt(bytes,password,false))
    ctx.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    storeRecovery(ctx,bytes)
    check(settings(ctx).edit().putString("autoUri",uri.toString()).putString("autoSecret",wrapped)
        .putString("autoDay",LocalDate.now().toString()).remove("copyFailed").commit())
}

suspend fun disableCopies(ctx:Context)=copyLock.withLock{
    val prefs=settings(ctx)
    val uri=prefs.getString("autoUri",null)
    prefs.edit().remove("autoUri").remove("autoSecret").remove("autoDay").remove("copyFailed").apply()
    if(uri!=null)runCatching{ctx.contentResolver.releasePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)}
    Unit
}

suspend fun dailyCopy(ctx:Context,dao:Journal)=copyLock.withLock{
    val prefs=settings(ctx)
    val uri=prefs.getString("autoUri",null)?:return@withLock
    val day=LocalDate.now().toString()
    if(day==prefs.getString("autoDay",""))return@withLock
    try{
        val stored=Base64.decode(requireNotNull(prefs.getString("autoSecret",null)),Base64.NO_WRAP)
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE,deviceKey(),GCMParameterSpec(128,stored.copyOfRange(0,12)))
        val pass=String(c.doFinal(stored,12,stored.size-12),Charsets.UTF_8)
        val data=dao.archive()
        require(data.rows.any{it.kind=="Opening"})
        val bytes=crypt(encode(data,display(ctx),settings(ctx).planning()),pass,true)
        // Never truncate the provider's only usable copy. Older installs may lack read permission.
        val target=Uri.parse(uri)
        val previous=try{
            readCopy(ctx,target).also{decode(crypt(it,pass,false))}
        }catch(e:SecurityException){throw e}
        catch(e:Exception){null}
        if(previous!=null)storeRecovery(ctx,previous)
        else {
            val fallback=recoveryFile(ctx).readFully()
            decode(crypt(fallback,pass,false))
        }
        decode(crypt(bytes,pass,false))
        requireNotNull(ctx.contentResolver.openOutputStream(target,"wt")).use{it.write(bytes)}
        verifyCopy(ctx,target,bytes)
        prefs.edit().putString("autoDay",day).remove("copyFailed").apply()
    }catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(_:Exception){
        prefs.edit().putBoolean("copyFailed",true).apply()
        notifyPocket(ctx,"copy",display(ctx)("Backup failed. Check Settings.","Copia a eșuat. Verifică Setările."))
    }
}
