package com.araylab.memolume.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Rect
import android.location.Location
import android.location.LocationManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.text.Html
import android.widget.TextView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.araylab.memolume.R
import com.araylab.memolume.data.MemoLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import java.io.File

private val markdownParser = Parser.builder().build()
private val markdownRenderer = HtmlRenderer.builder().escapeHtml(true).sanitizeUrls(true).build()

@Composable
internal fun MarkdownPreview(content: String, modifier: Modifier = Modifier) {
    val rendered = remember(content) {
        Html.fromHtml(markdownRenderer.render(markdownParser.parse(content)), Html.FROM_HTML_MODE_COMPACT)
    }
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextView(context).apply {
                setTextIsSelectable(true)
                textSize = 16f
            }
        },
        update = {
            it.setTextColor(color)
            it.text = rendered
        },
    )
}

@Composable
internal fun MemoLocationDialog(current: MemoLocation?, close: () -> Unit, accept: (MemoLocation) -> Unit) {
    val context = LocalContext.current
    var label by remember { mutableStateOf(current?.label.orEmpty()) }
    var latitude by remember { mutableStateOf(current?.latitude?.toString().orEmpty()) }
    var longitude by remember { mutableStateOf(current?.longitude?.toString().orEmpty()) }
    var unavailable by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    val cancelLocation = remember { android.os.CancellationSignal() }
    DisposableEffect(Unit) { onDispose { cancelLocation.cancel() } }

    val updateFromDevice = {
        locating = true
        unavailable = false
        locate(context, cancelLocation) { result ->
            locating = false
            unavailable = result == null
            if (result != null) {
                latitude = result.latitude.toString()
                longitude = result.longitude.toString()
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) updateFromDevice() else unavailable = true
    }
    val lat = latitude.trim().toDoubleOrNull()
    val lon = longitude.trim().toDoubleOrNull()
    val valid = lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0

    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.add_location)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(label, { label = it }, label = { Text(stringResource(R.string.place_label)) })
                OutlinedTextField(latitude, { latitude = it }, label = { Text(stringResource(R.string.latitude)) }, singleLine = true)
                OutlinedTextField(longitude, { longitude = it }, label = { Text(stringResource(R.string.longitude)) }, singleLine = true)
                TextButton(
                    enabled = !locating,
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                            updateFromDevice()
                        } else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                ) { Text(stringResource(if (locating) R.string.locating else R.string.current_location)) }
                if (unavailable) Text(stringResource(R.string.location_unavailable))
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                if (lat != null && lon != null) accept(MemoLocation(label.trim(), lat, lon))
            }) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
    )
}

@SuppressLint("MissingPermission")
private fun locate(context: Context, cancel: android.os.CancellationSignal, result: (Location?) -> Unit) {
    try {
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { manager.isProviderEnabled(it) }
        if (provider == null) result(null)
        else LocationManagerCompat.getCurrentLocation(manager, provider, cancel, ContextCompat.getMainExecutor(context), result)
    } catch (_: SecurityException) {
        result(null)
    } catch (_: IllegalArgumentException) {
        result(null)
    }
}

