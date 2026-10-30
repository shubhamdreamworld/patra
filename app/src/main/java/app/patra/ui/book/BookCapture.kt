package app.patra.ui.book

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CaptureRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Size
import android.view.MotionEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import app.patra.R
import app.patra.Services
import app.patra.core.book.AutoCapture
import app.patra.core.book.Books
import app.patra.data.BookMeta
import app.patra.ui.AppViewModel
import app.patra.work.BookWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * The book camera: holds still → takes the page; turn the page → takes the next one. A big
 * counter, a beep and a buzz after each photo, a manual shutter, torch, tap to focus, and the
 * exposure is locked after the first page so every page looks the same.
 */
@Composable
fun BookCaptureScreen(vm: AppViewModel, id: String, vault: Boolean, insertBefore: String?, replaceSheet: String?) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    if (!granted) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Text(stringResource(R.string.camera_needed), color = Color.White, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text(stringResource(R.string.allow_camera)) }
                TextButton(onClick = { vm.back() }) { Text(stringResource(R.string.back), color = Color.White) }
            }
        }
        return
    }
    CameraBody(vm, id, vault, insertBefore, replaceSheet)
}

@OptIn(ExperimentalCamera2Interop::class)
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun CameraBody(vm: AppViewModel, id: String, vault: Boolean, insertBefore: String?, replaceSheet: String?) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val single = insertBefore != null || replaceSheet != null
    val store = Services.store(vault)
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER; keepScreenOn = true } }
    val detector = remember { AutoCapture() }
    val busy = remember { AtomicBoolean(false) }
    val gyro = remember { floatArrayOf(0f) }
    val lastGrid = remember { arrayOf<FloatArray?>(null) }
    var status by remember { mutableStateOf(AutoCapture.Status.Moving) }
    var finger by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(!single) }
    var torch by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(0) }
    var sessionCount by remember { mutableIntStateOf(0) }
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val capture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(92)
            // About 12 MP is plenty for a page; 50 MP photos only make processing slow.
            .setResolutionSelector(ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .setResolutionStrategy(ResolutionStrategy(Size(4000, 3000), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                .build())
            .build()
    }
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70) }.getOrNull() }

    LaunchedEffect(Unit) {
        count = withContext(Dispatchers.IO) { Books.meta(store, id)?.sheets?.size ?: 0 }
    }

    fun takePhoto() {
        if (!busy.compareAndSet(false, true)) return
        lastGrid[0]?.let { if (!auto) detector.manualCapture(it) }
        val file = File(context.cacheDir, "book_${System.nanoTime()}.jpg")
        capture.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
                    vibrate(context)
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            val bytes = file.readBytes(); file.delete()
                            Books.addPhoto(store, id, bytes, insertBefore, replaceSheet)
                            thumb = Books.decodeUpright(bytes, 400)?.asImageBitmap()
                        }
                        BookWorker.enqueue(context, id, vault)
                        Services.changed()
                        sessionCount++
                        if (replaceSheet == null) count++
                        // Same light for every page: lock the exposure after the first one.
                        if (sessionCount == 1) camera?.let(::lockExposure)
                        busy.set(false)
                        if (single) vm.back()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    android.util.Log.w("PatraBook", "capture failed", exception)
                    file.delete(); busy.set(false)
                    vm.say(R.string.capture_failed)
                }
            })
    }

    DisposableEffect(Unit) {
        val sensors = context.getSystemService(SensorManager::class.java)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { gyro[0] = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sensors.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        val analysisExec = Executors.newSingleThreadExecutor()
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val p = future.get(); provider = p
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            var lastLog = 0L
            analysis.setAnalyzer(analysisExec) { image ->
                try {
                    val grid = lumaGrid(image)
                    val skin = skinAtEdges(image)
                    lastGrid[0] = grid
                    val now = System.currentTimeMillis()
                    val r = detector.feed(grid, now, gyro[0])
                    if (now - lastLog > 500) {
                        lastLog = now
                        android.util.Log.d("PatraAuto", "motion=%.1f centre=%.1f hash=%d steady=%dms gyro=%.2f skin=%.3f -> %s"
                            .format(r.motion, r.centreMotion, r.hashDistance, r.steadyFor, gyro[0], skin, r.status))
                    }
                    previewView.post {
                        status = r.status
                        finger = skin > 0.04
                        if (r.status == AutoCapture.Status.Capture && auto && !busy.get()) takePhoto()
                    }
                } finally { image.close() }
            }
            runCatching {
                p.unbindAll()
                camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
            }.onFailure { android.util.Log.w("PatraBook", "camera bind", it); vm.say(R.string.capture_failed) }
        }, ContextCompat.getMainExecutor(context))

        previewView.setOnTouchListener { v, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                camera?.let { c ->
                    val point = previewView.meteringPointFactory.createPoint(e.x, e.y)
                    c.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF).build())
                }
                v.performClick()
            }
            true
        }
        onDispose {
            sensors.unregisterListener(listener)
            provider?.unbindAll()
            analysisExec.shutdown()
            tone?.release()
        }
    }
    LaunchedEffect(torch, camera) { camera?.cameraControl?.enableTorch(torch) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize().semantics { contentDescription = "camera" })

        // Top: close, title, torch, auto.
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.back() }) { Icon(Icons.Default.Close, stringResource(R.string.close), tint = Color.White) }
            Spacer(Modifier.weight(1f))
            if (!single) FilterChip(
                selected = auto, onClick = { auto = !auto },
                label = { Text(stringResource(R.string.auto_capture)) },
                colors = FilterChipDefaults.filterChipColors(labelColor = Color.White, selectedContainerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.heightIn(min = 48.dp),
            )
            IconButton(onClick = { torch = !torch }) {
                Icon(if (torch) Icons.Default.FlashOn else Icons.Default.FlashOff, stringResource(R.string.torch), tint = Color.White)
            }
        }

        // Status: what to do next.
        val text = when {
            finger -> stringResource(R.string.finger_warning)
            single -> stringResource(R.string.capture_single)
            !auto -> stringResource(R.string.capture_manual)
            status == AutoCapture.Status.NoPage -> stringResource(R.string.capture_no_page)
            status == AutoCapture.Status.Moving -> stringResource(R.string.capture_moving)
            status == AutoCapture.Status.HoldSteady -> stringResource(R.string.capture_hold)
            status == AutoCapture.Status.TurnPage -> stringResource(R.string.capture_turn)
            else -> stringResource(R.string.capture_taking)
        }
        Surface(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp).semantics { liveRegion = LiveRegionMode.Polite },
            shape = CircleShape, color = if (finger) Color(0xE6B3261E) else Color(0xB3000000),
        ) {
            Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
        }

        // Bottom: last photo, big counter + shutter, done.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$count", color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.semantics { contentDescription = "$count pages" })
            Text(stringResource(R.string.pages_taken), color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(56.dp).background(Color(0x33FFFFFF), MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                    thumb?.let { Image(it, stringResource(R.string.last_photo), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                }
                Box(
                    Modifier.size(84.dp).border(4.dp, Color.White, CircleShape).padding(8.dp).background(Color.White, CircleShape)
                        .clickable(onClickLabel = stringResource(R.string.take_photo)) { takePhoto() }
                        .semantics { contentDescription = "shutter" },
                )
                TextButton(onClick = { vm.back() }, modifier = Modifier.width(72.dp).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.done), color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

private fun vibrate(context: Context) {
    val v = context.getSystemService(Vibrator::class.java) ?: return
    if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
}

/** 32x24 average brightness from the Y plane. */
private fun lumaGrid(image: ImageProxy): FloatArray {
    val plane = image.planes[0]
    val buf = plane.buffer
    val rs = plane.rowStride; val ps = plane.pixelStride
    val w = image.width; val h = image.height
    val gw = AutoCapture.GW; val gh = AutoCapture.GH
    val grid = FloatArray(gw * gh)
    val cnt = IntArray(gw * gh)
    var y = 0
    while (y < h) {
        var x = 0
        val gy = y * gh / h
        while (x < w) {
            val v = buf.get(y * rs + x * ps).toInt() and 255
            val i = gy * gw + x * gw / w
            grid[i] += v; cnt[i]++
            x += 4
        }
        y += 4
    }
    for (i in grid.indices) if (cnt[i] > 0) grid[i] /= cnt[i]
    return grid
}

/** Share of skin-coloured pixels along the frame's edges (a finger holding the page?). */
private fun skinAtEdges(image: ImageProxy): Double {
    if (image.planes.size < 3) return 0.0
    val yP = image.planes[0]; val uP = image.planes[1]; val vP = image.planes[2]
    val w = image.width; val h = image.height
    val bx = w / 8; val by = h / 8
    var skin = 0; var n = 0
    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            if (x < bx || x >= w - bx || y < by || y >= h - by) {
                val luma = yP.buffer.get(y * yP.rowStride + x * yP.pixelStride).toInt() and 255
                val ui = (y / 2) * uP.rowStride + (x / 2) * uP.pixelStride
                val vi = (y / 2) * vP.rowStride + (x / 2) * vP.pixelStride
                val cb = uP.buffer.get(ui).toInt() and 255
                val cr = vP.buffer.get(vi).toInt() and 255
                if (luma > 60 && cr in 138..173 && cb in 77..122) skin++
                n++
            }
            x += 8
        }
        y += 8
    }
    return if (n == 0) 0.0 else skin.toDouble() / n
}


/**
 * Locks auto-exposure so every page of a book gets the same light. A separate function
 * because lint's opt-in check does not see CameraBody's @OptIn from inside the capture callback.
 */
// ExperimentalCamera2Interop is an androidx (Java) RequiresOptIn marker: lint accepts only
// androidx.annotation.OptIn for it, not Kotlin's @OptIn.
@androidx.annotation.OptIn(markerClass = [ExperimentalCamera2Interop::class])
private fun lockExposure(camera: Camera) {
    // try/catch rather than runCatching: lint's opt-in check does not look inside lambdas.
    try {
        Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(
            CaptureRequestOptions.Builder().setCaptureRequestOption(CaptureRequest.CONTROL_AE_LOCK, true).build())
    } catch (e: Exception) {
        android.util.Log.w("PatraBook", "exposure lock", e)
    }
}
