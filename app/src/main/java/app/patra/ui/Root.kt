package app.patra.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.patra.MainActivity
import app.patra.R
import app.patra.data.DocKind
import app.patra.work.ExportFormat
import app.patra.work.ExportTarget
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.launch

/** What screens can ask the activity to do (open the scanner, pickers, the vault prompt). */
class Actions(
    val scan: (kind: DocKind, intoId: String?, vault: Boolean) -> Unit,
    val pickImages: () -> Unit,
    val pickPdf: () -> Unit,
    val unlockVault: () -> Unit,
    val saveAs: (id: String, vault: Boolean, textLayer: Boolean, password: String?, fileName: String) -> Unit,
)

private class PendingScan(var kind: DocKind = DocKind.Scan, var intoId: String? = null, var vault: Boolean = false)
private class PendingSave(var id: String = "", var vault: Boolean = false, var text: Boolean = true, var password: String? = null)

@Composable
fun PatraRoot(vm: AppViewModel, activity: MainActivity) {
    val settings by vm.settings.collectAsState()
    val context = LocalContext.current
    val snack = remember { SnackbarHostState() }
    val pending = remember { PendingScan() }
    val pendingSave = remember { PendingSave() }

    val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode != Activity.RESULT_OK) vm.textNext = false
        else {
            val r = GmsDocumentScanningResult.fromActivityResultIntent(res.data)
            vm.scanned(r?.pages?.map { it.imageUri }.orEmpty(), pending.kind, pending.intoId, pending.vault)
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(100)) { uris ->
        if (uris.isNotEmpty()) vm.importImages(uris)
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) vm.importPdfs(uris)
    }
    val saveAsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) vm.export(pendingSave.id, pendingSave.vault, ExportFormat.Pdf, ExportTarget.Picked, pendingSave.text, pendingSave.password, uri)
    }

    val actions = remember {
        Actions(
            scan = { kind, intoId, vault ->
                pending.kind = kind; pending.intoId = intoId; pending.vault = vault
                val options = GmsDocumentScannerOptions.Builder()
                    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                    .setGalleryImportAllowed(true)
                    .setPageLimit(if (kind == DocKind.IdCard) 2 else 100)
                    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    .build()
                GmsDocumentScanning.getClient(options).getStartScanIntent(activity)
                    .addOnSuccessListener { scanLauncher.launch(IntentSenderRequest.Builder(it).build()) }
                    .addOnFailureListener { e ->
                        android.util.Log.w("Patra", "scanner", e)
                        vm.say(R.string.scanner_unavailable)
                    }
            },
            pickImages = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            pickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
            unlockVault = { activity.unlockVault() },
            saveAs = { id, vault, text, pw, name ->
                pendingSave.id = id; pendingSave.vault = vault; pendingSave.text = text; pendingSave.password = pw
                saveAsLauncher.launch(name)
            },
        )
    }

    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            launch {
                val r = snack.showSnackbar(m.text, m.actionLabel, withDismissAction = m.actionLabel != null,
                    duration = if (m.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed) m.action?.invoke() else m.onDismiss?.invoke()
            }
        }
    }
    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.Launch -> try { context.startActivity(e.intent) } catch (x: ActivityNotFoundException) { vm.say(R.string.no_app) }
            }
        }
    }

    val tab by vm.tab.collectAsState()
    val vaultOpen by vm.vaultOpen.collectAsState()
    val route = vm.stack.last()
    val secure = vm.secureScreen()
    LaunchedEffect(secure, tab, vaultOpen, route) { activity.setSecure(vm.secureScreen()) }
    LaunchedEffect(vaultOpen) { if (!vaultOpen) ImageCache.clearVault() }

    BackHandler(enabled = vm.stack.size > 1) { vm.back() }

    val dark = isDark(settings.theme)
    LaunchedEffect(dark) {
        val t = android.graphics.Color.TRANSPARENT
        val style = if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t)
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    PatraTheme(settings.theme) {
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(targetState = route, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "route") { r ->
                when (r) {
                    Route.Home -> HomeScreen(vm, actions, snack)
                    is Route.Document -> DocumentScreen(vm, actions, snack, r.id, r.vault, r.sheet)
                    is Route.Pages -> PagesScreen(vm, snack, r.id, r.vault)
                    is Route.Text -> TextScreen(vm, snack, r.id, r.vault)
                    is Route.Sign -> SignScreen(vm, snack, r.id, r.vault, r.page)
                    Route.SignaturePad -> SignaturePadScreen(vm)
                    Route.Settings -> SettingsScreen(vm)
                    Route.About -> AboutScreen(vm)
                    is Route.Book -> app.patra.ui.book.BookScreen(vm, actions, snack, r.id, r.vault)
                    is Route.BookCapture -> app.patra.ui.book.BookCaptureScreen(vm, r.id, r.vault, r.insertBefore, r.replaceSheet)
                    is Route.Spine -> app.patra.ui.book.SpineScreen(vm, r.id, r.vault, r.sheetId)
                }
            }
            val pwFor by vm.pdfPasswordFor.collectAsState()
            pwFor?.let { uri ->
                TextInputDialog(
                    title = stringResource(R.string.pdf_locked_title), initial = "", confirm = stringResource(R.string.open),
                    password = true, label = stringResource(R.string.password),
                    onDismiss = { vm.pdfPasswordFor.value = null },
                    onConfirm = { pw -> vm.pdfPasswordFor.value = null; vm.importPdf(uri, pw) },
                )
            }
            val busy by vm.busy.collectAsState()
            busy?.let { (text, p) -> BusyVeil(text, p) }
        }
    }
}
