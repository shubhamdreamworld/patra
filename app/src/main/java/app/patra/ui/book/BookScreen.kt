package app.patra.ui.book

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.patra.R
import app.patra.Services
import app.patra.core.book.Books
import app.patra.core.book.ColorMode
import app.patra.core.book.Flag
import app.patra.data.BookLayout
import app.patra.data.BookMeta
import app.patra.data.Doc
import app.patra.data.PageRef
import app.patra.data.SheetState
import app.patra.ui.Actions
import app.patra.ui.AppViewModel
import app.patra.ui.ConfirmDialog
import app.patra.ui.EmptyState
import app.patra.ui.ExportSheet
import app.patra.ui.Route
import app.patra.ui.SwitchRow
import app.patra.ui.TextInputDialog
import app.patra.ui.rememberPage
import app.patra.work.BookWorker
import app.patra.work.K_DONE
import app.patra.work.K_TOTAL
import app.patra.work.TAG_BOOK
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** The review grid of a book: every page, red badges on doubtful ones, drag to reorder. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookScreen(vm: AppViewModel, actions: Actions, snack: SnackbarHostState, id: String, vault: Boolean) {
    val context = LocalContext.current
    val store = Services.store(vault)
    val changes by Services.changes.collectAsState()
    var doc by remember { mutableStateOf<Doc?>(null) }
    var meta by remember { mutableStateOf<BookMeta?>(null) }
    val pages = remember { mutableStateListOf<PageRef>() }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(id, changes) {
        val (d, m) = withContext(Dispatchers.IO) { store.load(id) to Books.meta(store, id) }
        doc = d; meta = m
        if (!dragging && d != null) { pages.clear(); pages.addAll(d.pages) }
    }
    val progress by remember(id) {
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow("book-$id").map { infos ->
            infos.firstOrNull { it.state == WorkInfo.State.RUNNING }?.let { it.progress.getInt(K_DONE, 0) to it.progress.getInt(K_TOTAL, 0) }
        }
    }.collectAsState(null)
    val d = doc ?: return
    val m = meta ?: return
    var menu by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<PageRef?>(null) }
    var export by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(300)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            withContext(Dispatchers.IO) {
                uris.forEach { u -> context.contentResolver.openInputStream(u)?.use { Books.addPhoto(store, id, it.readBytes()) } }
            }
            BookWorker.enqueue(context, id, vault); Services.changed()
        }
    }
    val waiting = m.sheets.filter { it.state == SheetState.Waiting }
    val failed = m.sheets.count { it.state == SheetState.Failed }
    val medianAspect = remember(pages.toList()) {
        pages.map { it.shownH.toDouble() / it.shownW }.sorted().let { if (it.isEmpty()) 1.4 else it[it.size / 2] }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = {
                    Column {
                        Text(m.title.ifBlank { d.name }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(pluralStringResource(R.plurals.pages, pages.size, pages.size) + (if (m.author.isNotBlank()) " · ${m.author}" else ""),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                },
                actions = {
                    IconButton(onClick = { export = true }, enabled = pages.isNotEmpty()) { Icon(Icons.Default.Share, stringResource(R.string.share_save)) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.more)) }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.add_from_gallery)) }, leadingIcon = { Icon(Icons.Default.Image, null) },
                                onClick = { menu = false; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                            DropdownMenuItem(text = { Text(stringResource(R.string.book_settings)) }, leadingIcon = { Icon(Icons.Default.Tune, null) },
                                onClick = { menu = false; settings = true })
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text(stringResource(R.string.delete_book)) }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                                onClick = { menu = false; confirmDelete = true })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { vm.open(Route.BookCapture(id, vault)) },
                icon = { Icon(Icons.Default.CameraAlt, null) }, text = { Text(stringResource(R.string.capture_pages)) },
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (waiting.isNotEmpty() || progress != null) {
                val p = progress
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Text(stringResource(R.string.book_processing, waiting.size), style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(
                        progress = { if (p != null && p.second > 0) p.first / p.second.toFloat() else 0f },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
            if (failed > 0) Text(pluralStringResource(R.plurals.book_failed, failed, failed), color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
            if (pages.isEmpty() && waiting.isEmpty()) {
                EmptyState(Icons.Default.CameraAlt, stringResource(R.string.book_empty_title), stringResource(R.string.book_empty_body))
            } else {
                Text(stringResource(R.string.book_grid_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                PageGrid(store, id, pages, m, medianAspect, waiting.size,
                    onDragState = { dragging = it },
                    onMoved = { vm.bookSetPages(id, vault, pages.toList()) },
                    onOpen = { selected = it })
            }
        }
    }

    selected?.let { p ->
        PageSheet(vm, actions, id, vault, p, pages.indexOf(p), m, medianAspect, onDismiss = { selected = null }, onPages = { list ->
            vm.bookSetPages(id, vault, list)
        }, pages = pages.toList())
    }
    if (export) ExportSheet(vm, actions, d, vault, false, onDismiss = { export = false }, book = true)
    if (settings) BookSettingsDialog(m, onDismiss = { settings = false }) { nm -> settings = false; vm.bookSettings(id, vault, m, nm) }
    if (confirmDelete) ConfirmDialog(stringResource(R.string.delete_book), stringResource(R.string.delete_docs_body), stringResource(R.string.delete),
        onDismiss = { confirmDelete = false }) { if (vault) vm.deleteVault(id) else vm.delete(listOf(id)) }
}

/** Grid with long-press-and-drag reordering. */
@Composable
private fun PageGrid(
    store: app.patra.data.DocStore, id: String, pages: MutableList<PageRef>, meta: BookMeta, medianAspect: Double, waiting: Int,
    onDragState: (Boolean) -> Unit, onMoved: () -> Unit, onOpen: (PageRef) -> Unit,
) {
    val state = rememberLazyGridState()
    var dragKey by remember { mutableStateOf<String?>(null) }
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp), state = state,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize().pointerInput(Unit) {
            detectDragGesturesAfterLongPress(
                onDragStart = { off ->
                    state.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                        off.x >= item.offset.x && off.x <= item.offset.x + item.size.width && off.y >= item.offset.y && off.y <= item.offset.y + item.size.height
                    }?.let { item -> (item.key as? String)?.let { dragKey = it; dragDelta = Offset.Zero; onDragState(true) } }
                },
                onDrag = { change, amount ->
                    val key = dragKey ?: return@detectDragGesturesAfterLongPress
                    change.consume()
                    dragDelta += amount
                    val info = state.layoutInfo.visibleItemsInfo
                    val cur = info.firstOrNull { it.key == key } ?: return@detectDragGesturesAfterLongPress
                    val cx = cur.offset.x + cur.size.width / 2 + dragDelta.x
                    val cy = cur.offset.y + cur.size.height / 2 + dragDelta.y
                    val target = info.firstOrNull { it.key != key && it.key is String && cx >= it.offset.x && cx <= it.offset.x + it.size.width && cy >= it.offset.y && cy <= it.offset.y + it.size.height }
                    if (target != null) {
                        val from = pages.indexOfFirst { it.file == key }; val to = pages.indexOfFirst { it.file == target.key }
                        if (from >= 0 && to >= 0) {
                            pages.add(to, pages.removeAt(from))
                            dragDelta += Offset((cur.offset.x - target.offset.x).toFloat(), (cur.offset.y - target.offset.y).toFloat())
                        }
                    }
                },
                onDragEnd = { if (dragKey != null) onMoved(); dragKey = null; dragDelta = Offset.Zero; onDragState(false) },
                onDragCancel = { dragKey = null; dragDelta = Offset.Zero; onDragState(false) },
            )
        },
    ) {
        itemsIndexed(pages, key = { _, p -> p.file }) { i, p ->
            val sheet = meta.sheetOf(p.file)
            val flags = sheet?.flags.orEmpty().toMutableSet()
            if (abs(p.shownH.toDouble() / p.shownW - medianAspect) / medianAspect > 0.15) flags += Flag.OddSize.name
            val chapter = meta.chapters[p.file]
            val isDragged = p.file == dragKey
            val label = stringResource(R.string.page_n, i + 1) + (chapter?.let { ", $it" } ?: "") +
                (if (flags.isNotEmpty()) ", " + stringResource(R.string.check_page) else "")
            val moveEarlier = stringResource(R.string.move_earlier); val moveLater = stringResource(R.string.move_later)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .then(if (isDragged) Modifier.zIndex(1f).graphicsLayer { translationX = dragDelta.x; translationY = dragDelta.y; scaleX = 1.06f; scaleY = 1.06f }
                        else Modifier.animateItem())
                    .semantics {
                        contentDescription = label
                        customActions = listOf(
                            CustomAccessibilityAction(moveEarlier) { if (i > 0) { pages.add(i - 1, pages.removeAt(i)); onMoved() }; true },
                            CustomAccessibilityAction(moveLater) { if (i < pages.size - 1) { pages.add(i + 1, pages.removeAt(i)); onMoved() }; true },
                        )
                    }
                    .pointerInput(p.file) { detectTapGestures(onTap = { onOpen(p) }) },
            ) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(0.72f).clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .then(if (flags.isNotEmpty()) Modifier.border(2.dp, MaterialTheme.colorScheme.error, MaterialTheme.shapes.small) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    val img = rememberPage(store, id, p, 320)
                    if (img != null) Image(img, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp))
                    if (flags.isNotEmpty()) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(14.dp).background(MaterialTheme.colorScheme.error, CircleShape))
                    if (i == 0) Badge(stringResource(R.string.cover), Modifier.align(Alignment.BottomStart))
                    chapter?.let { Badge(it, Modifier.align(Alignment.TopStart)) }
                }
                Text("${i + 1}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp))
            }
        }
        items(waiting) {
            Box(Modifier.fillMaxWidth().aspectRatio(0.72f).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) }
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier) {
    Surface(modifier.padding(4.dp), shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primary) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
    }
}

