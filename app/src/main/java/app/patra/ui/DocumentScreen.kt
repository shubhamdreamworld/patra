package app.patra.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.patra.R
import app.patra.Services
import app.patra.core.Output
import app.patra.data.Doc
import app.patra.data.DocKind
import app.patra.data.OcrState
import app.patra.work.ExportFormat
import app.patra.work.ExportTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScreen(vm: AppViewModel, actions: Actions, snack: SnackbarHostState, id: String, vault: Boolean, sheet: DocSheet? = null) {
    val changes by Services.changes.collectAsState()
    var doc by remember { mutableStateOf<Doc?>(null) }
    LaunchedEffect(id, changes) { doc = vm.load(id, vault) }
    val d = doc ?: return
    val store = vm.store(vault)
    val pager = rememberPagerState { d.pages.size }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf(sheet == DocSheet.Protect) }
    var protect by remember { mutableStateOf(sheet == DocSheet.Protect) }
    var confirmDelete by remember { mutableStateOf(false) }
    var split by remember { mutableStateOf(false) }
    var compress by remember { mutableStateOf(false) }
    val progress by vm.ocrProgress.collectAsState()
    var zoomed by remember { mutableStateOf(false) }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = {
                    Column(Modifier.clickable(onClickLabel = stringResource(R.string.rename)) { rename = true }) {
                        Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        val p = progress[d.id]
                        Text(
                            when {
                                p != null -> stringResource(R.string.reading_text_n, p.first, p.second)
                                else -> pluralStringResource(R.plurals.pages, d.pages.size, d.pages.size) + " · " + AppViewModel.sizeText(d.bytes) +
                                    (if (vault) " · " + stringResource(R.string.in_vault) else "")
                            },
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { export = true }) { Icon(Icons.Default.Share, stringResource(R.string.share_save)) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            MenuItem(Icons.Default.DriveFileRenameOutline, R.string.rename) { menu = false; rename = true }
                            if (d.kind != DocKind.IdCard) MenuItem(Icons.Default.AddAPhoto, R.string.add_pages) { menu = false; actions.scan(DocKind.Scan, d.id, vault) }
                            MenuItem(Icons.Default.ViewModule, R.string.edit_pages) { menu = false; vm.open(Route.Pages(d.id, vault)) }
                            MenuItem(Icons.Default.Draw, R.string.sign) {
                                menu = false
                                vm.openSign(d.id, vault, pager.currentPage)
                            }
                            MenuItem(Icons.Default.Compress, R.string.compress) { menu = false; compress = true }
                            MenuItem(Icons.AutoMirrored.Filled.CallSplit, R.string.split) { menu = false; split = true }
                            MenuItem(Icons.Default.Password, R.string.protect) { menu = false; protect = true; export = true }
                            HorizontalDivider()
                            if (vault) MenuItem(Icons.Default.LockOpen, R.string.move_out_of_vault) { menu = false; vm.fromVault(d.id) }
                            else MenuItem(Icons.Default.Lock, R.string.move_to_vault) { menu = false; vm.toVault(listOf(d.id)) }
                            MenuItem(Icons.Default.Delete, R.string.delete) { menu = false; confirmDelete = true }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            BottomAppBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    BarAction(Icons.Default.Download, R.string.save) { protect = false; export = true }
                    BarAction(Icons.Default.Share, R.string.share) { protect = false; export = true }
                    BarAction(Icons.AutoMirrored.Filled.TextSnippet, R.string.text) { vm.open(Route.Text(d.id, vault)) }
                    BarAction(Icons.Default.ViewModule, R.string.pages) { vm.open(Route.Pages(d.id, vault)) }
                    BarAction(Icons.Default.Draw, R.string.sign) {
                        vm.openSign(d.id, vault, pager.currentPage)
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            if (d.pages.isEmpty()) {
                EmptyState(Icons.Default.AddAPhoto, stringResource(R.string.no_pages), stringResource(R.string.no_pages_body))
            } else {
                HorizontalPager(pager, userScrollEnabled = !zoomed, modifier = Modifier.fillMaxSize(), key = { d.pages.getOrNull(it)?.file ?: it }) { i ->
                    val page = d.pages.getOrNull(i) ?: return@HorizontalPager
                    ZoomablePage(store, d.id, page, stringResource(R.string.page_n_of, i + 1, d.pages.size)) { zoomed = it }
                }
                Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)) {
                    Text("${pager.currentPage + 1} / ${d.pages.size}", style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                }
            }
        }
    }

    if (rename) TextInputDialog(stringResource(R.string.rename), d.name, stringResource(R.string.save), onDismiss = { rename = false }, onConfirm = {
        rename = false; vm.rename(d.id, vault, it)
    })
    if (confirmDelete) {
        if (vault) ConfirmDialog(stringResource(R.string.delete_vault_title), stringResource(R.string.delete_vault_body), stringResource(R.string.delete),
            onDismiss = { confirmDelete = false }) { vm.deleteVault(d.id) }
        else ConfirmDialog(pluralStringResource(R.plurals.delete_docs_title, 1, 1), stringResource(R.string.delete_docs_body), stringResource(R.string.delete),
            onDismiss = { confirmDelete = false }) { vm.delete(listOf(d.id)) }
    }
    if (split) SplitDialog(d, onDismiss = { split = false }) { split = false; vm.split(d.id, vault, it) }
    if (compress) CompressDialog(d, onDismiss = { compress = false }) { compress = false; vm.compress(d.id, vault, it) }
    if (export) ExportSheet(vm, actions, d, vault, protect, onDismiss = { export = false; protect = false })
}

