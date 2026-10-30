package app.patra.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.automirrored.filled.TextSnippet
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.ui.platform.LocalContext
import app.patra.core.Docs
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.patra.R
import app.patra.data.Doc
import app.patra.data.DocKind
import app.patra.data.DocStore
import app.patra.data.OcrState
import app.patra.data.SortOrder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(vm: AppViewModel, actions: Actions, snack: SnackbarHostState) {
    val tab by vm.tab.collectAsState()
    val selection = remember { mutableStateListOf<String>() }
    var picker by remember { mutableStateOf<PickPurpose?>(null) }
    var splitFor by remember { mutableStateOf<Doc?>(null) }
    var compressFor by remember { mutableStateOf<Doc?>(null) }

    androidx.activity.compose.BackHandler(enabled = selection.isNotEmpty()) { selection.clear() }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                HomeTab.entries.forEach { t ->
                    val (icon, label) = when (t) {
                        HomeTab.Documents -> Icons.Outlined.Folder to R.string.tab_documents
                        HomeTab.Tools -> Icons.Outlined.Handyman to R.string.tab_tools
                        HomeTab.Vault -> Icons.Outlined.Lock to R.string.tab_vault
                    }
                    NavigationBarItem(selected = tab == t, onClick = { selection.clear(); vm.tab.value = t },
                        icon = { Icon(icon, contentDescription = null) }, label = { Text(stringResource(label)) })
                }
            }
        },
        floatingActionButton = {
            if (tab == HomeTab.Documents && selection.isEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { actions.scan(DocKind.Scan, null, false) },
                    icon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                    text = { Text(stringResource(R.string.scan)) },
                    containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                HomeTab.Documents -> DocumentsTab(vm, actions, selection)
                HomeTab.Tools -> ToolsTab(vm, actions) { picker = it }
                HomeTab.Vault -> VaultTab(vm, actions) { picker = PickPurpose.Vault }
            }
        }
    }

    picker?.let { purpose ->
        DocPickerDialog(vm, purpose, onDismiss = { picker = null }) { ids ->
            picker = null
            val first = ids.first()
            when (purpose) {
                PickPurpose.Merge -> vm.merge(ids)
                PickPurpose.Split -> splitFor = vm.allDocs.value.firstOrNull { it.id == first }
                PickPurpose.Compress -> compressFor = vm.allDocs.value.firstOrNull { it.id == first }
                PickPurpose.Protect -> vm.open(Route.Document(first, false, DocSheet.Protect))
                PickPurpose.Sign -> vm.openSign(first, false, 0)
                PickPurpose.Vault -> vm.toVault(ids)
            }
        }
    }
    val newBook by vm.newBookDialog.collectAsState()
    if (newBook) app.patra.ui.book.NewBookDialog(Docs.newName(LocalContext.current, DocKind.Book), onDismiss = { vm.newBookDialog.value = false }) { t, a, l, m, r ->
        vm.newBookDialog.value = false; vm.newBook(t, a, l, m, r)
    }
    splitFor?.let { d -> SplitDialog(d, onDismiss = { splitFor = null }) { cuts -> splitFor = null; vm.split(d.id, false, cuts) } }
    compressFor?.let { d -> CompressDialog(d, onDismiss = { compressFor = null }) { lvl -> compressFor = null; vm.compress(d.id, false, lvl) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DocumentsTab(vm: AppViewModel, actions: Actions, selection: MutableList<String>) {
    val docs by vm.docs.collectAsState()
    val all by vm.allDocs.collectAsState()
    val loaded by vm.loaded.collectAsState()
    val settings by vm.settings.collectAsState()
    val query by vm.query.collectAsState()
    val progress by vm.ocrProgress.collectAsState()
    var sortMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        if (selection.isEmpty()) {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    IconButton(onClick = { vm.updateSettings { it.copy(grid = !it.grid) } }) {
                        Icon(if (settings.grid) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = stringResource(if (settings.grid) R.string.view_list else R.string.view_grid))
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.sort)) }
                        DropdownMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                            SortOrder.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(sortLabel(s))) },
                                    leadingIcon = { RadioButton(selected = settings.sort == s, onClick = null) },
                                    onClick = { sortMenu = false; vm.updateSettings { it.copy(sort = s) } },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { vm.open(Route.Settings) }) { Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        } else {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { selection.clear() }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.clear_selection)) } },
                title = { Text(stringResource(R.string.n_selected, selection.size)) },
                actions = {
                    if (selection.size >= 2) IconButton(onClick = { vm.merge(selection.toList()); selection.clear() }) {
                        Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = stringResource(R.string.merge))
                    }
                    IconButton(onClick = { vm.toVault(selection.toList()); selection.clear() }) {
                        Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.move_to_vault))
                    }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            )
        }

        if (all.isNotEmpty() || query.isNotEmpty()) {
            SearchField(query, onChange = { vm.query.value = it })
        }
        QuickActions(vm, actions)

        when {
            !loaded -> {}
            all.isEmpty() -> EmptyState(Icons.Default.DocumentScanner, stringResource(R.string.empty_title), stringResource(R.string.empty_body)) {
                Button(onClick = { actions.scan(DocKind.Scan, null, false) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Default.DocumentScanner, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.scan_first))
                }
            }
            docs.isEmpty() -> EmptyState(Icons.Default.Search, stringResource(R.string.no_results), stringResource(R.string.no_results_body, query))
            else -> DocGrid(vm.store(false), docs, settings.grid, selection.toSet(), progress, foundInText = remember(docs, query) { docs.filter { d -> vm.textMatch(d.id) && !d.name.contains(query.trim(), ignoreCase = true) }.map { it.id }.toSet() },
                onClick = { d ->
                    if (selection.isNotEmpty()) { if (d.id in selection) selection.remove(d.id) else selection.add(d.id) }
                    else vm.openDoc(d, false)
                },
                onLongClick = { d -> if (d.id !in selection) selection.add(d.id) })
        }
    }
    if (confirmDelete) {
        val n = selection.size
        ConfirmDialog(
            title = pluralStringResource(R.plurals.delete_docs_title, n, n), text = stringResource(R.string.delete_docs_body),
            confirm = stringResource(R.string.delete), onDismiss = { confirmDelete = false },
        ) { vm.delete(selection.toList()); selection.clear() }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    TextField(
        value = query, onValueChange = onChange, singleLine = true,
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) { { IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Close, stringResource(R.string.clear_search)) } } } else null,
        shape = CircleShape,
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).semantics { contentDescription = "search" },
    )
}

