package app.patra

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.patra.core.Output
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlin.concurrent.thread

class PatraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(this)
        Services.init(this)
        thread(name = "patra-cleanup") {
            Services.library.emptyTrash()
            Output.clearShared(this)
        }
        // Leaving the app locks the vault (its key is forgotten).
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                if (Services.vault.open.value) {
                    Services.vault.lock()
                }
            }
        })
    }
}
