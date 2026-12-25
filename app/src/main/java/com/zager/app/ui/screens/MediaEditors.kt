package com.zager.app.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zager.app.util.VideoTrimmer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

enum class CropMode(val label: String, val aspectRatio: Float, val isCircle: Boolean) {
    AVATAR("Xác nhận thay Avatar", 1f, true),
    COVER("Xác nhận thay Ảnh bìa", 16f / 9f, false),
    WALLPAPER("Xác nhận thay Hình nền", 9f / 16f, false)
}

enum class MediaFilterPreset(val label: String) {
    ORIGINAL("Gốc"),
    BW("Đen trắng"),
    WARM("Ấm"),
    COOL("Lạnh"),
    CONTRAST("Tương phản"),
    VINTAGE("Vintage")
}

private fun buildAndroidColorMatrix(
    preset: MediaFilterPreset,
    brightness: Float = 0f,
    contrast: Float = 1f
): ColorMatrix {
    val cm = ColorMatrix()
    when (preset) {
        MediaFilterPreset.ORIGINAL -> {}
        MediaFilterPreset.BW -> cm.setSaturation(0f)
        MediaFilterPreset.WARM -> cm.set(floatArrayOf(
            1.12f, 0f, 0f, 0f, 12f,
            0f, 1.02f, 0f, 0f, 4f,
            0f, 0f, 0.86f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f
        ))
        MediaFilterPreset.COOL -> cm.set(floatArrayOf(
            0.90f, 0f, 0f, 0f, -6f,
            0f, 1.02f, 0f, 0f, 4f,
            0f, 0f, 1.16f, 0f, 12f,
            0f, 0f, 0f, 1f, 0f
        ))
        MediaFilterPreset.CONTRAST -> cm.set(floatArrayOf(
            1.28f, 0f, 0f, 0f, -26f,
            0f, 1.28f, 0f, 0f, -26f,
            0f, 0f, 1.28f, 0f, -26f,
            0f, 0f, 0f, 1f, 0f
        ))
        MediaFilterPreset.VINTAGE -> cm.set(floatArrayOf(
            0.95f, 0.15f, 0.08f, 0f, 10f,
            0.08f, 0.88f, 0.08f, 0f, 8f,
            0.06f, 0.12f, 0.68f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        ))
    }
    if (brightness != 0f || contrast != 1f) {
        val b = brightness * 100f
        val t = (-0.5f * contrast + 0.5f) * 255f + b
        val bc = ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, t,
            0f, contrast, 0f, 0f, t,
            0f, 0f, contrast, 0f, t,
            0f, 0f, 0f, 1f, 0f
        ))
        cm.postConcat(bc)
    }
    return cm
}

private fun buildComposeColorFilter(
    preset: MediaFilterPreset,
    brightness: Float = 0f,
    contrast: Float = 1f
): ColorFilter? {
    if (preset == MediaFilterPreset.ORIGINAL && brightness == 0f && contrast == 1f) return null
    return ColorFilter.colorMatrix(ComposeColorMatrix(buildAndroidColorMatrix(preset, brightness, contrast).array))
}

private fun loadOrientedBitmap(context: Context, uri: Uri, maxDim: Int = 1600): Bitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val rot = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (rot == 0f) raw else {
            val m = Matrix().apply { postRotate(rot) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it !== raw) raw.recycle() }
        }
    }.getOrNull()
}

private fun rotateBitmap(src: Bitmap, degrees: Float): Bitmap {
    if (degrees % 360f == 0f) return src
    val m = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
}

/**
 * Interactive Pan + Pinch/Slider Zoom + Rotate 90° Crop Confirm Dialog
 * for Avatar (1:1 circle), Cover (16:9), and Chat Wallpaper (9:16).
 */
