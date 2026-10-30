package app.patra.core

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream

/** Where finished files go: the phone's Downloads folder, a place the user picks, or the share sheet. */
object Output {
    const val FOLDER = "Patra"

    val canSaveToDownloads get() = Build.VERSION.SDK_INT >= 29

    /** Writes a new file into Downloads/Patra (MediaStore; no storage permission needed). */
    fun saveToDownloads(context: Context, fileName: String, mime: String, write: (OutputStream) -> Unit): Uri {
        // Written out so lint's API check sees the guard (canSaveToDownloads is the same test).
        if (Build.VERSION.SDK_INT < 29) throw IllegalStateException("Downloads/ needs Android 10")
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/$FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Could not create the file")
        try {
            resolver.openOutputStream(uri)!!.use(write)
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null); throw e
        }
        return uri
    }

    fun writeTo(context: Context, uri: Uri, write: (OutputStream) -> Unit) {
        context.contentResolver.openOutputStream(uri, "wt")!!.use(write)
    }

    private fun shareDir(context: Context) = File(context.cacheDir, "share").apply { mkdirs() }

    /** A file in the app's private cache that the share sheet can hand to another app. */
    fun shareFile(context: Context, fileName: String, write: (OutputStream) -> Unit): Uri {
        val f = File(shareDir(context), fileName)
        f.outputStream().use(write)
        return FileProvider.getUriForFile(context, context.packageName + ".files", f)
    }

    /** Shared copies are temporary: removed the next time the app starts. */
    fun clearShared(context: Context) { shareDir(context).listFiles()?.forEach { it.deleteRecursively() } }

    fun shareIntent(context: Context, uris: List<Uri>, mime: String, title: String): Intent {
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        send.type = mime
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
        return Intent.createChooser(send, title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(context, app.patra.MainActivity::class.java)))
    }

    /** Opens a saved file in another app (never Patra itself, which would import it again). */
    fun viewIntent(context: Context, uri: Uri, mime: String, title: String): Intent {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(view, title)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(context, app.patra.MainActivity::class.java)))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** A name that is safe as a file name. */
    fun safeName(name: String): String = name.replace(Regex("[\\\\/:*?\"<>|\\n\\r\\t]"), "_").trim().take(80).ifEmpty { "Patra" }
}