/** Everything about one page. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PageSheet(
    vm: AppViewModel, actions: Actions, id: String, vault: Boolean, p: PageRef, index: Int, meta: BookMeta, medianAspect: Double,
    onDismiss: () -> Unit, onPages: (List<PageRef>) -> Unit, pages: List<PageRef>,
) {
    val store = Services.store(vault)
    val sheet = meta.sheetOf(p.file)
    var chapterDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Text(stringResource(R.string.page_n, index + 1), style = MaterialTheme.typography.titleLarge)
            val flags = sheet?.flags.orEmpty().toMutableSet()
            if (abs(p.shownH.toDouble() / p.shownW - medianAspect) / medianAspect > 0.15) flags += Flag.OddSize.name
            flags.forEach { f ->
                Text("• " + stringResource(when (f) {
                    Flag.Blurry.name -> R.string.flag_blurry
                    Flag.Skewed.name -> R.string.flag_skewed
                    Flag.NoPage.name -> R.string.flag_no_page
                    else -> R.string.flag_size
                }), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(260.dp).clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center) {
                rememberPage(store, id, p, 1000)?.let { Image(it, stringResource(R.string.page_n, index + 1), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(6.dp)) }
            }
            Spacer(Modifier.height(12.dp))
            if (sheet != null) {
                Text(stringResource(R.string.colour), style = MaterialTheme.typography.labelLarge)
                val mode = sheet.mode ?: meta.mode
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    ColorMode.entries.forEachIndexed { i, cm ->
                        SegmentedButton(selected = mode == cm, onClick = { vm.bookRedo(id, vault, sheet.id) { it.copy(mode = cm) }; onDismiss() },
                            shape = SegmentedButtonDefaults.itemShape(i, ColorMode.entries.size)) { Text(stringResource(modeLabel(cm))) }
                    }
                }
                SwitchRow(stringResource(R.string.flatten_curve), stringResource(R.string.flatten_curve_body), sheet.flatten) { on ->
                    vm.bookRedo(id, vault, sheet.id) { it.copy(flatten = on) }; onDismiss()
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Action(Icons.AutoMirrored.Filled.RotateLeft, R.string.rotate_left) {
                    onPages(pages.map { if (it.file == p.file) it.copy(rot = (it.rot + 270) % 360) else it }); onDismiss()
                }
                Action(Icons.AutoMirrored.Filled.RotateRight, R.string.rotate_right) {
                    onPages(pages.map { if (it.file == p.file) it.copy(rot = (it.rot + 90) % 360) else it }); onDismiss()
                }
                if (sheet != null) Action(Icons.Default.VerticalSplit, R.string.adjust_spine) { onDismiss(); vm.open(Route.Spine(id, vault, sheet.id)) }
                if (sheet != null) Action(Icons.Default.CameraAlt, R.string.reshoot) { onDismiss(); vm.open(Route.BookCapture(id, vault, replaceSheet = sheet.id)) }
                Action(Icons.Default.AddAPhoto, R.string.insert_before) { onDismiss(); vm.open(Route.BookCapture(id, vault, insertBefore = p.file)) }
                if (index != 0) Action(Icons.Default.Star, R.string.set_cover) {
                    onPages(listOf(p) + pages.filter { it.file != p.file }); onDismiss()
                }
                Action(Icons.Default.Bookmark, if (meta.chapters[p.file] != null) R.string.edit_chapter else R.string.chapter_here) { chapterDialog = true }
                Action(Icons.Default.Delete, R.string.delete_page) { confirmDelete = true }
            }
        }
    }
    if (chapterDialog) TextInputDialog(stringResource(R.string.chapter_here), meta.chapters[p.file] ?: "", stringResource(R.string.save),
        onDismiss = { chapterDialog = false }, onConfirm = { name -> chapterDialog = false; vm.bookChapter(id, vault, p.file, name); onDismiss() },
        label = stringResource(R.string.chapter_name))
    if (confirmDelete) ConfirmDialog(stringResource(R.string.delete_page), stringResource(R.string.delete_page_body), stringResource(R.string.delete),
        onDismiss = { confirmDelete = false }) { vm.bookDeletePages(id, vault, setOf(p.file)); onDismiss() }
}

@Composable
private fun Action(icon: ImageVector, label: Int, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(stringResource(label)) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) },
        modifier = Modifier.heightIn(min = 48.dp))
}

fun modeLabel(m: ColorMode) = when (m) { ColorMode.Color -> R.string.mode_color; ColorMode.Grey -> R.string.mode_grey; ColorMode.BW -> R.string.mode_bw }

@Composable
fun BookSettingsDialog(m: BookMeta, onDismiss: () -> Unit, onSave: (BookMeta) -> Unit) {
    var title by remember { mutableStateOf(m.title) }
    var author by remember { mutableStateOf(m.author) }
    var layout by remember { mutableStateOf(m.layout) }
    var mode by remember { mutableStateOf(m.mode) }
    var rtl by remember { mutableStateOf(m.rtl) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.book_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                BookFields(title, { title = it }, author, { author = it }, layout, { layout = it }, mode, { mode = it }, rtl, { rtl = it })
                Text(stringResource(R.string.book_settings_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onSave(m.copy(title = title.trim(), author = author.trim(), layout = layout, mode = mode, rtl = rtl)) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Title, author, layout, colour, right-to-left: shared by "New book" and book settings. */
