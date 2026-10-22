package app.patra.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.patra.R
import app.patra.data.PageRef

/** Reorder, turn and remove pages. Nothing changes until "Save". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PagesScreen(vm: AppViewModel, snack: SnackbarHostState, id: String, vault: Boolean) {
    val pages = remember { mutableStateListOf<PageRef>() }
    val selected = remember { mutableStateListOf<String>() }
    var loaded by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf<List<PageRef>>(emptyList()) }
    var askDiscard by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        vm.load(id, vault)?.let { pages.clear(); pages.addAll(it.pages); original = it.pages }
        loaded = true
    }
    val dirty = loaded && pages.toList() != original
    BackHandler(enabled = dirty) { askDiscard = true }
    val store = vm.store(vault)

    fun rotate(by: Int) {
        for (i in pages.indices) if (pages[i].file in selected) pages[i] = pages[i].copy(rot = ((pages[i].rot + by) % 360 + 360) % 360)
    }
    fun move(dir: Int) {
        val idx = pages.indices.filter { pages[it].file in selected }
        val order = if (dir < 0) idx else idx.reversed()
        for (i in order) {
            val j = i + dir
            if (j !in pages.indices || pages[j].file in selected) continue
            val t = pages[i]; pages[i] = pages[j]; pages[j] = t
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { if (dirty) askDiscard = true else vm.back() }) { Icon(Icons.Default.Close, stringResource(R.string.close)) } },
                title = { Text(if (selected.isEmpty()) stringResource(R.string.edit_pages) else stringResource(R.string.n_selected, selected.size)) },
                actions = {
                    IconButton(onClick = { if (selected.size == pages.size) selected.clear() else { selected.clear(); selected.addAll(pages.map { it.file }) } }) {
                        Icon(Icons.Default.SelectAll, stringResource(R.string.select_all))
                    }
                    Button(onClick = { vm.setPages(id, vault, pages.toList()); vm.back() }, enabled = dirty && pages.isNotEmpty(),
                        modifier = Modifier.padding(end = 8.dp).heightIn(min = 40.dp)) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Text(" " + stringResource(R.string.save))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            BottomAppBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                val on = selected.isNotEmpty()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconButton(onClick = { move(-1) }, enabled = on) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.move_earlier)) }
                    IconButton(onClick = { move(1) }, enabled = on) { Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.move_later)) }
                    IconButton(onClick = { rotate(-90) }, enabled = on) { Icon(Icons.AutoMirrored.Filled.RotateLeft, stringResource(R.string.rotate_left)) }
                    IconButton(onClick = { rotate(90) }, enabled = on) { Icon(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.rotate_right)) }
                    IconButton(onClick = { pages.removeAll { it.file in selected }; selected.clear() }, enabled = on && selected.size < pages.size) {
                        Icon(Icons.Default.Delete, stringResource(R.string.delete_pages))
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Text(stringResource(R.string.pages_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp), contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(pages, key = { _, p -> p.file }) { i, p ->
                    val on = p.file in selected
                    val label = stringResource(R.string.page_n_of, i + 1, pages.size)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.animateItem()) {
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(0.72f).clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small) else Modifier)
                                .semantics { contentDescription = label; this.selected = on }
                                .clickable { if (on) selected.remove(p.file) else selected.add(p.file) },
                            contentAlignment = Alignment.Center,
                        ) {
                            val img = rememberPage(store, id, p, 360)
                            if (img != null) Image(img, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
                            if (on) Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(26.dp).background(MaterialTheme.colorScheme.surface, CircleShape))
                        }
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.padding(top = 6.dp)) {
                            Text("${i + 1}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
                        }
                    }
                }
            }
        }
    }
    if (askDiscard) ConfirmDialog(stringResource(R.string.discard_title), stringResource(R.string.discard_body), stringResource(R.string.discard),
        onDismiss = { askDiscard = false }) { vm.back() }
}