@Composable
private fun QuickActions(vm: AppViewModel, actions: Actions) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { QuickChip(Icons.AutoMirrored.Filled.MenuBook, R.string.scan_book) { vm.newBookDialog.value = true } }
        item { QuickChip(Icons.Default.Badge, R.string.id_card) { actions.scan(DocKind.IdCard, null, false) } }
        item { QuickChip(Icons.Default.Image, R.string.import_photos) { actions.pickImages() } }
        item { QuickChip(Icons.Default.PictureAsPdf, R.string.import_pdf) { actions.pickPdf() } }
    }
}

@Composable
private fun QuickChip(icon: ImageVector, label: Int, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text(stringResource(label)) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) },
        modifier = Modifier.heightIn(min = 48.dp), shape = CircleShape,
        colors = AssistChipDefaults.assistChipColors(leadingIconContentColor = MaterialTheme.colorScheme.primary))
}

fun sortLabel(s: SortOrder) = when (s) {
    SortOrder.Newest -> R.string.sort_newest
    SortOrder.Oldest -> R.string.sort_oldest
    SortOrder.NameAz -> R.string.sort_name_az
    SortOrder.NameZa -> R.string.sort_name_za
    SortOrder.Largest -> R.string.sort_largest
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DocGrid(
    store: DocStore, docs: List<Doc>, grid: Boolean, selected: Set<String>, progress: Map<String, Pair<Int, Int>>,
    foundInText: Set<String>, onClick: (Doc) -> Unit, onLongClick: (Doc) -> Unit,
) {
    LazyVerticalGrid(
        columns = if (grid) GridCells.Adaptive(152.dp) else GridCells.Fixed(1),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(docs, key = { it.id }) { d ->
            val isSel = d.id in selected
            val pages = pluralStringResource(R.plurals.pages, d.pages.size, d.pages.size)
            val p = progress[d.id]
            val status = when {
                p != null -> if (p.second > 0) stringResource(R.string.reading_text_n, p.first, p.second) else stringResource(R.string.reading_text)
                d.id in foundInText -> stringResource(R.string.found_in_text)
                else -> null
            }
            val desc = listOfNotNull(d.name, pages, AppViewModel.sizeText(d.bytes), status).joinToString(", ")
            Card(
                modifier = Modifier.fillMaxWidth()
                    .semantics(mergeDescendants = true) { contentDescription = desc; this.selected = isSel }
                    .clip(MaterialTheme.shapes.medium)
                    .combinedClickable(onClick = { onClick(d) }, onLongClick = { onLongClick(d) })
                    .then(if (isSel) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium) else Modifier),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                if (grid) Column {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.78f).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Thumb(store, d, Modifier.fillMaxSize())
                        if (isSel) SelectedMark(Modifier.align(Alignment.TopEnd).padding(8.dp))
                        KindBadge(d, Modifier.align(Alignment.BottomStart).padding(8.dp))
                    }
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        Text("$pages · ${AppViewModel.sizeText(d.bytes)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        status?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                    }
                } else Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp, 72.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                        Thumb(store, d, Modifier.fillMaxSize())
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(d.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$pages · ${AppViewModel.sizeText(d.bytes)} · ${formatDate(d.modified)}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        status?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                    }
                    if (isSel) SelectedMark(Modifier)
                }
            }
        }
    }
}