@Composable
private fun MenuItem(icon: ImageVector, label: Int, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(label)) }, leadingIcon = { Icon(icon, null) }, onClick = onClick, modifier = Modifier.heightIn(min = 48.dp))
}

@Composable
private fun BarAction(icon: ImageVector, label: Int, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
    }
}

/** A page: pinch or double-tap to zoom; drag to look around while zoomed. */
@Composable
private fun ZoomablePage(store: app.patra.data.DocStore, docId: String, page: app.patra.data.PageRef, label: String, onZoom: (Boolean) -> Unit) {
    val img = rememberPage(store, docId, page, 2200)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
        onZoom(scale > 1f)
    }
    Box(
        Modifier.fillMaxSize().padding(16.dp)
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                    onZoom(scale > 1f)
                })
            }
            .transformable(state, canPan = { scale > 1f }),
        contentAlignment = Alignment.Center,
    ) {
        if (img == null) androidx.compose.material3.CircularProgressIndicator()
        else Image(img, contentDescription = null, modifier = Modifier.fillMaxSize().graphicsLayer {
            scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
        })
    }
}

/** Save or share as PDF or JPG; searchable text; password. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(vm: AppViewModel, actions: Actions, d: Doc, vault: Boolean, startProtected: Boolean, onDismiss: () -> Unit, book: Boolean = false) {
    val settings by vm.settings.collectAsState()
    val exporting by vm.exporting.collectAsState()
    var format by remember { mutableStateOf(ExportFormat.Pdf) }
    val pdf = format == ExportFormat.Pdf
    var searchable by remember { mutableStateOf(settings.searchablePdf) }
    var protect by remember { mutableStateOf(startProtected) }
    var password by remember { mutableStateOf("") }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(exporting) { if (started && exporting == null) onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Text(stringResource(if (protect) R.string.protect else R.string.share_save), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val n = if (book) 3 else 2
                SegmentedButton(selected = pdf, onClick = { format = ExportFormat.Pdf }, shape = SegmentedButtonDefaults.itemShape(0, n)) { Text("PDF") }
                SegmentedButton(selected = format == ExportFormat.Jpg, onClick = { format = ExportFormat.Jpg; protect = false }, shape = SegmentedButtonDefaults.itemShape(1, n)) {
                    Text(pluralStringResource(R.plurals.jpg_files, d.pages.size, d.pages.size))
                }
                if (book) SegmentedButton(selected = format == ExportFormat.Zip, onClick = { format = ExportFormat.Zip; protect = false }, shape = SegmentedButtonDefaults.itemShape(2, n)) {
                    Text(stringResource(R.string.zip_of_pages))
                }
            }
            if (pdf) {
                Spacer(Modifier.height(8.dp))
                val hasText = d.ocr == OcrState.Done
                SwitchRow(stringResource(R.string.searchable_pdf),
                    stringResource(if (hasText) R.string.searchable_pdf_body else R.string.searchable_pdf_wait), searchable && hasText, enabled = hasText) { searchable = it }
                SwitchRow(stringResource(R.string.password_protect), stringResource(R.string.password_protect_body), protect) { protect = it }
                if (protect) OutlinedTextField(
                    value = password, onValueChange = { password = it }, singleLine = true,
                    label = { Text(stringResource(R.string.password)) }, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password),
                    supportingText = { Text(stringResource(R.string.password_note)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(16.dp))
            val ex = exporting
            if (ex != null) {
                Text(if (ex.second > 0) stringResource(R.string.making_page, ex.first, ex.second) else stringResource(R.string.making_file))
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { if (ex.second > 0) ex.first / ex.second.toFloat() else 0f }, modifier = Modifier.fillMaxWidth())
            } else {
                val ready = !protect || password.length >= 4
                val text = searchable && d.ocr == OcrState.Done
                val pw = if (protect && pdf) password else null
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (Output.canSaveToDownloads) Button(
                        onClick = { started = true; vm.export(d.id, vault, format, ExportTarget.Downloads, text, pw) },
                        enabled = ready, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) { Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.save_downloads)) }
                    FilledTonalButton(
                        onClick = { started = true; vm.export(d.id, vault, format, ExportTarget.Share, text, pw) },
                        enabled = ready, modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.share)) }
                }
                if (pdf) TextButton(
                    onClick = { onDismiss(); actions.saveAs(d.id, vault, text, pw, Output.safeName(d.name) + ".pdf") },
                    enabled = ready, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(stringResource(R.string.save_as)) }
                if (protect && !ready) Text(stringResource(R.string.password_short), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun SwitchRow(title: String, body: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            body?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
