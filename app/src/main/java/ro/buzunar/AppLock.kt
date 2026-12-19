package ro.buzunar

import android.app.Application
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import android.app.KeyguardManager
import android.os.Build
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle

private enum class Request { UNLOCK, ENABLE, DISABLE, REVEAL }

// Only the opt-in survives process death. Never restore an unlocked session from a Bundle.
class AppLock(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", 0)
    private val tr get() = Display(prefs.getString("language", "ro") == "ro", "")
    private val methods = Authenticators.DEVICE_CREDENTIAL or
        (if (Build.VERSION.SDK_INT >= 30) Authenticators.BIOMETRIC_STRONG else Authenticators.BIOMETRIC_WEAK)
    var enabled by mutableStateOf(prefs.getBoolean("appLock", false))
        private set
    var locked by mutableStateOf(enabled)
        private set
    private var pending by mutableStateOf<Request?>(null)
    val busy get() = pending != null
    var message by mutableStateOf("")
        private set
    private var autoPrompt = enabled

    fun attach(activity: MainActivity): BiometricPrompt {
        secureWindow(activity)
        return BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val request = pending ?: return
                    pending = null
                    message = ""
                    if (request == Request.REVEAL) {
                        if (!locked && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                            activity.privateAmounts = false
                        return
                    }
                    if (request != Request.UNLOCK) {
                        enabled = request == Request.ENABLE
                        prefs.edit().putBoolean("appLock", enabled).apply()
                        secureWindow(activity)
                        activity.lifecycleScope.launch { refreshWidgets(activity) }
                    }
                    // Older Android versions may deliver credential success before onResume.
                    locked = false
                    autoPrompt = false
                }
                override fun onAuthenticationError(code: Int, reason: CharSequence) {
                    val showing = pending == Request.REVEAL
                    pending = null
                    message = if (showing && code in listOf(BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED)) "" else reason.toString()
                }
                override fun onAuthenticationFailed() {
                    message = tr("Not recognized. Try again.", "Nu te-am recunoscut. Încearcă din nou.")
                }
            })
    }

    private fun secureWindow(activity: FragmentActivity) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        if (enabled) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
    }

    fun background() {
        if (enabled) {
            locked = true
            autoPrompt = true
            message = ""
        }
    }

    fun resume(activity: FragmentActivity, prompt: BiometricPrompt) {
        if (locked && autoPrompt && !busy) request(activity, prompt)
    }

    fun request(activity: FragmentActivity, prompt: BiometricPrompt, reveal: Boolean = false) {
        if (busy || activity.supportFragmentManager.isStateSaved ||
            !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        autoPrompt = false
        message = ""
        if (reveal && locked) return
        val allowed = if (reveal) Authenticators.BIOMETRIC_STRONG else methods
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        if (keyguard?.isDeviceSecure != true ||
            BiometricManager.from(activity).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            message = if (reveal) tr("Strong biometrics unavailable. Check your fingerprint settings.", "Biometria nu este disponibilă. Verifică setările amprentei.") else tr("Set up a screen lock in Android settings, then try again.",
                "Configurează blocarea ecranului în setările Android și încearcă din nou.")
            return
        }
        val purpose = when {
            reveal -> Request.REVEAL
            locked -> Request.UNLOCK
            enabled -> Request.DISABLE
            else -> Request.ENABLE
        }
        val title = when (purpose) {
            Request.REVEAL -> tr("Show amounts", "Afișează sumele")
            Request.UNLOCK -> tr("Unlock Buzunar", "Deblochează Buzunar")
            Request.ENABLE -> tr("Enable app lock", "Activează blocarea")
            Request.DISABLE -> tr("Disable app lock", "Dezactivează blocarea")
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setAllowedAuthenticators(allowed)
            .apply { if (reveal) setNegativeButtonText(tr("Cancel", "Anulează")) }
            .build()
        pending = purpose
        try {
            prompt.authenticate(info)
        } catch (_: IllegalStateException) {
            pending = null
            message = tr("Please try again.", "Încearcă din nou.")
        }
    }
}

@Composable
fun LockScreen(lock: AppLock, authenticate: () -> Unit) {
    val tr = LocalDisplay.current
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 380.dp).verticalScroll(rememberScrollState()).padding(26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(Icons.Default.Lock, null, Modifier.size(48.dp), tint = green)
            T("Buzunar", 30)
            Text(tr("Your app is locked.", "Aplicația este blocată."), color = Color.LightGray)
            if (lock.message.isNotBlank()) Text(lock.message, textAlign = TextAlign.Center)
            if (!lock.busy) Go(tr("Unlock", "Deblochează"), authenticate)
        }
    }
}

@Composable
fun LockSettings(lock: AppLock, authenticate: () -> Unit) {
    val tr = LocalDisplay.current
    T(tr("Privacy", "Confidențialitate"), 18)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Default.Fingerprint, null, Modifier.size(32.dp), tint = green)
        Column(Modifier.weight(1f)) {
            T(tr("Biometric lock", "Blocare biometrică"), 16)
            Text(tr("Unlock with biometrics or your phone’s screen lock.",
                "Deblochează cu biometria sau cu metoda de blocare a telefonului."),
                color = Color.LightGray)
        }
        Switch(checked = lock.enabled, enabled = !lock.busy, onCheckedChange = { authenticate() })
    }
    Text(tr("Locks when the app goes into the background. Screenshots and recent app previews are blocked.",
        "Se blochează când trece în fundal. Capturile de ecran și previzualizarea în aplicațiile recente sunt blocate."),
        color = Color.LightGray)
    if (lock.message.isNotBlank()) Text(lock.message, color = red)
}