@Composable
private fun Thumb(store: DocStore, d: Doc, modifier: Modifier) {
    val img = rememberThumb(store, d)
    if (img != null) Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
    else Box(modifier, contentAlignment = Alignment.Center) { Icon(Icons.Default.Description, null, tint = MaterialTheme.colorScheme.outline) }
}

@Composable
private fun SelectedMark(modifier: Modifier) {
    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary,
        modifier = modifier.size(28.dp).background(MaterialTheme.colorScheme.surface, CircleShape))
}

@Composable
private fun KindBadge(d: Doc, modifier: Modifier) {
    val label = when {
        d.kind == DocKind.IdCard -> R.string.id_card
        d.kind == DocKind.Book -> R.string.kind_book
        d.ocr == OcrState.Done -> R.string.badge_text
        else -> return
    }
    Surface(modifier, shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

// ---------------- Tools ----------------

private class Tool(val icon: ImageVector, val title: Int, val body: Int, val run: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolsTab(vm: AppViewModel, actions: Actions, pick: (PickPurpose) -> Unit) {
    val tools = listOf(
        Tool(Icons.Default.DocumentScanner, R.string.tool_scan, R.string.tool_scan_body) { actions.scan(DocKind.Scan, null, false) },
        Tool(Icons.AutoMirrored.Filled.MenuBook, R.string.scan_book, R.string.tool_book_body) { vm.newBookDialog.value = true },
        Tool(Icons.Default.Badge, R.string.id_card, R.string.tool_id_body) { actions.scan(DocKind.IdCard, null, false) },
        Tool(Icons.AutoMirrored.Filled.TextSnippet, R.string.tool_ocr, R.string.tool_ocr_body) { vm.textNext = true; actions.scan(DocKind.Scan, null, false) },
        Tool(Icons.AutoMirrored.Filled.MergeType, R.string.merge, R.string.tool_merge_body) { pick(PickPurpose.Merge) },
        Tool(Icons.AutoMirrored.Filled.CallSplit, R.string.split, R.string.tool_split_body) { pick(PickPurpose.Split) },
        Tool(Icons.Default.Compress, R.string.compress, R.string.tool_compress_body) { pick(PickPurpose.Compress) },
        Tool(Icons.Default.Password, R.string.protect, R.string.tool_protect_body) { pick(PickPurpose.Protect) },
        Tool(Icons.Default.Draw, R.string.sign, R.string.tool_sign_body) { pick(PickPurpose.Sign) },
        Tool(Icons.Default.ViewAgenda, R.string.edit_pages, R.string.tool_pages_body) { vm.pickForPages.value = true },
        Tool(Icons.Default.Image, R.string.import_photos, R.string.tool_import_photos_body) { actions.pickImages() },
        Tool(Icons.Default.PictureAsPdf, R.string.import_pdf, R.string.tool_import_pdf_body) { actions.pickPdf() },
    )
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.tab_tools), style = MaterialTheme.typography.headlineSmall) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
        LazyVerticalGrid(
            columns = GridCells.Adaptive(148.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(tools) { t ->
                Card(
                    onClick = t.run,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 132.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                            Icon(t.icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(t.title), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(2.dp))
                        Text(stringResource(t.body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.privacy_line), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp))
            }
        }
    }
    val pickPages by vm.pickForPages.collectAsState()
    if (pickPages) DocPickerDialog(vm, PickPurpose.Split, onDismiss = { vm.pickForPages.value = false }, title = R.string.edit_pages) { ids ->
        vm.pickForPages.value = false
        vm.open(Route.Pages(ids.first(), false))
    }
}

// ---------------- Vault ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultTab(vm: AppViewModel, actions: Actions, addFromLibrary: () -> Unit) {
    val open by vm.vaultOpen.collectAsState()
    val docs by vm.vaultDocs.collectAsState()
    val progress by vm.ocrProgress.collectAsState()
    val keyLost by vm.vaultKeyLost.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }
    if (confirmReset) ConfirmDialog(stringResource(R.string.vault_reset_title), stringResource(R.string.vault_reset_body), stringResource(R.string.vault_reset),
        onDismiss = { confirmReset = false }) { confirmReset = false; vm.resetVault() }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.tab_vault), style = MaterialTheme.typography.headlineSmall) },
            actions = {
                if (open) IconButton(onClick = { vm.lockVault() }) { Icon(Icons.Default.Lock, contentDescription = stringResource(R.string.lock_vault)) }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
        if (keyLost) {
            // Android deleted the Keystore key (screen lock removed): the files are unreadable for good.
            EmptyState(Icons.Default.Lock, stringResource(R.string.vault_key_lost_title), stringResource(R.string.vault_key_lost_body)) {
                OutlinedButton(onClick = { confirmReset = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.vault_reset))
                }
            }
        } else if (!open) {
            EmptyState(Icons.Default.Fingerprint, stringResource(R.string.vault_locked_title), stringResource(R.string.vault_locked_body)) {
                Button(onClick = actions.unlockVault, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Default.LockOpen, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.unlock))
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = addFromLibrary, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.vault_add)) }
                OutlinedButton(onClick = { actions.scan(DocKind.Scan, null, true) }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Default.DocumentScanner, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.vault_scan))
                }
            }
            if (docs.isEmpty()) EmptyState(Icons.Outlined.Lock, stringResource(R.string.vault_empty_title), stringResource(R.string.vault_empty_body))
            else DocGrid(vm.store(true), docs, true, emptySet(), progress, foundInText = emptySet(),
                onClick = { vm.openDoc(it, true) }, onLongClick = { vm.openDoc(it, true) })
        }
    }
}

