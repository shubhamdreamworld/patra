package app.patra

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.patra.data.VaultKeyLostException
import app.patra.ui.AppViewModel
import app.patra.ui.PatraRoot

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { PatraRoot(vm, this) }
        if (savedInstanceState == null) handleIncoming(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    /** PDFs and pictures shared to Patra or opened with it are imported. */
    private fun handleIncoming(intent: Intent?) {
        intent ?: return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            Intent.ACTION_SEND -> listOfNotNull(streamExtra(intent))
            Intent.ACTION_SEND_MULTIPLE -> streamList(intent)
            else -> emptyList()
        }
        if (uris.isEmpty()) return
        val type = intent.type ?: contentResolver.getType(uris[0]) ?: ""
        if (type == "application/pdf") vm.importPdfs(uris) else vm.importImages(uris)
    }

    @Suppress("DEPRECATION")
    private fun streamExtra(i: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamList(i: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)).orEmpty()

    fun setSecure(secure: Boolean) {
        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private val authenticators get() =
        if (Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** Fingerprint/face or the phone's own PIN, pattern or password opens the vault. */
    fun unlockVault() {
        val vault = Services.vault
        val can = BiometricManager.from(this).canAuthenticate(authenticators)
        if (can != BiometricManager.BIOMETRIC_SUCCESS) { vm.say(R.string.vault_need_lock); return }
        // The screen lock was removed after the vault was set up: Android deleted the key.
        if (vault.keyLost) { vm.vaultKeyLost(); return }
        try { vault.prepareKeystoreKey() } catch (e: VaultKeyLostException) {
            vm.vaultKeyLost(); return
        } catch (e: Exception) {
            android.util.Log.w("Patra", "keystore", e); vm.say(R.string.vault_need_lock); return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                try {
                    vault.openAfterAuth()
                    vm.vaultOpened()
                } catch (e: VaultKeyLostException) {
                    vm.vaultKeyLost()
                } catch (e: KeyPermanentlyInvalidatedException) {
                    vm.vaultKeyLost()
                } catch (e: UserNotAuthenticatedException) {
                    // The prompt said yes but the Keystore disagrees (e.g. a weak face unlock on
                    // Android 9/10, or the 15 s window passed): ask again rather than fail silently.
                    android.util.Log.w("Patra", "vault open: keystore not authenticated", e)
                    vm.say(R.string.vault_try_again)
                } catch (e: Exception) {
                    android.util.Log.w("Patra", "vault open", e)
                    vm.say(R.string.vault_try_again)
                }
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED -> Unit
                    BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL, BiometricPrompt.ERROR_NO_BIOMETRICS,
                    BiometricPrompt.ERROR_HW_NOT_PRESENT -> vm.say(R.string.vault_need_lock)
                    // Lockout, HW unavailable, timeout… — Android's own wording, already localised.
                    else -> vm.say(errString.toString())
                }
            }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.vault_unlock_title))
                .setSubtitle(getString(R.string.vault_unlock_subtitle))
                .setAllowedAuthenticators(authenticators)
                .build()
        )
    }
}