@Composable
fun BookFields(
    title: String, onTitle: (String) -> Unit, author: String, onAuthor: (String) -> Unit,
    layout: BookLayout, onLayout: (BookLayout) -> Unit, mode: ColorMode, onMode: (ColorMode) -> Unit, rtl: Boolean, onRtl: (Boolean) -> Unit,
) {
    androidx.compose.material3.OutlinedTextField(title, onTitle, label = { Text(stringResource(R.string.book_title)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    androidx.compose.material3.OutlinedTextField(author, onAuthor, label = { Text(stringResource(R.string.book_author)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(12.dp))
    Text(stringResource(R.string.book_layout), style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        BookLayout.entries.forEachIndexed { i, l ->
            SegmentedButton(selected = layout == l, onClick = { onLayout(l) }, shape = SegmentedButtonDefaults.itemShape(i, BookLayout.entries.size)) {
                Text(stringResource(when (l) { BookLayout.Auto -> R.string.layout_auto; BookLayout.Single -> R.string.layout_single; BookLayout.Spread -> R.string.layout_spread }))
            }
        }
    }
    Text(stringResource(R.string.colour), style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        ColorMode.entries.forEachIndexed { i, cm ->
            SegmentedButton(selected = mode == cm, onClick = { onMode(cm) }, shape = SegmentedButtonDefaults.itemShape(i, ColorMode.entries.size)) {
                Text(stringResource(modeLabel(cm)))
            }
        }
    }
    SwitchRow(stringResource(R.string.rtl), stringResource(R.string.rtl_body), rtl) { onRtl(it) }
}