// ---------------- Pickers and dialogs ----------------

@Composable
fun DocPickerDialog(vm: AppViewModel, purpose: PickPurpose, onDismiss: () -> Unit, title: Int? = null, onPicked: (List<String>) -> Unit) {
    val docs by vm.docs.collectAsState()
    val multi = purpose == PickPurpose.Merge || purpose == PickPurpose.Vault
    val chosen = remember { mutableStateListOf<String>() }
    val min = if (purpose == PickPurpose.Merge) 2 else 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title ?: when (purpose) {
            PickPurpose.Merge -> R.string.pick_merge
            PickPurpose.Vault -> R.string.pick_vault
            else -> R.string.pick_one
        })) },
        text = {
            if (docs.isEmpty()) Text(stringResource(R.string.empty_body))
            else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(docs, key = { it.id }) { d ->
                    val on = d.id in chosen
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.small).clickable {
                            if (multi) { if (on) chosen.remove(d.id) else chosen.add(d.id) } else { chosen.clear(); chosen.add(d.id) }
                        }.padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (multi) Checkbox(checked = on, onCheckedChange = null) else RadioButton(selected = on, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(pluralStringResource(R.plurals.pages, d.pages.size, d.pages.size), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (multi && on) Text("${chosen.indexOf(d.id) + 1}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPicked(chosen.toList()) }, enabled = chosen.size >= min) { Text(stringResource(R.string.next)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun SplitDialog(d: Doc, onDismiss: () -> Unit, onSplit: (List<Int>) -> Unit) {
    var every by remember { mutableStateOf(true) }
    var at by remember { mutableStateOf((d.pages.size / 2).coerceAtLeast(1).toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.split)) },
        text = {
            if (d.pages.size < 2) Text(stringResource(R.string.split_need_two))
            else Column {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { every = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(every, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.split_every))
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { every = false }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(!every, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.split_after, at.toInt()))
                }
                if (!every && d.pages.size > 2) androidx.compose.material3.Slider(value = at, onValueChange = { at = it }, valueRange = 1f..(d.pages.size - 1).toFloat(),
                    steps = (d.pages.size - 3).coerceAtLeast(0), modifier = Modifier.padding(horizontal = 8.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = d.pages.size >= 2, onClick = {
                onSplit(if (every) (1 until d.pages.size).toList() else listOf(at.toInt()))
            }) { Text(stringResource(R.string.split)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun CompressDialog(d: Doc, onDismiss: () -> Unit, onPick: (app.patra.core.Docs.Compression) -> Unit) {
    var level by remember { mutableStateOf(app.patra.core.Docs.Compression.Medium) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.compress)) },
        text = {
            Column {
                Text(stringResource(R.string.compress_now, AppViewModel.sizeText(d.bytes)), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                app.patra.core.Docs.Compression.entries.forEach { l ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { level = l }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(level == l, null); Spacer(Modifier.width(8.dp))
                        Column {
                            Text(stringResource(when (l) {
                                app.patra.core.Docs.Compression.Small -> R.string.compress_small
                                app.patra.core.Docs.Compression.Medium -> R.string.compress_medium
                                app.patra.core.Docs.Compression.High -> R.string.compress_high
                            }))
                            Text(stringResource(when (l) {
                                app.patra.core.Docs.Compression.Small -> R.string.compress_small_body
                                app.patra.core.Docs.Compression.Medium -> R.string.compress_medium_body
                                app.patra.core.Docs.Compression.High -> R.string.compress_high_body
                            }), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text(stringResource(R.string.compress_copy_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onPick(level) }) { Text(stringResource(R.string.compress)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
