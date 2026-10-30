package app.patra.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The locked vault.
 *
 * Files are encrypted at rest with AES-256-GCM under a random vault key. The vault key itself is
 * stored only wrapped (encrypted) by a key inside the Android Keystore that can be used only for
 * a few seconds after the phone's owner proves who they are (fingerprint or the phone's PIN /
 * pattern / password). So the vault opens only after a successful unlock, and the vault key is
 * kept in memory only while it is open; locking (or leaving the app) forgets it.
 */
class Vault(context: Context, dirName: String = "vault") {
    private val dir = File(context.filesDir, dirName).apply { mkdirs() }
    private val wrapped = File(dir, "key.bin")
    private var key: SecretKey? = null
    private val _open = MutableStateFlow(false)
    val open: StateFlow<Boolean> = _open

    val store = DocStore(File(dir, "docs"), { codec })

    private val codec = object : FileCodec {
        override fun encode(plain: ByteArray): ByteArray = encrypt(requireKey(), plain)
        override fun decode(stored: ByteArray): ByteArray = decrypt(requireKey(), stored)
    }

    val isSetUp get() = wrapped.exists()

    private fun requireKey() = key ?: throw VaultLockedException()

    /**
     * Makes sure the Keystore key exists. Throws if the phone has no screen lock
     * (Android refuses keys that need authentication then).
     */
    fun prepareKeystoreKey() {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        if (ks.containsAlias(ALIAS)) return
        // The vault was set up but Android has deleted its Keystore key (the screen lock was
        // removed). Making a fresh key here would hide that for good: the old key.bin could never
        // be unwrapped again and every unlock would end in "try again". Say so instead.
        if (wrapped.exists()) throw VaultKeyLostException()
        val b = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            // A new fingerprint must not lock the owner out of their own files.
            .setInvalidatedByBiometricEnrollment(false)
        if (Build.VERSION.SDK_INT >= 30) {
            b.setUserAuthenticationParameters(AUTH_SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION") b.setUserAuthenticationValidityDurationSeconds(AUTH_SECONDS)
        }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(b.build()) }.generateKey()
    }

    /** Call right after a successful BiometricPrompt: unwraps (or first creates) the vault key. */
    fun openAfterAuth() {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val kek = ks.getKey(ALIAS, null) as? SecretKey
            ?: throw (if (wrapped.exists()) VaultKeyLostException() else IllegalStateException("Keystore key missing; call prepareKeystoreKey first"))
        val raw: ByteArray = if (!wrapped.exists()) {
            val fresh = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val c = Cipher.getInstance(GCM).apply { init(Cipher.ENCRYPT_MODE, kek) }
            val ct = c.doFinal(fresh)
            val tmp = File(dir, "key.bin.tmp")
            tmp.writeBytes(c.iv + ct)
            tmp.renameTo(wrapped)
            fresh
        } else {
            val all = wrapped.readBytes()
            val c = Cipher.getInstance(GCM).apply { init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(128, all, 0, 12)) }
            try {
                c.doFinal(all, 12, all.size - 12)
            } catch (e: javax.crypto.AEADBadTagException) {
                // A Keystore key that is not the one key.bin was wrapped with: the vault is lost.
                throw VaultKeyLostException(e)
            }
        }
        key = SecretKeySpec(raw, "AES")
        raw.fill(0)
        _open.value = true
    }

    /** Tests only: opens with a given key, without the Keystore (no screen lock needed). */
    @androidx.annotation.VisibleForTesting
    internal fun openWithKeyForTest(raw: ByteArray) {
        key = SecretKeySpec(raw, "AES")
        _open.value = true
    }

    fun lock() {
        key = null
        _open.value = false
    }

    /**
     * True when the vault was set up but its Keystore key is gone (Android deletes
     * authentication-bound keys when the screen lock is removed). The old files can never be
     * read again; only [reset] makes the vault usable.
     */
    val keyLost: Boolean
        get() = wrapped.exists() && runCatching {
            !KeyStore.getInstance(KEYSTORE).apply { load(null) }.containsAlias(ALIAS)
        }.getOrDefault(false)

    /** Deletes every vault document and key.bin (irreversible); the next unlock starts a fresh vault. */
    fun reset() {
        lock()
        dir.deleteRecursively()
        dir.mkdirs()
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun encrypt(k: SecretKey, plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance(GCM).apply { init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv)) }
        return iv + c.doFinal(plain)
    }

    private fun decrypt(k: SecretKey, stored: ByteArray): ByteArray {
        val c = Cipher.getInstance(GCM).apply { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, stored, 0, 12)) }
        return c.doFinal(stored, 12, stored.size - 12)
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "patra_vault_kek"
        private const val GCM = "AES/GCM/NoPadding"
        private const val AUTH_SECONDS = 15
    }
}

class VaultLockedException : IllegalStateException("The vault is locked")

/** The vault's Keystore key no longer exists (or no longer matches key.bin): its files are unreadable. */
class VaultKeyLostException(cause: Throwable? = null) : IllegalStateException("The vault key was removed by Android", cause)

/** Copies a whole document from one store to another (re-encoding every file) and removes the source. */
fun moveDoc(id: String, from: DocStore, to: DocStore) {
    for (rel in from.files(id)) {
        if (rel.endsWith(".tmp")) continue
        to.writeRaw(id, rel, from.readRaw(id, rel))
    }
    check(to.load(id) != null) { "copy failed" }
    from.deleteForever(id)
}