@Composable
internal fun RecordMemoDialog(close: () -> Unit, accept: (File) -> Unit) {
    val context = LocalContext.current
    val recording = remember { AudioCapture(context) }
    var active by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    val start = {
        active = recording.start()
        failed = !active
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) start() else failed = true
    }
    DisposableEffect(Unit) { onDispose { recording.cancel() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (active) {
            recording.cancel()
            active = false
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.record_audio)) },
        text = {
            Text(stringResource(when {
                failed -> R.string.recording_failed
                active -> R.string.recording_in_progress
                else -> R.string.recording_instruction
            }))
        },
        confirmButton = {
            TextButton(onClick = {
                if (active) {
                    val file = recording.finish()
                    active = false
                    if (file == null) failed = true else accept(file)
                } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    start()
                } else permission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Text(stringResource(if (active) R.string.finish_recording else R.string.start_recording)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
    )
}

private class AudioCapture(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    @Suppress("DEPRECATION")
    fun start(): Boolean = try {
        file = File.createTempFile("Recording-", ".m4a", context.cacheDir)
        val instance = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        recorder = instance
        instance.setAudioSource(MediaRecorder.AudioSource.MIC)
        instance.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        instance.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        instance.setOutputFile(requireNotNull(file).absolutePath)
        instance.prepare()
        instance.start()
        true
    } catch (_: Exception) {
        cancel()
        false
    }

    fun finish(): File? {
        val active = recorder ?: return null
        val completed = runCatching { active.stop() }.isSuccess
        active.release()
        recorder = null
        val result = file
        file = null
        if (completed && result != null && result.length() > 0) return result
        result?.delete()
        return null
    }

    fun cancel() {
        recorder?.release()
        recorder = null
        file?.delete()
        file = null
    }
}

internal suspend fun loadAnnotationImage(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    var sample = 1
    while (maxOf(options.outWidth, options.outHeight) / sample > 1400) sample *= 2
    resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

@Composable
internal fun AnnotationDialog(background: Bitmap?, close: () -> Unit, accept: (File) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var activeStroke by remember { mutableStateOf(emptyList<Offset>()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val ratio = background?.let { (it.width.toFloat() / it.height).coerceIn(0.55f, 2.3f) } ?: 1f
    val ink = Color(0xFFC3382A)

    AlertDialog(
        onDismissRequest = { if (!saving) close() },
        title = { Text(stringResource(R.string.markup)) },
        text = {
            Column {
                Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(Color.White)) {
                    if (background != null) {
                        Image(background.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                    Canvas(Modifier.fillMaxSize().pointerInput(saving) {
                        if (!saving) detectDragGestures(
                            onDragStart = { activeStroke = listOf(Offset(it.x / size.width, it.y / size.height)) },
                            onDragEnd = {
                                if (activeStroke.isNotEmpty()) strokes.add(activeStroke)
                                activeStroke = emptyList()
                            },
                            onDragCancel = { activeStroke = emptyList() },
                            onDrag = { change, _ ->
                                val p = change.position
                                activeStroke = activeStroke + Offset(p.x / size.width, p.y / size.height)
                            },
                        )
                    }) {
                        for (stroke in strokes + listOf(activeStroke)) {
                            for ((from, to) in stroke.zipWithNext()) {
                                drawLine(ink, Offset(from.x * size.width, from.y * size.height),
                                    Offset(to.x * size.width, to.y * size.height), strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                            }
                        }
                    }
                }
                TextButton(enabled = strokes.isNotEmpty() && !saving, onClick = { strokes.removeAt(strokes.lastIndex) }) {
                    Text(stringResource(R.string.undo))
                }
                if (failed) Text(stringResource(R.string.error_attachment))
            }
        },
        confirmButton = {
            TextButton(enabled = strokes.isNotEmpty() && !saving, onClick = {
                val lines = strokes.toList()
                saving = true
                scope.launch {
                    val file = withContext(Dispatchers.IO) {
                        runCatching { makeAnnotation(context, background, ratio, lines) }.getOrNull()
                    }
                    saving = false
                    if (file != null) accept(file) else failed = true
                }
            }) { Text(stringResource(R.string.add)) }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = close) { Text(stringResource(R.string.close)) } },
    )
}

private fun makeAnnotation(context: Context, background: Bitmap?, ratio: Float, strokes: List<List<Offset>>): File {
    val width = 1000
    val height = (width / ratio).toInt()
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    canvas.drawColor(android.graphics.Color.WHITE)
    if (background != null) {
        val scale = minOf(width.toFloat() / background.width, height.toFloat() / background.height)
        val fittedWidth = (background.width * scale).toInt()
        val fittedHeight = (background.height * scale).toInt()
        val left = (width - fittedWidth) / 2
        val top = (height - fittedHeight) / 2
        canvas.drawBitmap(background, null, Rect(left, top, left + fittedWidth, top + fittedHeight), null)
    }
    val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFC3382A.toInt()
        strokeWidth = 11f
        strokeCap = Paint.Cap.ROUND
    }
    for (stroke in strokes) for ((from, to) in stroke.zipWithNext()) {
        canvas.drawLine(from.x * width, from.y * height, to.x * width, to.y * height, ink)
    }
    val file = File.createTempFile("Markup-", ".png", context.cacheDir)
    try {
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } catch (error: Exception) {
        file.delete()
        throw error
    } finally {
        bitmap.recycle()
    }
    return file
}
