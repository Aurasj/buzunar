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

suspend fun enableCopies(ctx:Context,uri:Uri,password:String)=copyLock.withLock{
    val c=Cipher.getInstance("AES/GCM/NoPadding")
    c.init(Cipher.ENCRYPT_MODE,deviceKey())
    val wrapped=Base64.encodeToString(c.iv+c.doFinal(password.toByteArray()),Base64.NO_WRAP)
    ctx.contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    check(settings(ctx).edit().putString("autoUri",uri.toString()).putString("autoSecret",wrapped)
        .putString("autoDay",LocalDate.now().toString()).remove("copyFailed").commit())
}

suspend fun disableCopies(ctx:Context)=copyLock.withLock{
    val prefs=settings(ctx)
    val uri=prefs.getString("autoUri",null)
    prefs.edit().remove("autoUri").remove("autoSecret").remove("autoDay").remove("copyFailed").apply()
    if(uri!=null)runCatching{ctx.contentResolver.releasePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_WRITE_URI_PERMISSION)}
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
        requireNotNull(ctx.contentResolver.openOutputStream(Uri.parse(uri),"wt")).use{it.write(bytes)}
        prefs.edit().putString("autoDay",day).remove("copyFailed").apply()
    }catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(_:Exception){
        prefs.edit().putBoolean("copyFailed",true).apply()
        notifyPocket(ctx,"copy",display(ctx)("Backup failed. Check Settings.","Copia a eșuat. Verifică Setările."))
    }
}