@Composable
fun ImageCropConfirmDialog(
    sourceUri: Uri,
    mode: CropMode,
    onConfirm: (Uri) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var baseBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var rotationDeg by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var frameSize by remember { mutableStateOf(IntSize.Zero) }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(sourceUri) {
        baseBitmap = withContext(Dispatchers.IO) { loadOrientedBitmap(context, sourceUri, 1600) }
    }

    val displayBitmap = remember(baseBitmap, rotationDeg) {
        baseBitmap?.let { rotateBitmap(it, rotationDeg.toFloat()) }
    }

    Dialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF070B14))
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss, enabled = !exporting) {
                    Icon(Icons.Rounded.Close, contentDescription = "Hủy", tint = Color.White)
                }
                Text(mode.label, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { rotationDeg = (rotationDeg + 90) % 360; pan = Offset.Zero }, enabled = !exporting) {
                    Icon(Icons.Rounded.RotateRight, contentDescription = "Xoay 90°", tint = Color.White)
                }
            }

            // Interactive crop viewport
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(if (mode == CropMode.WALLPAPER) 0.72f else 0.90f)
                    .aspectRatio(mode.aspectRatio)
                    .clip(if (mode.isCircle) CircleShape else RoundedCornerShape(18.dp))
                    .background(Color.Black)
                    .border(2.dp, Color(0xCC22D3EE), if (mode.isCircle) CircleShape else RoundedCornerShape(18.dp))
                    .onSizeChanged { frameSize = it }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, panChange, zoomChange, _ ->
                            val nextZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                            zoom = nextZoom
                            val maxPanX = (frameSize.width * (nextZoom - 1f) / 2f) + frameSize.width * 0.35f
                            val maxPanY = (frameSize.height * (nextZoom - 1f) / 2f) + frameSize.height * 0.35f
                            pan = Offset(
                                (pan.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                (pan.y + panChange.y).coerceIn(-maxPanY, maxPanY)
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (displayBitmap == null) {
                    CircularProgressIndicator(color = Color(0xFF22D3EE))
                } else {
                    androidx.compose.foundation.Image(
                        bitmap = displayBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoom
                                scaleY = zoom
                                translationX = pan.x
                                translationY = pan.y
                            }
                    )
                }
            }

            // Bottom zoom slider + Confirm
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Phóng to", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = zoom,
                        onValueChange = { zoom = it },
                        valueRange = 1f..4f,
                        modifier = Modifier.weight(1f)
                    )
                    Text("%.1fx".format(zoom), color = Color(0xFF22D3EE), style = MaterialTheme.typography.labelMedium)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !exporting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Hủy", color = Color.White) }
                    Button(
                        enabled = displayBitmap != null && !exporting,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val bmp = displayBitmap ?: return@Button
                            exporting = true
                            scope.launch {
                                val outUri = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val outW = when (mode) {
                                            CropMode.AVATAR -> 720
                                            CropMode.COVER -> 1280
                                            CropMode.WALLPAPER -> 1080
                                        }
                                        val outH = (outW / mode.aspectRatio).roundToInt().coerceAtLeast(1)
                                        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                        val canvas = Canvas(out)
                                        canvas.drawColor(android.graphics.Color.BLACK)

                                        // Compute base Crop scale to fill frame
                                        val fw = frameSize.width.coerceAtLeast(1).toFloat()
                                        val fh = frameSize.height.coerceAtLeast(1).toFloat()
                                        val baseScale = maxOf(outW.toFloat() / bmp.width, outH.toFloat() / bmp.height)
                                        val totalScale = baseScale * zoom
                                        val dx = pan.x * (outW / fw)
                                        val dy = pan.y * (outH / fh)

                                        val m = Matrix().apply {
                                            postTranslate(-bmp.width / 2f, -bmp.height / 2f)
                                            postScale(totalScale, totalScale)
                                            postTranslate(outW / 2f + dx, outH / 2f + dy)
                                        }
                                        canvas.drawBitmap(bmp, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

                                        val file = File(context.cacheDir, "zager_crop_${System.currentTimeMillis()}.jpg")
                                        file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                                        out.recycle()
                                        Uri.fromFile(file)
                                    }.getOrNull()
                                }
                                exporting = false
                                if (outUri != null) onConfirm(outUri) else onConfirm(sourceUri)
                            }
                        }
                    ) { Text(if (exporting) "Đang xử lý..." else "Xác nhận thay", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

private data class DrawStroke(val points: List<Offset>, val color: Color, val width: Float)
private data class StickerOverlayItem(val text: String, val isEmoji: Boolean, val offset: Offset, val color: Color = Color.White)

/**
 * Full-featured Image Editor before posting/sending:
 * Crop ratio, Rotate 90°, Color Filters, Freehand Drawing (+Undo), Text & Emoji Stickers (draggable).
 */
@Composable
fun ImageEditorDialog(
    sourceUri: Uri,
    onDone: (Uri) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var baseBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var rotationDeg by remember { mutableIntStateOf(0) }
    var flipH by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(MediaFilterPreset.ORIGINAL) }
    var cropRatio by remember { mutableStateOf<Float?>(null) } // null = original
    var tab by remember { mutableIntStateOf(1) } // 0: Lọc, 1: Cắt/Xoay, 2: Vẽ, 3: Chữ/Emoji
    var brushColor by remember { mutableStateOf(Color(0xFF22D3EE)) }
    var brushWidth by remember { mutableFloatStateOf(10f) }
    val strokes = remember { mutableStateListOf<DrawStroke>() }
    var currentStroke by remember { mutableStateOf<DrawStroke?>(null) }
    val overlays = remember { mutableStateListOf<StickerOverlayItem>() }
    var textDraft by remember { mutableStateOf("") }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(sourceUri) {
        baseBitmap = withContext(Dispatchers.IO) { loadOrientedBitmap(context, sourceUri, 1600) }
    }

    val displayBitmap = remember(baseBitmap, rotationDeg, flipH) {
        baseBitmap?.let { src ->
            val rot = rotateBitmap(src, rotationDeg.toFloat())
            if (flipH) {
                val m = Matrix().apply { postScale(-1f, 1f, rot.width / 2f, rot.height / 2f) }
                Bitmap.createBitmap(rot, 0, 0, rot.width, rot.height, m, true)
            } else rot
        }
    }
    val activeAspect = cropRatio ?: displayBitmap?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: 1f

    Dialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060911))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss, enabled = !exporting) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng", tint = Color.White)
                }
                Text("Chỉnh sửa ảnh", color = Color.White, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onSkip, enabled = !exporting) {
                        Text("Bỏ qua", color = Color.White.copy(alpha = 0.8f))
                    }
                    Button(
                        enabled = displayBitmap != null && !exporting,
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            val bmp = displayBitmap ?: return@Button
                            exporting = true
                            scope.launch {
                                val outUri = withContext(Dispatchers.IO) {
                                    runCatching {
                                        // Apply crop ratio
                                        val targetRatio = activeAspect
                                        val srcRatio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                                        val (cw, ch, cx, cy) = if (srcRatio > targetRatio) {
                                            val nw = (bmp.height * targetRatio).roundToInt().coerceIn(1, bmp.width)
                                            listOf(nw, bmp.height, (bmp.width - nw) / 2, 0)
                                        } else {
                                            val nh = (bmp.width / targetRatio).roundToInt().coerceIn(1, bmp.height)
                                            listOf(bmp.width, nh, 0, (bmp.height - nh) / 2)
                                        }
                                        val cropped = Bitmap.createBitmap(bmp, cx, cy, cw, ch)
                                        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
                                        val canvas = Canvas(out)
                                        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                                            if (filter != MediaFilterPreset.ORIGINAL) {
                                                colorFilter = ColorMatrixColorFilter(buildAndroidColorMatrix(filter))
                                            }
                                        }
                                        canvas.drawBitmap(cropped, 0f, 0f, paint)
                                        if (cropped !== bmp) cropped.recycle()

                                        val sx = cw.toFloat() / canvasSize.width.coerceAtLeast(1)
                                        val sy = ch.toFloat() / canvasSize.height.coerceAtLeast(1)

                                        // Bake freehand strokes
                                        strokes.forEach { st ->
                                            if (st.points.size >= 2) {
                                                val p = Path().apply {
                                                    moveTo(st.points[0].x * sx, st.points[0].y * sy)
                                                    for (k in 1 until st.points.size) {
                                                        lineTo(st.points[k].x * sx, st.points[k].y * sy)
                                                    }
                                                }
                                                val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                                    color = st.color.toArgb()
                                                    style = Paint.Style.STROKE
                                                    strokeWidth = st.width * ((sx + sy) / 2f)
                                                    strokeCap = Paint.Cap.ROUND
                                                    strokeJoin = Paint.Join.ROUND
                                                }
                                                canvas.drawPath(p, sp)
                                            }
                                        }

                                        // Bake text & emoji overlays
                                        overlays.forEach { ov ->
                                            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                                color = ov.color.toArgb()
                                                textSize = (if (ov.isEmoji) 54f else 34f) * ((sx + sy) / 2f)
                                                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                                                textAlign = Paint.Align.CENTER
                                                if (!ov.isEmoji) setShadowLayer(8f, 0f, 2f, android.graphics.Color.argb(200, 0, 0, 0))
                                            }
                                            canvas.drawText(
                                                ov.text,
                                                cw / 2f + ov.offset.x * sx,
                                                ch / 2f + ov.offset.y * sy,
                                                tp
                                            )
                                        }

                                        val file = File(context.cacheDir, "zager_edit_${System.currentTimeMillis()}.jpg")
                                        file.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                                        out.recycle()
                                        Uri.fromFile(file)
                                    }.getOrNull()
                                }
                                exporting = false
                                onDone(outUri ?: sourceUri)
                            }
                        }
                    ) { Text(if (exporting) "..." else "Xong") }
                }
            }

            // Preview Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (displayBitmap == null) {
                    CircularProgressIndicator(color = Color(0xFF22D3EE))
                } else {
                    Box(
                        modifier = Modifier
                            .aspectRatio(activeAspect.coerceIn(0.4f, 2.5f))
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                            .onSizeChanged { canvasSize = it }
                            .then(
                                if (tab == 2) {
                                    Modifier.pointerInput(brushColor, brushWidth) {
                                        detectDragGestures(
                                            onDragStart = { start -> currentStroke = DrawStroke(listOf(start), brushColor, brushWidth) },
                                            onDragEnd = {
                                                currentStroke?.let { strokes.add(it) }
                                                currentStroke = null
                                            },
                                            onDragCancel = { currentStroke = null }
                                        ) { change, _ ->
                                            change.consume()
                                            currentStroke = currentStroke?.let { it.copy(points = it.points + change.position) }
                                        }
                                    }
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.foundation.Image(
                            bitmap = displayBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            colorFilter = buildComposeColorFilter(filter),
                            modifier = Modifier.fillMaxSize()
                        )
                        ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                            (strokes + listOfNotNull(currentStroke)).forEach { st ->
                                if (st.points.size >= 2) {
                                    val path = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(st.points[0].x, st.points[0].y)
                                        for (k in 1 until st.points.size) {
                                            lineTo(st.points[k].x, st.points[k].y)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = st.color,
                                        style = Stroke(width = st.width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                        overlays.forEachIndexed { i, ov ->
                            Text(
                                text = ov.text,
                                color = ov.color,
                                fontSize = if (ov.isEmoji) 44.sp else 26.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .offset { IntOffset(ov.offset.x.roundToInt(), ov.offset.y.roundToInt()) }
                                    .pointerInput(ov.text, i) {
                                        detectDragGestures { change, drag ->
                                            change.consume()
                                            val cur = overlays.getOrNull(i) ?: return@detectDragGestures
                                            overlays[i] = cur.copy(offset = cur.offset + drag)
                                        }
                                    }
                            )
                        }
                    }
                }
            }

            // Tool controls
            Surface(
                color = Color(0xFF0F172A),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (tab) {
                        0 -> {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MediaFilterPreset.entries.forEach { preset ->
                                    FilterChip(
                                        selected = filter == preset,
                                        onClick = { filter = preset },
                                        label = { Text(preset.label) }
                                    )
                                }
                            }
                        }
                        1 -> {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(null to "Gốc", 1f to "1:1", 4f / 5f to "4:5", 16f / 9f to "16:9", 9f / 16f to "9:16").forEach { (r, label) ->
                                    FilterChip(selected = cropRatio == r, onClick = { cropRatio = r }, label = { Text(label) })
                                }
                                FilledTonalIconButton(onClick = { rotationDeg = (rotationDeg + 90) % 360 }) {
                                    Icon(Icons.Rounded.RotateRight, contentDescription = "Xoay 90°")
                                }
                                FilterChip(
                                    selected = flipH,
                                    onClick = { flipH = !flipH },
                                    label = { Text("⇄ Lật") }
                                )
                            }
                        }
                        2 -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(Color(0xFF22D3EE), Color.White, Color(0xFFEF4444), Color(0xFFFACC15), Color(0xFF22C55E), Color(0xFFEC4899), Color.Black).forEach { col ->
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(col)
                                            .border(if (brushColor == col) 2.5.dp else 1.dp, Color.White, CircleShape)
                                            .clickable { brushColor = col }
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                IconButton(enabled = strokes.isNotEmpty(), onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }) {
                                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Hoàn tác", tint = Color.White)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Nét", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                Slider(value = brushWidth, onValueChange = { brushWidth = it }, valueRange = 4f..28f, modifier = Modifier.weight(1f))
                            }
                        }
                        3 -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = textDraft,
                                    onValueChange = { textDraft = it },
                                    placeholder = { Text("Chèn chữ lên ảnh...") },
                                    singleLine = true,
                                    shape = SoftGlassFieldShape,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    enabled = textDraft.isNotBlank(),
                                    onClick = {
                                        overlays.add(StickerOverlayItem(textDraft.trim(), false, Offset.Zero, brushColor))
                                        textDraft = ""
                                    }
                                ) { Text("Thêm") }
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("😂", "❤️", "🔥", "✨", "😍", "😎", "🎉", "👍", "💯", "🥳").forEach { em ->
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f),
                                        modifier = Modifier.clickable { overlays.add(StickerOverlayItem(em, true, Offset.Zero)) }
                                    ) {
                                        Text(em, fontSize = 20.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp))
                                    }
                                }
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf("Bộ lọc", "Cắt/Xoay", "Vẽ tay", "Chữ/Emoji").forEachIndexed { idx, label ->
                            TextButton(onClick = { tab = idx }) {
                                Text(
                                    label,
                                    color = if (tab == idx) Color(0xFF22D3EE) else Color.White.copy(alpha = 0.65f),
                                    fontWeight = if (tab == idx) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Fast Video Editor before posting/sending:
 * Lossless MP4 Trim + Mute via native MediaExtractor/MediaMuxer (<1s, 0 extra APK size),
 * plus live filter / brightness / contrast / overlay text preview baked into 0ms thumbnail JPEG.
 */
@Composable
fun VideoEditorDialog(
    sourceUri: Uri,
    onDone: (editedVideoUri: Uri, bakedThumbFile: File?, overlayCaption: String) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var durationMs by remember(sourceUri) { mutableLongStateOf(0L) }
    var trimRange by remember(sourceUri) { mutableStateOf(0f..1f) }
    var muteAudio by remember { mutableStateOf(false) }
    var rotationDeg by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf(MediaFilterPreset.ORIGINAL) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var overlayText by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    LaunchedEffect(sourceUri) {
        durationMs = withContext(Dispatchers.IO) { VideoTrimmer.getDurationMs(context, sourceUri) }
    }

    val startMs = (durationMs * trimRange.start).toLong()
    val endMs = (durationMs * trimRange.endInclusive).toLong()

    // Loop preview inside selected trim range
    LaunchedEffect(videoViewRef, startMs, endMs, muteAudio) {
        while (true) {
            delay(250)
            val vv = videoViewRef ?: continue
            runCatching {
                if (durationMs > 0L && vv.isPlaying && vv.currentPosition >= endMs) {
                    vv.seekTo(startMs.toInt())
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF060911))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss, enabled = !exporting) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng", tint = Color.White)
                }
                Text("Chỉnh sửa video", color = Color.White, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onSkip, enabled = !exporting) {
                        Text("Bỏ qua", color = Color.White.copy(alpha = 0.8f))
                    }
                    Button(
                        enabled = !exporting,
                        shape = RoundedCornerShape(12.dp),
                        onClick = {
                            exporting = true
                            scope.launch {
                                val needsTrim = (durationMs > 0L && (trimRange.start > 0.01f || trimRange.endInclusive < 0.99f)) || muteAudio || rotationDeg != 0
                                val trimmedFile = if (needsTrim) {
                                    VideoTrimmer.trimAndMute(context, sourceUri, startMs, endMs, muteAudio, extraRotationDeg = rotationDeg)
                                } else null
                                val finalUri = trimmedFile?.let { Uri.fromFile(it) } ?: sourceUri
                                val cm = if (filter != MediaFilterPreset.ORIGINAL || brightness != 0f || contrast != 1f) {
                                    buildAndroidColorMatrix(filter, brightness, contrast)
                                } else null
                                val thumb = VideoTrimmer.buildEditedVideoThumbnail(context, finalUri, 0L, cm, overlayText)
                                exporting = false
                                onDone(finalUri, thumb, overlayText.trim())
                            }
                        }
                    ) { Text(if (exporting) "Đang xuất..." else "Xong") }
                }
            }

            // Video preview with live filter tint & overlay text
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            setVideoURI(sourceUri)
                            setOnPreparedListener { mp ->
                                mp.isLooping = true
                                val vol = if (muteAudio) 0f else 1f
                                mp.setVolume(vol, vol)
                                start()
                            }
                            videoViewRef = this
                        }
                    },
                    update = { vv ->
                        runCatching {
                            val field = VideoView::class.java.getDeclaredField("mMediaPlayer")
                            field.isAccessible = true
                            val mp = field.get(vv) as? android.media.MediaPlayer
                            val vol = if (muteAudio) 0f else 1f
                            mp?.setVolume(vol, vol)
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = rotationDeg.toFloat() }
                )
                // Soft live tint preview matching filter/brightness
                val overlayTint = when (filter) {
                    MediaFilterPreset.BW -> Color.Gray.copy(alpha = 0.45f)
                    MediaFilterPreset.WARM -> Color(0xFFFFA726).copy(alpha = 0.14f)
                    MediaFilterPreset.COOL -> Color(0xFF38BDF8).copy(alpha = 0.14f)
                    MediaFilterPreset.VINTAGE -> Color(0xFFD97706).copy(alpha = 0.18f)
                    else -> Color.Transparent
                }
                if (overlayTint != Color.Transparent) {
                    Box(Modifier.fillMaxSize().background(overlayTint))
                }
                if (overlayText.isNotBlank()) {
                    Text(
                        text = overlayText,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 26.dp, start = 16.dp, end = 16.dp)
                            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Surface(
                color = Color(0xFF0F172A),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = if (durationMs > 0L) "✂️ Cắt: ${startMs / 1000}s → ${endMs / 1000}s (${(endMs - startMs) / 1000}s)" else "✂️ Đang đọc thời lượng...",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalIconButton(onClick = { rotationDeg = (rotationDeg + 90) % 360 }) {
                                Icon(Icons.Rounded.RotateRight, contentDescription = "Xoay video 90°")
                            }
                            FilterChip(
                                selected = muteAudio,
                                onClick = { muteAudio = !muteAudio },
                                label = { Text(if (muteAudio) "🔇 Tắt" else "🔊 Tiếng") }
                            )
                        }
                    }
                    RangeSlider(
                        value = trimRange,
                        onValueChange = { r ->
                            if (r.endInclusive - r.start >= 0.05f) trimRange = r
                        },
                        valueRange = 0f..1f
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MediaFilterPreset.entries.forEach { preset ->
                            FilterChip(selected = filter == preset, onClick = { filter = preset }, label = { Text(preset.label) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sáng", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -0.3f..0.3f, modifier = Modifier.weight(1f))
                        Text("Tương phản", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.7f..1.4f, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = overlayText,
                        onValueChange = { if (it.length <= 60) overlayText = it },
                        placeholder = { Text("Chữ / chú thích hiển thị trên thumbnail & bài đăng...") },
                        singleLine = true,
                        shape = SoftGlassFieldShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
