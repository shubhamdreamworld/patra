package app.patra.ui.book

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.patra.R
import app.patra.Services
import app.patra.core.book.Books
import app.patra.core.book.Pipeline
import app.patra.core.book.Rgb
import app.patra.ui.AppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/** Two pages or one, and where the spine is: drag the line, then "Apply". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpineScreen(vm: AppViewModel, id: String, vault: Boolean, sheetId: String) {
    val store = Services.store(vault)
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var aspect by remember { mutableFloatStateOf(1.4f) }
    var spine by remember { mutableFloatStateOf(0.5f) }
    var spread by remember { mutableStateOf(true) }
    LaunchedEffect(sheetId) {
        withContext(Dispatchers.IO) {
            val meta = Books.meta(store, id) ?: return@withContext
            val sheet = meta.sheets.firstOrNull { it.id == sheetId } ?: return@withContext
            val bmp = Books.decodeUpright(store.readRaw(id, "raw/${sheet.raw}"), 1600) ?: return@withContext
            val rgb = Rgb(bmp.width, bmp.height).also { bmp.getPixels(it.px, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
            bmp.recycle()
            val (img, _) = Pipeline.straighten(rgb, 1400)
            spine = (sheet.spine ?: sheet.foundSpine).toFloat()
            spread = sheet.spread ?: sheet.foundSpread
            aspect = img.w.toFloat() / img.h
            image = Bitmap.createBitmap(img.px, img.w, img.h, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(R.string.adjust_spine)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(selected = !spread, onClick = { spread = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(stringResource(R.string.layout_single)) }
                    SegmentedButton(selected = spread, onClick = { spread = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(stringResource(R.string.layout_spread)) }
                }
                if (spread) Slider(value = spine, onValueChange = { spine = it }, valueRange = 0.25f..0.75f,
                    modifier = Modifier.semantics { contentDescription = "spine" })
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    vm.bookRedo(id, vault, sheetId) { it.copy(spread = spread, spine = if (spread) spine.toDouble() else null) }
                    vm.back()
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.apply)) }
            }
        },
    ) { pad ->
        BoxWithConstraints(Modifier.padding(pad).fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(12.dp), contentAlignment = Alignment.Center) {
            val img = image
            if (img == null) { CircularProgressIndicator(); return@BoxWithConstraints }
            val bw = constraints.maxWidth.toFloat(); val bh = constraints.maxHeight.toFloat()
            val w = min(bw, bh * aspect); val h = w / aspect
            val d = LocalDensity.current
            Box(Modifier.size(with(d) { w.toDp() }, with(d) { h.toDp() })
                .pointerInput(w) {
                    detectDragGestures { change, drag -> change.consume(); spine = (spine + drag.x / w).coerceIn(0.25f, 0.75f) }
                }
                .pointerInput(w) { detectTapGestures { off -> spine = (off.x / w).coerceIn(0.25f, 0.75f) } }) {
                Image(img, stringResource(R.string.adjust_spine), modifier = Modifier.fillMaxSize())
                if (spread) Canvas(Modifier.fillMaxSize()) {
                    val x = size.width * spine
                    drawLine(androidx.compose.ui.graphics.Color(0xFFFF3D57), Offset(x, 0f), Offset(x, size.height), strokeWidth = 6f)
                }
            }
        }
    }
}

