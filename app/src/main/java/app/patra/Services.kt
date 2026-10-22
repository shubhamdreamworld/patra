package app.patra

import android.content.Context
import app.patra.data.DocStore
import app.patra.data.FileCodec
import app.patra.data.Prefs
import app.patra.data.Vault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** The app's few long-lived objects. */
object Services {
    lateinit var app: Context; private set
    lateinit var library: DocStore; private set
    lateinit var vault: Vault; private set
    lateinit var prefs: Prefs; private set

    private val _changes = MutableStateFlow(0L)
    /** Bumped after any change to stored documents, so open screens reload. */
    val changes: StateFlow<Long> = _changes
    fun changed() { _changes.value = _changes.value + 1 }

    fun store(vaulted: Boolean) = if (vaulted) vault.store else library

    /** Passwords for PDFs being made are kept only in memory, never in WorkManager's database. */
    private val secrets = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun putSecret(value: String): String = java.util.UUID.randomUUID().toString().also { secrets[it] = value }
    fun takeSecret(token: String?): String? = token?.let { secrets.remove(it) }

    fun init(context: Context) {
        app = context.applicationContext
        prefs = Prefs(app)
        library = DocStore(File(app.filesDir, "docs"), { FileCodec.Plain }, File(app.filesDir, "trash"))
        vault = Vault(app)
    }
}
