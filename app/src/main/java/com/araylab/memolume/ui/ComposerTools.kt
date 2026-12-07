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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.araylab.memolume.R
import com.araylab.memolume.data.Memo
import com.araylab.memolume.data.MemoLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MemoLocationSheet(
    current: MemoLocation?,
    close: () -> Unit,
    accept: (MemoLocation) -> Unit,
) {
    val palette = LocalMemolumePalette.current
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
        containerColor = palette.card,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.add_location), style = MaterialTheme.typography.headlineSmall, color = palette.ink)
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.accentSoft)
                        .clickable(enabled = !locating) {
                            if (ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ) == PackageManager.PERMISSION_GRANTED
                            ) {
                                updateFromDevice()
                            } else {
                                permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(if (locating) R.string.locating else R.string.current_location),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = palette.accentText,
                    )
                }
            }

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.accent,
                unfocusedBorderColor = palette.cardBorder,
            )
            OutlinedTextField(
                value = label,
                onValueChange = { label = it },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                label = { Text(stringResource(R.string.place_label)) },
                singleLine = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = latitude,
                    onValueChange = { latitude = it },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    label = { Text(stringResource(R.string.latitude)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = longitude,
                    onValueChange = { longitude = it },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    label = { Text(stringResource(R.string.longitude)) },
                    singleLine = true,
                )
            }
            if (unavailable) {
                Text(stringResource(R.string.location_unavailable), style = MaterialTheme.typography.bodySmall, color = palette.danger)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = close,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Text(stringResource(R.string.close), color = palette.inkSecondary)
                }
                Button(
                    enabled = valid,
                    onClick = { if (lat != null && lon != null) accept(MemoLocation(label.trim(), lat, lon)) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    modifier = Modifier.weight(1.4f).height(46.dp),
                ) {
                    Text(stringResource(R.string.add), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecordMemoSheet(close: () -> Unit, accept: (File) -> Unit) {
    val palette = LocalMemolumePalette.current
    val context = LocalContext.current
    val recording = remember { AudioCapture(context) }
    var active by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(active) {
        if (active) {
            elapsedSeconds = 0
            while (true) {
                delay(1000)
                elapsedSeconds++
            }
        }
    }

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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
        containerColor = palette.card,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.record_audio), style = MaterialTheme.typography.headlineSmall, color = palette.ink)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.cardSoft)
                    .padding(horizontal = 18.dp, vertical = 18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (active) palette.danger else palette.inkMuted),
                        )
                        Text(
                            text = stringResource(
                                when {
                                    failed -> R.string.recording_failed
                                    active -> R.string.recording_in_progress
                                    else -> R.string.recording_instruction
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (failed) palette.danger else palette.ink,
                        )
                    }
                    if (active) {
                        Text(
                            text = "%02d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.ink,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = close,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Text(stringResource(R.string.close), color = palette.inkSecondary)
                }
                Button(
                    onClick = {
                        if (active) {
                            val file = recording.finish()
                            active = false
                            if (file == null) failed = true else accept(file)
                        } else if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                        ) {
                            start()
                        } else {
                            permission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (active) palette.danger else palette.accent),
                    modifier = Modifier.weight(1.4f).height(46.dp),
                ) {
                    Text(
                        text = stringResource(if (active) R.string.finish_recording else R.string.start_recording),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LinkMemoSheet(
    candidates: List<Memo>,
    close: () -> Unit,
    onSelect: (Memo) -> Unit,
) {
    val palette = LocalMemolumePalette.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(candidates, query) {
        val q = query.trim()
        if (q.isEmpty()) candidates else candidates.filter { it.content.contains(q, ignoreCase = true) }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = sheetState,
        containerColor = palette.card,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.link_memo), style = MaterialTheme.typography.headlineSmall, color = palette.ink)
                TextButton(onClick = close) {
                    Text(stringResource(R.string.close), color = palette.inkSecondary)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.cardSoft)
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(MemolumeIcons.Search, null, tint = palette.inkMuted, modifier = Modifier.size(16.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(stringResource(R.string.link_search_hint), style = MaterialTheme.typography.bodyMedium, color = palette.inkMuted)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = palette.ink),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (filtered.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_memos_to_link),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.inkSecondary,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                for (memo in filtered) {
                    val snippet = memo.content.lineSequence().firstOrNull { it.isNotBlank() } ?: memo.name
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.cardSoft)
                            .clickable { onSelect(memo) }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = snippet,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = palette.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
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

private data class ColoredStroke(val points: List<Offset>, val color: Color)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AnnotationSheet(background: Bitmap?, close: () -> Unit, accept: (File) -> Unit) {
    val palette = LocalMemolumePalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val inkOptions = remember {
        listOf(
            Color(0xFF3B5BDB),
            Color(0xFFC93B2B),
            Color(0xFF111420),
            Color(0xFFE09F1F),
        )
    }
    var selectedColor by remember { mutableStateOf(inkOptions[0]) }
    val strokes = remember { mutableStateListOf<ColoredStroke>() }
    var activePoints by remember { mutableStateOf(emptyList<Offset>()) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val ratio = background?.let { (it.width.toFloat() / it.height).coerceIn(0.6f, 2.2f) } ?: 1.15f
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { if (!saving) close() },
        sheetState = sheetState,
        containerColor = palette.card,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.markup), style = MaterialTheme.typography.headlineSmall, color = palette.ink)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    inkOptions.forEach { ink ->
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .then(
                                    if (ink == selectedColor) Modifier.border(2.dp, palette.ink, CircleShape)
                                    else Modifier,
                                )
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(ink)
                                .clickable(enabled = !saving) { selectedColor = ink },
                        )
                    }
                    TextButton(
                        enabled = strokes.isNotEmpty() && !saving,
                        onClick = { strokes.removeAt(strokes.lastIndex) },
                    ) {
                        Text(stringResource(R.string.undo))
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .border(1.dp, palette.cardBorder, RoundedCornerShape(16.dp)),
            ) {
                if (background != null) {
                    Image(background.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                }
                Canvas(
                    modifier = Modifier.fillMaxSize().pointerInput(saving, selectedColor) {
                        if (!saving) {
                            detectDragGestures(
                                onDragStart = { activePoints = listOf(Offset(it.x / size.width, it.y / size.height)) },
                                onDragEnd = {
                                    if (activePoints.isNotEmpty()) strokes.add(ColoredStroke(activePoints, selectedColor))
                                    activePoints = emptyList()
                                },
                                onDragCancel = { activePoints = emptyList() },
                                onDrag = { change, _ ->
                                    val p = change.position
                                    activePoints = activePoints + Offset(p.x / size.width, p.y / size.height)
                                },
                            )
                        }
                    },
                ) {
                    val all = strokes + listOf(ColoredStroke(activePoints, selectedColor))
                    for (stroke in all) {
                        for ((from, to) in stroke.points.zipWithNext()) {
                            drawLine(
                                color = stroke.color,
                                start = Offset(from.x * size.width, from.y * size.height),
                                end = Offset(to.x * size.width, to.y * size.height),
                                strokeWidth = 4.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }

            if (failed) {
                Text(stringResource(R.string.error_attachment), style = MaterialTheme.typography.bodySmall, color = palette.danger)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    enabled = !saving,
                    onClick = close,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(46.dp),
                ) {
                    Text(stringResource(R.string.close), color = palette.inkSecondary)
                }
                Button(
                    enabled = strokes.isNotEmpty() && !saving,
                    onClick = {
                        val lines = strokes.toList()
                        saving = true
                        scope.launch {
                            val file = withContext(Dispatchers.IO) {
                                runCatching { makeAnnotation(context, background, ratio, lines) }.getOrNull()
                            }
                            saving = false
                            if (file != null) accept(file) else failed = true
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    modifier = Modifier.weight(1.4f).height(46.dp),
                ) {
                    Text(stringResource(R.string.add), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun makeAnnotation(
    context: Context,
    background: Bitmap?,
    ratio: Float,
    strokes: List<ColoredStroke>,
): File {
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
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 11f
        strokeCap = Paint.Cap.ROUND
    }
    for (stroke in strokes) {
        paint.color = stroke.color.toArgb()
        for ((from, to) in stroke.points.zipWithNext()) {
            canvas.drawLine(from.x * width, from.y * height, to.x * width, to.y * height, paint)
        }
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
