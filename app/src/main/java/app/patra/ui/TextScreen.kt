package app.patra.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.patra.R
import app.patra.Services
import app.patra.data.Doc
import app.patra.data.OcrState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The text found on the pages: select any part, copy all, share. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextScreen(vm: AppViewModel, snack: SnackbarHostState, id: String, vault: Boolean) {
    val changes by Services.changes.collectAsState()
    val progress by vm.ocrProgress.collectAsState()
    var doc by remember { mutableStateOf<Doc?>(null) }
    var pages by remember { mutableStateOf<List<String?>>(emptyList()) }
    val store = vm.store(vault)
    LaunchedEffect(id, changes) {
        val d = vm.load(id, vault)
        doc = d
        if (d != null) pages = withContext(Dispatchers.IO) { d.pages.map { p -> runCatching { store.readOcr(id, p)?.text }.getOrNull() } }
    }
    val context = LocalContext.current
    val all = pages.filterNotNull().filter { it.isNotBlank() }.joinToString("\n\n")
    val running = progress[id]

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(R.string.text_title)) },
                actions = {
                    IconButton(onClick = { vm.readText(id, vault) }, enabled = running == null) { Icon(Icons.Default.Refresh, stringResource(R.string.read_again)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (all.isNotEmpty()) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val shareWith = stringResource(R.string.share_with)
                Button(onClick = { copy(context, all, sensitive = vault); vm.say(R.string.copied) }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Icon(Icons.Default.ContentCopy, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.copy_all))
                }
                FilledTonalButton(onClick = {
                    vm.launch(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, all), shareWith))
                }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                    Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.share))
                }
            }
        },
    ) { pad ->
        val d = doc
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (running != null) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(if (running.second > 0) stringResource(R.string.reading_text_n, running.first, running.second) else stringResource(R.string.reading_text))
                    LinearProgressIndicator(progress = { if (running.second > 0) running.first / running.second.toFloat() else 0f },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
            when {
                d == null -> {}
                all.isEmpty() && running == null -> EmptyState(Icons.AutoMirrored.Filled.TextSnippet,
                    stringResource(if (d.ocr == OcrState.Done) R.string.no_text_found else R.string.text_not_read),
                    stringResource(R.string.text_body)) {
                    Button(onClick = { vm.readText(id, vault) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.read_text)) }
                }
                else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    itemsIndexed(pages) { i, t ->
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(stringResource(R.string.page_n, i + 1), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.heightIn(min = 6.dp))
                                SelectionContainer {
                                    Text(if (t.isNullOrBlank()) stringResource(if (t == null) R.string.page_not_read else R.string.page_no_text) else t,
                                        style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun copy(context: Context, text: String, sensitive: Boolean) {
    val cm = context.getSystemService(ClipboardManager::class.java)
    val clip = ClipData.newPlainText("Patra", text)
    if (sensitive && Build.VERSION.SDK_INT >= 24) {
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    }
    cm.setPrimaryClip(clip)
}
