package app.patra.ui

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.patra.R
import app.patra.data.Doc
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val Ink = Color(0xFF1A2B6D)

/** Draw your signature once; it is kept on this phone for signing pages. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignaturePadScreen(vm: AppViewModel) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val strokePx = with(LocalDensity.current) { 3.5.dp.toPx() }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(R.string.draw_signature)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { strokes.clear() }, modifier = Modifier.weight(1f).heightIn(min = 52.dp), enabled = strokes.isNotEmpty()) {
                    Text(stringResource(R.string.clear))
                }
                Button(onClick = {
                    vm.saveSignature(renderSignature(strokes, strokePx))
                }, modifier = Modifier.weight(1f).heightIn(min = 52.dp), enabled = strokes.isNotEmpty()) {
                    Icon(Icons.Default.Check, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.use_signature))
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().padding(16.dp)) {
            Text(stringResource(R.string.signature_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().weight(1f).background(Color.White, MaterialTheme.shapes.large)
                    .border(1.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.large)
                    .semantics { contentDescription = "signature pad" }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { current = listOf(it) },
                            onDrag = { change, _ -> current = current + change.position },
                            onDragEnd = { if (current.size > 1) strokes.add(current); current = emptyList() },
                        )
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val baseY = size.height * 0.7f
                    drawLine(Color(0xFFCBD5DA), Offset(32f, baseY), Offset(size.width - 32f, baseY), strokeWidth = 2f)
                    (strokes + listOf(current)).forEach { s ->
                        if (s.size < 2) return@forEach
                        val path = Path().apply { moveTo(s[0].x, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) } }
                        drawPath(path, Ink, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
        }
    }
}

/** The strokes, cropped to what was drawn, on a transparent background at twice the size. */
private fun renderSignature(strokes: List<List<Offset>>, strokePx: Float): Bitmap {
    val all = strokes.flatten()
    val pad = strokePx * 2
    val minX = all.minOf { it.x } - pad; val minY = all.minOf { it.y } - pad
    val maxX = all.maxOf { it.x } + pad; val maxY = all.maxOf { it.y } + pad
    val s = 2f
    val bmp = Bitmap.createBitmap(((maxX - minX) * s).roundToInt().coerceAtLeast(1), ((maxY - minY) * s).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(0x1A, 0x2B, 0x6D); style = Paint.Style.STROKE; strokeWidth = strokePx * s
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    strokes.forEach { st ->
        val p = android.graphics.Path()
        p.moveTo((st[0].x - minX) * s, (st[0].y - minY) * s)
        st.drop(1).forEach { p.lineTo((it.x - minX) * s, (it.y - minY) * s) }
        c.drawPath(p, paint)
    }
    return bmp
}

/** Place the signature on a page: drag it, set its size, then "Place". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignScreen(vm: AppViewModel, snack: SnackbarHostState, id: String, vault: Boolean, startPage: Int) {
    var doc by remember { mutableStateOf<Doc?>(null) }
    var page by remember { mutableIntStateOf(startPage) }
    val sigVersion by vm.sigVersion.collectAsState()
    val sig = remember(sigVersion) { vm.signature() }
    LaunchedEffect(id) { doc = vm.load(id, vault) }
    val d = doc ?: return
    if (sig == null) { LaunchedEffect(Unit) { vm.replaceTop(Route.SignaturePad) }; return }
    page = page.coerceIn(0, (d.pages.size - 1).coerceAtLeast(0))
    val p = d.pages.getOrNull(page) ?: return
    // Signature box: centre and width as fractions of the shown page.
    var cx by remember { mutableFloatStateOf(0.7f) }
    var cy by remember { mutableFloatStateOf(0.85f) }
    var w by remember { mutableFloatStateOf(0.3f) }
    val img = rememberPage(vm.store(vault), id, p, 2000)
    val sigImg = remember(sig) { sig.asImageBitmap() }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) } },
                title = { Text(stringResource(R.string.sign)) },
                actions = { TextButton(onClick = { vm.open(Route.SignaturePad) }) { Text(stringResource(R.string.redraw)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { page-- }, enabled = page > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_page)) }
                    Text(stringResource(R.string.page_n_of, page + 1, d.pages.size), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { page++ }, enabled = page < d.pages.size - 1) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_page)) }
                }
                Text(stringResource(R.string.signature_size), style = MaterialTheme.typography.labelMedium)
                Slider(value = w, onValueChange = { w = it }, valueRange = 0.1f..0.8f)
                Button(onClick = {
                    val ar = p.shownW.toFloat() / p.shownH
                    val hFrac = w * ar * sig.height / sig.width
                    vm.sign(id, vault, page, RectF(cx - w / 2, cy - hFrac / 2, cx + w / 2, cy + hFrac / 2))
                }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(stringResource(R.string.place_signature)) }
            }
        },
    ) { pad ->
        BoxWithConstraints(Modifier.padding(pad).fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(16.dp), contentAlignment = Alignment.Center) {
            val ar = p.shownW.toFloat() / p.shownH
            val boxW = constraints.maxWidth.toFloat(); val boxH = constraints.maxHeight.toFloat()
            val pw = min(boxW, boxH * ar); val ph = pw / ar
            val density = LocalDensity.current
            Box(Modifier.size(with(density) { pw.toDp() }, with(density) { ph.toDp() }).background(Color.White)) {
                if (img != null) Image(img, contentDescription = stringResource(R.string.page_n, page + 1), modifier = Modifier.fillMaxSize())
                val sw = w * pw
                val sh = sw * sig.height / sig.width
                Image(
                    sigImg, contentDescription = stringResource(R.string.signature_drag),
                    modifier = Modifier
                        .offset { IntOffset((cx * pw - sw / 2).roundToInt(), (cy * ph - sh / 2).roundToInt()) }
                        .size(with(density) { sw.toDp() }, with(density) { sh.toDp() })
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f))
                        .pointerInput(pw, ph) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                cx = (cx + drag.x / pw).coerceIn(0f, 1f)
                                cy = (cy + drag.y / ph).coerceIn(0f, 1f)
                            }
                        },
                )
            }
        }
    }
}

@Suppress("unused") private fun clamp(v: Float, a: Float, b: Float) = max(a, min(b, v))
