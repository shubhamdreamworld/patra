package app.patra.work

import android.content.Context
import android.net.Uri
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.patra.Services
import app.patra.core.Docs
import app.patra.core.Output
import app.patra.core.PdfOptions
import app.patra.data.OcrState
import app.patra.data.PageSize
import app.patra.data.VaultLockedException
import java.io.OutputStream
import java.util.UUID

/** Reads the text of a document's pages in the background. */
class OcrWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(K_ID) ?: return Result.failure()
        val store = Services.store(inputData.getBoolean(K_VAULT, false))
        return try {
            Docs.ocr(store, id) { done, total -> setProgressAsync(workDataOf(K_DONE to done, K_TOTAL to total)) }
            Services.changed()
            Result.success()
        } catch (e: VaultLockedException) {
            Result.failure()
        } catch (e: Exception) {
            android.util.Log.w("Patra", "OCR failed", e)
            runCatching { store.load(id)?.let { store.save(it.copy(ocr = OcrState.Failed)) } }
            Services.changed()
            Result.failure()
        }
    }

    companion object {
        fun enqueue(context: Context, id: String, vault: Boolean) {
            val req = OneTimeWorkRequestBuilder<OcrWorker>()
                .setInputData(workDataOf(K_ID to id, K_VAULT to vault)).addTag(TAG_OCR).addTag("doc:$id").build()
            WorkManager.getInstance(context).enqueueUniqueWork("ocr-$id", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

enum class ExportFormat(val mime: String) { Pdf("application/pdf"), Jpg("image/jpeg"), Zip("application/zip") }
enum class ExportTarget { Downloads, Share, Picked }

/**
 * Makes the PDF (streamed page by page) or the JPGs and puts them where asked.
 * Output: the made files' URIs.
 */
class ExportWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(K_ID) ?: return Result.failure()
        val vault = inputData.getBoolean(K_VAULT, false)
        val store = Services.store(vault)
        val format = ExportFormat.valueOf(inputData.getString(K_FORMAT)!!)
        val target = ExportTarget.valueOf(inputData.getString(K_TARGET)!!)
        val password = Services.takeSecret(inputData.getString(K_SECRET))
        val ctx = applicationContext
        return try {
            val doc = store.load(id) ?: return Result.failure(workDataOf(K_ERROR to "missing"))
            val base = Output.safeName(doc.name)
            val uris = mutableListOf<Uri>()
            when (format) {
                ExportFormat.Pdf -> {
                    val plain = PdfOptions(
                        title = doc.name,
                        pageSize = PageSize.valueOf(inputData.getString(K_PAGESIZE) ?: PageSize.Auto.name),
                        textLayer = inputData.getBoolean(K_TEXT, true),
                        password = password,
                    )
                    // Books: one page size, chapter bookmarks, author.
                    val opts = if (doc.kind == app.patra.data.DocKind.Book) app.patra.core.book.Books.pdfOptions(store, doc, plain) else plain
                    val write: (OutputStream) -> Unit = { out ->
                        Docs.writePdf(store, doc, opts, out) { d, t -> setProgressAsync(workDataOf(K_DONE to d, K_TOTAL to t)) }
                    }
                    uris += when (target) {
                        ExportTarget.Downloads -> Output.saveToDownloads(ctx, "$base.pdf", format.mime, write)
                        ExportTarget.Share -> Output.shareFile(ctx, "$base.pdf", write)
                        ExportTarget.Picked -> Uri.parse(inputData.getString(K_URI)).also { Output.writeTo(ctx, it, write) }
                    }
                }
                ExportFormat.Zip -> {
                    val write: (OutputStream) -> Unit = { out ->
                        java.util.zip.ZipOutputStream(out).use { zip ->
                            doc.pages.forEachIndexed { i, p ->
                                val bytes = if (p.rot == 0) store.readPage(id, p) else Docs.pageJpeg(store, id, p)
                                val ext = if (p.rot == 0 && p.file.endsWith(".png")) "png" else "jpg"
                                zip.putNextEntry(java.util.zip.ZipEntry("page-%04d.%s".format(i + 1, ext)))
                                zip.write(bytes); zip.closeEntry()
                                setProgressAsync(workDataOf(K_DONE to i + 1, K_TOTAL to doc.pages.size))
                            }
                        }
                    }
                    uris += when (target) {
                        ExportTarget.Downloads -> Output.saveToDownloads(ctx, "$base.zip", format.mime, write)
                        ExportTarget.Share -> Output.shareFile(ctx, "$base.zip", write)
                        ExportTarget.Picked -> Uri.parse(inputData.getString(K_URI)).also { Output.writeTo(ctx, it, write) }
                    }
                }
                ExportFormat.Jpg -> doc.pages.forEachIndexed { i, p ->
                    val name = if (doc.pages.size == 1) "$base.jpg" else "$base-${i + 1}.jpg"
                    val bytes = Docs.pageJpeg(store, id, p)
                    val write: (OutputStream) -> Unit = { it.write(bytes) }
                    uris += when (target) {
                        ExportTarget.Downloads -> Output.saveToDownloads(ctx, name, format.mime, write)
                        ExportTarget.Share -> Output.shareFile(ctx, name, write)
                        ExportTarget.Picked -> error("one file only")
                    }
                    setProgress(workDataOf(K_DONE to i + 1, K_TOTAL to doc.pages.size))
                }
            }
            Result.success(workDataOf(K_URIS to uris.map { it.toString() }.toTypedArray(), K_FORMAT to format.name))
        } catch (e: VaultLockedException) {
            Result.failure(workDataOf(K_ERROR to "locked"))
        } catch (e: Exception) {
            android.util.Log.w("Patra", "export failed", e)
            Result.failure(workDataOf(K_ERROR to (e.message ?: e.javaClass.simpleName)))
        }
    }

    companion object {
        fun enqueue(
            context: Context, id: String, vault: Boolean, format: ExportFormat, target: ExportTarget,
            pageSize: PageSize, textLayer: Boolean, password: String?, picked: Uri? = null,
        ): UUID {
            val data = Data.Builder()
                .putString(K_ID, id).putBoolean(K_VAULT, vault).putString(K_FORMAT, format.name)
                .putString(K_TARGET, target.name).putString(K_PAGESIZE, pageSize.name).putBoolean(K_TEXT, textLayer)
                .putString(K_URI, picked?.toString())
                .putString(K_SECRET, password?.takeIf { it.isNotEmpty() }?.let { Services.putSecret(it) })
                .build()
            val req = OneTimeWorkRequestBuilder<ExportWorker>().setInputData(data).addTag(TAG_EXPORT).build()
            WorkManager.getInstance(context).enqueue(req)
            return req.id
        }
    }
}

const val K_ID = "id"
const val K_VAULT = "vault"
const val K_DONE = "done"
const val K_TOTAL = "total"
const val K_FORMAT = "format"
const val K_TARGET = "target"
const val K_PAGESIZE = "pageSize"
const val K_TEXT = "text"
const val K_URI = "uri"
const val K_URIS = "uris"
const val K_SECRET = "secret"
const val K_ERROR = "error"
const val TAG_OCR = "ocr"
const val TAG_EXPORT = "export"
