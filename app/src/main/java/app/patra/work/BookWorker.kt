package app.patra.work

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.patra.Services
import app.patra.core.book.Books
import app.patra.data.SheetState
import app.patra.data.VaultLockedException
import kotlinx.coroutines.delay

/**
 * Processes a book's waiting photos one at a time (split → flatten → crop/deskew → clean →
 * read text), so only one or two full pictures are ever in memory. Pauses when the phone is
 * getting hot.
 */
class BookWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(K_ID) ?: return Result.failure()
        val store = Services.store(inputData.getBoolean(K_VAULT, false))
        val power = applicationContext.getSystemService(PowerManager::class.java)
        var done = 0
        try {
            while (true) {
                val meta = Books.meta(store, id) ?: return Result.failure()
                val next = meta.sheets.firstOrNull { it.state == SheetState.Waiting } ?: break
                val total = done + meta.waiting
                setProgress(workDataOf(K_DONE to done, K_TOTAL to total))
                // Let a hot phone cool down between pages.
                if (Build.VERSION.SDK_INT >= 29) {
                    var waited = 0
                    while (power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE && waited < 60) { delay(1000); waited++ }
                }
                val t0 = System.currentTimeMillis()
                try {
                    Books.process(store, id, next.id) { android.util.Log.d("PatraBook", it) }
                } catch (e: VaultLockedException) {
                    throw e
                } catch (e: OutOfMemoryError) {
                    android.util.Log.w("PatraBook", "out of memory on ${next.id}")
                    Books.edit(store, id) { d, m -> Triple(d, m.copy(sheets = m.sheets.map { if (it.id == next.id) it.copy(state = SheetState.Failed) else it }), Unit) }
                } catch (e: Exception) {
                    android.util.Log.w("PatraBook", "sheet failed", e)
                    Books.edit(store, id) { d, m -> Triple(d, m.copy(sheets = m.sheets.map { if (it.id == next.id) it.copy(state = SheetState.Failed) else it }), Unit) }
                }
                android.util.Log.d("PatraBook", "sheet ${next.id} took ${System.currentTimeMillis() - t0} ms")
                done++
                Services.changed()
                delay(150)
            }
            return Result.success()
        } catch (e: VaultLockedException) {
            return Result.failure()
        }
    }

    companion object {
        fun enqueue(context: Context, id: String, vault: Boolean) {
            val req = OneTimeWorkRequestBuilder<BookWorker>()
                .setInputData(workDataOf(K_ID to id, K_VAULT to vault)).addTag(TAG_BOOK).addTag("doc:$id").build()
            // A running worker picks up new photos itself; a finished one is started again.
            WorkManager.getInstance(context).enqueueUniqueWork("book-$id", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }
    }
}

const val TAG_BOOK = "book"
