package app.patra.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.patra.R
import app.patra.Services
import app.patra.core.Docs
import app.patra.core.Output
import app.patra.core.PdfPasswordNeeded
import app.patra.data.Doc
import app.patra.data.DocKind
import app.patra.data.OcrState
import app.patra.data.PageRef
import app.patra.data.Settings
import app.patra.data.SortOrder
import app.patra.data.moveDoc
import app.patra.work.ExportFormat
import app.patra.work.ExportTarget
import app.patra.work.ExportWorker
import app.patra.work.K_DONE
import app.patra.work.K_ERROR
import app.patra.work.K_TOTAL
import app.patra.work.K_URIS
import app.patra.work.OcrWorker
import app.patra.work.TAG_OCR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/** Screens, as a simple back stack. */
sealed interface Route {
    data object Home : Route
    data class Document(val id: String, val vault: Boolean, val sheet: DocSheet? = null) : Route
    data class Pages(val id: String, val vault: Boolean) : Route
    data class Text(val id: String, val vault: Boolean) : Route
    data class Sign(val id: String, val vault: Boolean, val page: Int) : Route
    data object SignaturePad : Route
    data object Settings : Route
    data object About : Route
    data class Book(val id: String, val vault: Boolean) : Route
    data class BookCapture(val id: String, val vault: Boolean, val insertBefore: String? = null, val replaceSheet: String? = null) : Route
    data class Spine(val id: String, val vault: Boolean, val sheetId: String) : Route
}

/** A sheet a document screen opens with (from the Tools tab). */
enum class DocSheet { Protect }

enum class HomeTab { Documents, Tools, Vault }

/** A one-line message at the bottom; [action] runs when its button is pressed. */
data class Message(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null, val onDismiss: (() -> Unit)? = null)

/** Things only the activity can do. */
sealed interface UiEvent {
    data class Launch(val intent: Intent) : UiEvent
}

/** What the home screen's "pick documents" dialog is for. */
enum class PickPurpose { Merge, Split, Compress, Protect, Sign, Vault }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()
    private val lib = Services.library
    private val vault = Services.vault
    val settings: StateFlow<Settings> = Services.prefs.settings

    val stack = mutableStateListOf<Route>(Route.Home)
    val route get() = stack.last()
    val tab = MutableStateFlow(HomeTab.Documents)
    /** "Text from photo": open the text right after the next scan. */
    var textNext = false
    val pickForPages = MutableStateFlow(false)

    private val _docs = MutableStateFlow<List<Doc>>(emptyList())
    private val texts = MutableStateFlow<Map<String, String>>(emptyMap())
    private val hidden = MutableStateFlow<Set<String>>(emptySet())
    val query = MutableStateFlow("")
    val loaded = MutableStateFlow(false)

    val docs: StateFlow<List<Doc>> = combine(_docs, query, settings, texts, hidden) { all, q, s, t, h ->
        val list = all.filter { it.id !in h }.filter { d ->
            q.isBlank() || d.name.contains(q.trim(), ignoreCase = true) || (t[d.id]?.contains(q.trim(), ignoreCase = true) == true)
        }
        when (s.sort) {
            SortOrder.Newest -> list.sortedByDescending { it.modified }
            SortOrder.Oldest -> list.sortedBy { it.modified }
            SortOrder.NameAz -> list.sortedBy { it.name.lowercase() }
            SortOrder.NameZa -> list.sortedByDescending { it.name.lowercase() }
            SortOrder.Largest -> list.sortedByDescending { it.bytes }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val allDocs: StateFlow<List<Doc>> = _docs

    /** Which words matched in the text (for "found in text" hints). */
    fun textMatch(id: String): Boolean {
        val q = query.value.trim()
        return q.isNotEmpty() && texts.value[id]?.contains(q, ignoreCase = true) == true
    }

    val vaultOpen: StateFlow<Boolean> = vault.open
    private val _vaultDocs = MutableStateFlow<List<Doc>>(emptyList())
    val vaultDocs: StateFlow<List<Doc>> = _vaultDocs
    /** True once an unlock found that Android had deleted the vault's Keystore key (see Vault.keyLost). */
    val vaultKeyLost = MutableStateFlow(false)

    fun vaultKeyLost() {
        vaultKeyLost.value = true
        say(R.string.vault_key_lost)
    }

    /** Wipes the unreadable vault so a fresh one can be used (the owner confirmed in the UI). */
    fun resetVault() = viewModelScope.launch {
        withContext(Dispatchers.IO) { vault.reset() }
        vaultKeyLost.value = false
        _vaultDocs.value = emptyList()
        say(R.string.vault_reset_done)
    }

    /** Page progress of text reading, per document id. */
    val ocrProgress: StateFlow<Map<String, Pair<Int, Int>>> =
        WorkManager.getInstance(app).getWorkInfosByTagFlow(TAG_OCR).map { infos ->
            infos.filter { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }.mapNotNull { w ->
                val id = w.tags.firstOrNull { it.startsWith("doc:") }?.removePrefix("doc:") ?: return@mapNotNull null
                id to (w.progress.getInt(K_DONE, 0) to w.progress.getInt(K_TOTAL, 0))
            }.toMap()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _messages = MutableSharedFlow<Message>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    /** A blocking "working…" overlay: text and optional progress (0..1). */
    val busy = MutableStateFlow<Pair<String, Float?>?>(null)
    /** An export in progress (shown in the export sheet). */
    val exporting = MutableStateFlow<Pair<Int, Int>?>(null)

    init {
        viewModelScope.launch { Services.changes.collect { reload() } }
        viewModelScope.launch {
            vault.open.collect { open ->
                if (open) reloadVault() else {
                    _vaultDocs.value = emptyList()
                    // Never leave a vault screen showing after it locked.
                    if (stack.any { it.isVault() }) {
                        stack.removeAll { it.isVault() }
                        if (stack.isEmpty()) stack.add(Route.Home)
                    }
                }
            }
        }
    }

    private fun Route.isVault() = when (this) {
        is Route.Document -> vault; is Route.Pages -> vault; is Route.Text -> vault; is Route.Sign -> vault
        is Route.Book -> vault; is Route.BookCapture -> vault; is Route.Spine -> vault
        else -> false
    }

    /** True while a vault screen is showing (the window is then kept out of screenshots). */
    fun secureScreen(): Boolean = route.isVault() || (route == Route.Home && tab.value == HomeTab.Vault && vault.open.value)

    private suspend fun reload() {
        val list = withContext(Dispatchers.IO) { lib.list() }
        _docs.value = list
        loaded.value = true
        viewModelScope.launch(Dispatchers.IO) { texts.value = list.associate { it.id to lib.readText(it.id) } }
        if (vault.open.value) reloadVault()
    }

    private suspend fun reloadVault() {
        _vaultDocs.value = withContext(Dispatchers.IO) { runCatching { vault.store.list() }.getOrDefault(emptyList()) }
            .sortedByDescending { it.modified }
    }

    fun refresh() = viewModelScope.launch { reload() }

    // ---- navigation ----

    fun open(r: Route) { stack.add(r) }
    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex); return true
    }
    fun replaceTop(r: Route) { stack[stack.lastIndex] = r }

    fun say(text: String) { _messages.tryEmit(Message(text)) }
    fun say(res: Int, vararg args: Any) = say(ctx.getString(res, *args))
    fun launch(intent: Intent) { _events.tryEmit(UiEvent.Launch(intent)) }

    fun store(vaulted: Boolean) = Services.store(vaulted)

    suspend fun load(id: String, vaulted: Boolean): Doc? = withContext(Dispatchers.IO) { runCatching { store(vaulted).load(id) }.getOrNull() }

    private fun work(label: Int, block: suspend () -> Unit) = viewModelScope.launch {
        busy.value = ctx.getString(label) to null
        try { withContext(Dispatchers.IO) { block() } }
        catch (e: app.patra.data.VaultLockedException) { say(R.string.vault_locked_msg) }
        catch (e: Exception) { android.util.Log.w("Patra", "failed", e); say(R.string.error_generic, e.message ?: "") }
        finally { busy.value = null; Services.changed() }
    }

    // ---- making documents ----

    /** Pages back from the scanner. [intoId] adds them to an existing document. */
    fun scanned(uris: List<Uri>, kind: DocKind, intoId: String?, intoVault: Boolean) = work(R.string.saving_pages) {
        if (uris.isEmpty()) return@work
        val store = store(intoVault)
        val doc = if (kind == DocKind.IdCard) {
            val cards = uris.mapNotNull { u -> ctx.contentResolver.openInputStream(u)?.use { it.readBytes() } }
            Docs.addPageImages(ctx, store, DocKind.IdCard, listOf(app.patra.core.Images.idCardSheet(cards)))
        } else Docs.addImages(ctx, store, intoId, uris, kind)
        afterNewPages(doc, intoVault)
        withContext(Dispatchers.Main) {
            if (intoId == null) open(Route.Document(doc.id, intoVault))
            if (textNext) { textNext = false; if (!settings.value.autoOcr) OcrWorker.enqueue(ctx, doc.id, intoVault); open(Route.Text(doc.id, intoVault)) }
        }
    }

    fun importImages(uris: List<Uri>) = work(R.string.importing) {
        if (uris.isEmpty()) return@work
        val doc = Docs.addImages(ctx, lib, null, uris, DocKind.Import)
        afterNewPages(doc, false)
        withContext(Dispatchers.Main) { open(Route.Document(doc.id, false)) }
    }

    /** A PDF to import that turned out to need its password. */
    val pdfPasswordFor = MutableStateFlow<Uri?>(null)

    /** PDFs from the phone, one after another. Locked ones ask for their password afterwards. */
    fun importPdfs(uris: List<Uri>) = viewModelScope.launch {
        val made = uris.mapNotNull { importOne(it, null) }
        if (made.size == 1) open(Route.Document(made[0], false))
        else if (made.size > 1) say(R.string.imported_n, made.size)
    }

    fun importPdf(uri: Uri, password: String? = null) = viewModelScope.launch {
        importOne(uri, password)?.let { open(Route.Document(it, false)) }
    }

    private suspend fun importOne(uri: Uri, password: String?): String? {
        busy.value = ctx.getString(R.string.importing) to 0f
        try {
            val name = displayName(uri)?.removeSuffix(".pdf")?.removeSuffix(".PDF") ?: Docs.newName(ctx, DocKind.Import)
            val doc = withContext(Dispatchers.IO) {
                Docs.importPdf(ctx, lib, uri, name, password) { i, n -> busy.value = ctx.getString(R.string.importing_page, i, n) to i / n.toFloat() }
            }
            afterNewPages(doc, false)
            return doc.id
        } catch (e: PdfPasswordNeeded) {
            if (password != null) say(R.string.wrong_password)
            pdfPasswordFor.value = uri
        } catch (e: Exception) {
            android.util.Log.w("Patra", "import failed", e)
            say(R.string.error_generic, e.message ?: "")
        } finally { busy.value = null; Services.changed() }
        return null
    }

    private fun displayName(uri: Uri): String? = runCatching {
        ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    private fun afterNewPages(doc: Doc, vaulted: Boolean) {
        if (settings.value.autoOcr) OcrWorker.enqueue(ctx, doc.id, vaulted)
    }

    fun readText(id: String, vaulted: Boolean) = OcrWorker.enqueue(ctx, id, vaulted)

    // ---- editing ----

    fun rename(id: String, vaulted: Boolean, name: String) = work(R.string.saving) { Docs.rename(store(vaulted), id, name) }

    fun setPages(id: String, vaulted: Boolean, pages: List<PageRef>) = work(R.string.saving) {
        val d = Docs.setPages(store(vaulted), id, pages)
        if (d != null && d.ocr == OcrState.Queued) OcrWorker.enqueue(ctx, id, vaulted)
    }

    /** Delete with Undo: the document is hidden at once and removed when the message goes away. */
    fun delete(ids: List<String>) {
        if (ids.isEmpty()) return
        hidden.value = hidden.value + ids
        viewModelScope.launch(Dispatchers.IO) { ids.forEach { lib.trash(it) } }
        val text = if (ids.size == 1) ctx.getString(R.string.deleted_one) else ctx.getString(R.string.deleted_many, ids.size)
        _messages.tryEmit(Message(text, ctx.getString(R.string.undo), action = {
            viewModelScope.launch(Dispatchers.IO) {
                ids.forEach { lib.restore(it) }
                hidden.value = hidden.value - ids.toSet()
                Services.changed()
            }
        }, onDismiss = {
            viewModelScope.launch(Dispatchers.IO) {
                ids.forEach { lib.purge(it) }
                hidden.value = hidden.value - ids.toSet()
                Services.changed()
            }
        }))
        if (route is Route.Document && (route as Route.Document).id in ids) back()
    }

    fun deleteVault(id: String) = work(R.string.deleting) {
        vault.store.deleteForever(id)
        withContext(Dispatchers.Main) { stack.removeAll { it is Route.Document && it.id == id && it.vault }; if (stack.isEmpty()) stack.add(Route.Home) }
    }

    fun merge(ids: List<String>) = work(R.string.merging) {
        if (ids.size < 2) return@work
        val d = Docs.merge(ctx, lib, ids, ctx.getString(R.string.merged_name, Docs.newName(ctx, DocKind.Scan)))
        withContext(Dispatchers.Main) { say(R.string.merged_done, ids.size); open(Route.Document(d.id, false)) }
    }

    fun split(id: String, vaulted: Boolean, cuts: List<Int>) = work(R.string.splitting) {
        val parts = Docs.split(ctx, store(vaulted), id, cuts)
        withContext(Dispatchers.Main) { say(R.string.split_done, parts.size) }
    }

    fun compress(id: String, vaulted: Boolean, level: Docs.Compression) = work(R.string.compressing) {
        val before = store(vaulted).load(id)?.bytes ?: 0
        val d = Docs.compress(ctx, store(vaulted), id, level) ?: return@work
        withContext(Dispatchers.Main) {
            say(R.string.compressed_done, sizeText(before), sizeText(d.bytes))
            open(Route.Document(d.id, vaulted))
        }
    }

    fun sign(id: String, vaulted: Boolean, page: Int, box: RectF) = work(R.string.signing) {
        val sig = signature() ?: return@work
        Docs.sign(store(vaulted), id, page, sig, box)
        withContext(Dispatchers.Main) { back(); say(R.string.signed_done) }
    }

    // ---- signature ----

    private val sigFile get() = File(ctx.filesDir, "signature.png")
    val hasSignature = MutableStateFlow(sigFile.exists())

    fun signature(): Bitmap? = if (sigFile.exists()) android.graphics.BitmapFactory.decodeFile(sigFile.path) else null

    val sigVersion = MutableStateFlow(0)
    private var pendingSign: Route.Sign? = null

    /** Opens signing; asks for a signature first if there is none yet. */
    fun openSign(id: String, vaulted: Boolean, page: Int) {
        val r = Route.Sign(id, vaulted, page)
        if (hasSignature.value) open(r) else { pendingSign = r; open(Route.SignaturePad) }
    }

    /** Saves the drawn signature, then continues to placing it (or goes back). */
    fun saveSignature(bmp: Bitmap) = viewModelScope.launch {
        withContext(Dispatchers.IO) { sigFile.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        hasSignature.value = true
        sigVersion.value++
        val p = pendingSign
        pendingSign = null
        if (p != null) replaceTop(p) else back()
    }

    fun deleteSignature() { sigFile.delete(); hasSignature.value = false }

    // ---- vault ----

    fun toVault(ids: List<String>) = work(R.string.moving_to_vault) {
        ids.forEach { moveDoc(it, lib, vault.store) }
        withContext(Dispatchers.Main) {
            stack.removeAll { it is Route.Document && it.id in ids && !it.vault }
            if (stack.isEmpty()) stack.add(Route.Home)
            say(R.string.moved_to_vault, ids.size)
        }
        reloadVault()
    }

    fun fromVault(id: String) = work(R.string.moving_out) {
        moveDoc(id, vault.store, lib)
        withContext(Dispatchers.Main) {
            stack.removeAll { it.isVault() }
            if (stack.isEmpty()) stack.add(Route.Home)
            say(R.string.moved_out)
        }
        reloadVault()
    }

    fun vaultOpened() = viewModelScope.launch {
        reloadVault()
        // Text reading that waited for the vault to open.
        _vaultDocs.value.filter { it.ocr == OcrState.Queued }.forEach { OcrWorker.enqueue(ctx, it.id, true) }
    }

    fun lockVault() { vault.lock() }

    // ---- export ----

    fun export(id: String, vaulted: Boolean, format: ExportFormat, target: ExportTarget, textLayer: Boolean, password: String?, picked: Uri? = null) {
        val workId: UUID = ExportWorker.enqueue(ctx, id, vaulted, format, target, settings.value.pageSize, textLayer, password, picked)
        exporting.value = 0 to 0
        viewModelScope.launch {
            val wm = WorkManager.getInstance(ctx)
            val info = wm.getWorkInfoByIdFlow(workId).first { w ->
                if (w != null && w.state == WorkInfo.State.RUNNING) exporting.value = w.progress.getInt(K_DONE, 0) to w.progress.getInt(K_TOTAL, 0)
                w != null && w.state.isFinished
            }!!
            exporting.value = null
            if (info.state != WorkInfo.State.SUCCEEDED) {
                val err = info.outputData.getString(K_ERROR)
                if (err == "locked") say(R.string.vault_locked_msg) else say(R.string.error_generic, err ?: "")
                return@launch
            }
            val uris = info.outputData.getStringArray(K_URIS).orEmpty().map(Uri::parse)
            if (uris.isEmpty()) return@launch
            when (target) {
                ExportTarget.Share -> launch(Output.shareIntent(ctx, uris, format.mime, ctx.getString(R.string.share_with)))
                ExportTarget.Downloads -> _messages.tryEmit(Message(
                    if (uris.size == 1) ctx.getString(R.string.saved_to_downloads) else ctx.getString(R.string.saved_n_to_downloads, uris.size),
                    ctx.getString(R.string.open), action = { launch(Output.viewIntent(ctx, uris[0], format.mime, ctx.getString(R.string.open_with))) }))
                ExportTarget.Picked -> _messages.tryEmit(Message(ctx.getString(R.string.saved), ctx.getString(R.string.open),
                    action = { launch(Output.viewIntent(ctx, uris[0], format.mime, ctx.getString(R.string.open_with))) }))
            }
        }
    }

    fun updateSettings(f: (Settings) -> Settings) = Services.prefs.update(f)

    // ---- books ----

    val newBookDialog = MutableStateFlow(false)

    /** Opens a document: books open their page grid, everything else the page viewer. */
    fun openDoc(d: Doc, vaulted: Boolean) = open(if (d.kind == DocKind.Book) Route.Book(d.id, vaulted) else Route.Document(d.id, vaulted))

    fun newBook(title: String, author: String, layout: app.patra.data.BookLayout, mode: app.patra.core.book.ColorMode, rtl: Boolean) = viewModelScope.launch {
        val d = withContext(Dispatchers.IO) { app.patra.core.book.Books.create(lib, title, author, layout, mode, rtl) }
        Services.changed()
        open(Route.Book(d.id, false))
        open(Route.BookCapture(d.id, false))
    }

    private fun bookWork(vaulted: Boolean, id: String, process: Boolean = false, f: (app.patra.data.DocStore) -> Unit) = viewModelScope.launch {
        try { withContext(Dispatchers.IO) { f(store(vaulted)) } }
        catch (e: app.patra.data.VaultLockedException) { say(R.string.vault_locked_msg) }
        catch (e: Exception) { android.util.Log.w("Patra", "book", e); say(R.string.error_generic, e.message ?: "") }
        if (process) app.patra.work.BookWorker.enqueue(ctx, id, vaulted)
        Services.changed()
    }

    fun bookSetPages(id: String, vaulted: Boolean, pages: List<PageRef>) = bookWork(vaulted, id) {
        app.patra.core.book.Books.setPages(it, id, pages)
        if (pages.any { p -> it.readOcr(id, p) == null }) OcrWorker.enqueue(ctx, id, vaulted)
    }
    fun bookRedo(id: String, vaulted: Boolean, sheetId: String, change: (app.patra.data.Sheet) -> app.patra.data.Sheet) =
        bookWork(vaulted, id, process = true) { app.patra.core.book.Books.redo(it, id, sheetId, change) }
    fun bookChapter(id: String, vaulted: Boolean, file: String, name: String?) = bookWork(vaulted, id) { app.patra.core.book.Books.setChapter(it, id, file, name) }
    fun bookDeletePages(id: String, vaulted: Boolean, files: Set<String>) = bookWork(vaulted, id) { app.patra.core.book.Books.deletePages(it, id, files) }

    /** New book settings; a new layout, colour or reading direction processes every photo again. */
    fun bookSettings(id: String, vaulted: Boolean, old: app.patra.data.BookMeta, new: app.patra.data.BookMeta) {
        val again = old.layout != new.layout || old.mode != new.mode || old.rtl != new.rtl
        bookWork(vaulted, id, process = again) { s ->
            app.patra.core.book.Books.setSettings(s, id) { m ->
                val n = m.copy(title = new.title, author = new.author, layout = new.layout, mode = new.mode, rtl = new.rtl)
                if (again) n.copy(sheets = n.sheets.map { it.copy(state = app.patra.data.SheetState.Waiting, spread = null, mode = null) }) else n
            }
        }
    }

    companion object {
        fun sizeText(bytes: Long): String = when {
            bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0)
            bytes >= 1_000 -> "${bytes / 1_000} KB"
            else -> "$bytes B"
        }
    }
}
