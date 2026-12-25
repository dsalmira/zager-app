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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RotateRight
import com.zager.app.ui.theme.LocalZagerColors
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

private fun loadOrientedBitmap(context: Context, uri: Uri, maxDim: Int = 2048): Bitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth / sample, bounds.outHeight / sample) > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val m = Matrix()
        var needsTransform = true
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> { m.setRotate(180f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.setRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.setRotate(-90f)
            else -> needsTransform = false
        }
        if (!needsTransform) raw else {
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
                if (it !== raw) raw.recycle()
            }
        }
    }.getOrNull()
}

private fun rotateAndFlipBitmap(src: Bitmap, degrees: Float, flipH: Boolean = false): Bitmap {
    val normDeg = ((degrees % 360f) + 360f) % 360f
    if (normDeg == 0f && !flipH) return src
    val m = Matrix()
    if (flipH) m.postScale(-1f, 1f, src.width / 2f, src.height / 2f)
    if (normDeg != 0f) m.postRotate(normDeg)
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
}

/** Fast API-26+ blur backdrop by downscaling + 2-pass box blur + bilinear upscale. */
private fun buildBlurBackdropBitmap(src: Bitmap): Bitmap {
    val smallW = 36
    val smallH = (smallW * (src.height.toFloat() / src.width.coerceAtLeast(1))).roundToInt().coerceIn(20, 64)
    val tiny = Bitmap.createScaledBitmap(src, smallW, smallH, true)
    val pixels = IntArray(smallW * smallH)
    val temp = IntArray(smallW * smallH)
    tiny.getPixels(pixels, 0, smallW, 0, 0, smallW, smallH)
    val radius = 2
    repeat(2) {
        // Horizontal pass
        for (y in 0 until smallH) {
            for (x in 0 until smallW) {
                var r = 0; var g = 0; var b = 0; var cnt = 0
                for (k in -radius..radius) {
                    val nx = (x + k).coerceIn(0, smallW - 1)
                    val c = pixels[y * smallW + nx]
                    r += (c shr 16) and 0xFF
                    g += (c shr 8) and 0xFF
                    b += c and 0xFF
                    cnt++
                }
                temp[y * smallW + x] = (0xFF shl 24) or ((r / cnt) shl 16) or ((g / cnt) shl 8) or (b / cnt)
            }
        }
        // Vertical pass
        for (y in 0 until smallH) {
            for (x in 0 until smallW) {
                var r = 0; var g = 0; var b = 0; var cnt = 0
                for (k in -radius..radius) {
                    val ny = (y + k).coerceIn(0, smallH - 1)
                    val c = temp[ny * smallW + x]
                    r += (c shr 16) and 0xFF
                    g += (c shr 8) and 0xFF
                    b += c and 0xFF
                    cnt++
                }
                pixels[y * smallW + x] = (0xFF shl 24) or ((r / cnt) shl 16) or ((g / cnt) shl 8) or (b / cnt)
            }
        }
    }
    tiny.setPixels(pixels, 0, smallW, 0, 0, smallW, smallH)
    return tiny
}

private enum class FitBgMode(val label: String) {
    BLUR("Nền mờ"),
    BLACK("Đen"),
    WHITE("Trắng"),
    ACCENT("Màu nhấn"),
    TRANSPARENT("Trong")
}

private fun clampCropPan(
    pan: Offset,
    bmpW: Int,
    bmpH: Int,
    frameW: Float,
    frameH: Float,
    zoom: Float,
    isFit: Boolean
): Offset {
    if (frameW <= 1f || frameH <= 1f || bmpW <= 0 || bmpH <= 0) return Offset.Zero
    val baseScale = if (isFit) {
        minOf(frameW / bmpW.toFloat(), frameH / bmpH.toFloat())
    } else {
        maxOf(frameW / bmpW.toFloat(), frameH / bmpH.toFloat())
    }
    val dispW = bmpW * baseScale * zoom
    val dispH = bmpH * baseScale * zoom
    val maxX = ((dispW - frameW) / 2f).coerceAtLeast(0f)
    val maxY = ((dispH - frameH) / 2f).coerceAtLeast(0f)
    return Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
}

@Composable
private fun RuleOfThirdsGrid(color: Color = Color.White.copy(alpha = 0.34f)) {
    ComposeCanvas(modifier = Modifier.fillMaxSize()) {
        val sw = 1.dp.toPx()
        drawLine(color, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), strokeWidth = sw)
        drawLine(color, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), strokeWidth = sw)
        drawLine(color, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), strokeWidth = sw)
        drawLine(color, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), strokeWidth = sw)
    }
}

/**
 * Interactive Pan + Pinch/Slider Zoom + Crop/Fit (Blur/Color/Transparent BG) +
 * Rotate 90° + Flip H + 3x3 Grid + Double-tap Reset + Live Avatar Mini Previews.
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
    val zc = LocalZagerColors.current
    var baseBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var rotationDeg by remember { mutableIntStateOf(0) }
    var flipH by remember { mutableStateOf(false) }
    var isFit by remember { mutableStateOf(false) }
    var fitBgMode by remember { mutableStateOf(FitBgMode.BLUR) }
    var showGrid by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var frameSize by remember { mutableStateOf(IntSize.Zero) }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(sourceUri) {
        val loaded = withContext(Dispatchers.IO) { loadOrientedBitmap(context, sourceUri, 2048) }
        baseBitmap = loaded
    }

    val displayBitmap = remember(baseBitmap, rotationDeg, flipH) {
        baseBitmap?.let { rotateAndFlipBitmap(it, rotationDeg.toFloat(), flipH) }
    }
    DisposableEffect(displayBitmap) {
        val cur = displayBitmap
        onDispose {
            if (cur != null && cur !== baseBitmap && !cur.isRecycled) {
                cur.recycle()
            }
        }
    }
    val blurBackdrop = remember(displayBitmap) {
        displayBitmap?.let { runCatching { buildBlurBackdropBitmap(it) }.getOrNull() }
    }
    DisposableEffect(blurBackdrop) {
        val cur = blurBackdrop
        onDispose {
            if (cur != null && !cur.isRecycled) cur.recycle()
        }
    }
    val hasAlpha = remember(baseBitmap) { baseBitmap?.hasAlpha() == true }
    val bgModes = remember(hasAlpha) {
        if (hasAlpha) FitBgMode.entries else FitBgMode.entries.filterNot { it == FitBgMode.TRANSPARENT }
    }

    LaunchedEffect(displayBitmap, frameSize, isFit, zoom) {
        val bmp = displayBitmap ?: return@LaunchedEffect
        pan = clampCropPan(pan, bmp.width, bmp.height, frameSize.width.toFloat(), frameSize.height.toFloat(), zoom, isFit)
    }

    val activeAccentInt = zc.accent.toArgb()

    Dialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF070B14))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onDismiss, enabled = !exporting) {
                    Icon(Icons.Rounded.Close, contentDescription = "Hủy", tint = Color.White)
                }
                Text(
                    mode.label,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showGrid = !showGrid }, enabled = !exporting) {
                        Icon(
                            Icons.Rounded.GridOn,
                            contentDescription = "Lưới 3x3",
                            tint = if (showGrid) zc.accent else Color.White.copy(alpha = 0.6f)
                        )
                    }
                    IconButton(
                        onClick = {
                            flipH = !flipH
                            pan = Offset.Zero
                        },
                        enabled = !exporting
                    ) {
                        Icon(
                            Icons.Rounded.Flip,
                            contentDescription = "Lật ngang",
                            tint = if (flipH) zc.accent else Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            rotationDeg = (rotationDeg + 90) % 360
                            pan = Offset.Zero
                        },
                        enabled = !exporting
                    ) {
                        Icon(Icons.Rounded.RotateRight, contentDescription = "Xoay 90°", tint = Color.White)
                    }
                }
            }

            // Center crop stage + optional mini Avatar previews
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(if (mode == CropMode.WALLPAPER) 0.68f else 0.88f)
                        .aspectRatio(mode.aspectRatio)
                        .clip(if (mode.isCircle) CircleShape else RoundedCornerShape(18.dp))
                        .background(
                            when {
                                !isFit -> Color.Black
                                fitBgMode == FitBgMode.WHITE -> Color.White
                                fitBgMode == FitBgMode.ACCENT -> zc.accent
                                fitBgMode == FitBgMode.TRANSPARENT -> Color(0xFF1E293B)
                                else -> Color.Black
                            }
                        )
                        .border(2.dp, zc.accent.copy(alpha = 0.85f), if (mode.isCircle) CircleShape else RoundedCornerShape(18.dp))
                        .onSizeChanged { frameSize = it }
                        .pointerInput(displayBitmap, isFit, frameSize) {
                            detectTapGestures(
                                onDoubleTap = {
                                    zoom = 1f
                                    pan = Offset.Zero
                                }
                            )
                        }
                        .pointerInput(displayBitmap, isFit, frameSize) {
                            detectTransformGestures { _, panChange, zoomChange, _ ->
                                val bmp = displayBitmap ?: return@detectTransformGestures
                                val nextZoom = (zoom * zoomChange).coerceIn(1f, 4f)
                                zoom = nextZoom
                                pan = clampCropPan(
                                    pan + panChange,
                                    bmp.width,
                                    bmp.height,
                                    frameSize.width.toFloat(),
                                    frameSize.height.toFloat(),
                                    nextZoom,
                                    isFit
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (displayBitmap == null) {
                        CircularProgressIndicator(color = zc.accent)
                    } else {
                        if (isFit && fitBgMode == FitBgMode.BLUR && blurBackdrop != null) {
                            androidx.compose.foundation.Image(
                                bitmap = blurBackdrop.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.16f)))
                        }
                        androidx.compose.foundation.Image(
                            bitmap = displayBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = if (isFit) ContentScale.Fit else ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = pan.x
                                    translationY = pan.y
                                }
                        )
                        if (showGrid) {
                            RuleOfThirdsGrid()
                        }
                    }
                }

                // Live compact Avatar previews (circle + rounded square)
                if (mode == CropMode.AVATAR && displayBitmap != null) {
                    val fw = frameSize.width.coerceAtLeast(1).toFloat()
                    val fh = frameSize.height.coerceAtLeast(1).toFloat()
                    Spacer(Modifier.height(14.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        listOf(true to "Tròn", false to "Bo góc").forEach { (circle, lbl) ->
                            val prevPx = with(androidx.compose.ui.platform.LocalDensity.current) { 44.dp.toPx() }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(if (circle) CircleShape else RoundedCornerShape(12.dp))
                                        .background(
                                            when {
                                                !isFit -> Color.Black
                                                fitBgMode == FitBgMode.WHITE -> Color.White
                                                fitBgMode == FitBgMode.ACCENT -> zc.accent
                                                fitBgMode == FitBgMode.TRANSPARENT -> Color(0xFF1E293B)
                                                else -> Color.Black
                                            }
                                        )
                                        .border(1.dp, Color.White.copy(alpha = 0.25f), if (circle) CircleShape else RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isFit && fitBgMode == FitBgMode.BLUR && blurBackdrop != null) {
                                        androidx.compose.foundation.Image(
                                            bitmap = blurBackdrop.asImageBitmap(),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    androidx.compose.foundation.Image(
                                        bitmap = displayBitmap.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = if (isFit) ContentScale.Fit else ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer {
                                                scaleX = zoom
                                                scaleY = zoom
                                                translationX = pan.x * (prevPx / fw)
                                                translationY = pan.y * (prevPx / fh)
                                            }
                                    )
                                }
                                Text(lbl, color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Bottom controls sheet
            Surface(
                color = Color(0xFF0F172A),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Mode toggle: Crop vs Fit (keep whole photo)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = !isFit,
                            onClick = { isFit = false },
                            leadingIcon = { Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Lấp đầy", fontSize = 12.sp) }
                        )
                        FilterChip(
                            selected = isFit,
                            onClick = { isFit = true },
                            leadingIcon = { Icon(Icons.Rounded.FitScreen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Giữ trọn ảnh", fontSize = 12.sp) }
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { zoom = 1f; pan = Offset.Zero },
                            enabled = zoom != 1f || pan != Offset.Zero,
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Đặt lại", fontSize = 12.sp)
                        }
                    }

                    // Fit background chips
                    if (isFit) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            bgModes.forEach { bg ->
                                FilterChip(
                                    selected = fitBgMode == bg,
                                    onClick = { fitBgMode = bg },
                                    label = { Text(bg.label, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

                    // Zoom slider
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Phóng to", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelMedium)
                        Slider(
                            value = zoom,
                            onValueChange = { nextZoom ->
                                zoom = nextZoom
                                displayBitmap?.let { bmp ->
                                    pan = clampCropPan(
                                        pan,
                                        bmp.width,
                                        bmp.height,
                                        frameSize.width.toFloat(),
                                        frameSize.height.toFloat(),
                                        nextZoom,
                                        isFit
                                    )
                                }
                            },
                            valueRange = 1f..4f,
                            colors = SliderDefaults.colors(thumbColor = zc.accent, activeTrackColor = zc.accent),
                            modifier = Modifier.weight(1f)
                        )
                        Text("%.1fx".format(zoom), color = zc.accent, style = MaterialTheme.typography.labelMedium)
                    }

                    Text(
                        "Kéo để căn khung · Chụm 2 ngón phóng to · Chạm đúp để đặt lại",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 11.sp
                    )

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
                            colors = ButtonDefaults.buttonColors(containerColor = zc.accent, contentColor = zc.onAccent),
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
                                            val keepAlpha = isFit && fitBgMode == FitBgMode.TRANSPARENT && bmp.hasAlpha()
                                            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                            val canvas = Canvas(out)
                                            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

                                            if (!keepAlpha) {
                                                when {
                                                    isFit && fitBgMode == FitBgMode.BLUR && blurBackdrop != null && !blurBackdrop.isRecycled -> {
                                                        val bScale = maxOf(outW.toFloat() / blurBackdrop.width, outH.toFloat() / blurBackdrop.height)
                                                        val bm = Matrix().apply {
                                                            postTranslate(-blurBackdrop.width / 2f, -blurBackdrop.height / 2f)
                                                            postScale(bScale, bScale)
                                                            postTranslate(outW / 2f, outH / 2f)
                                                        }
                                                        canvas.drawBitmap(blurBackdrop, bm, paint)
                                                        canvas.drawColor(android.graphics.Color.argb(40, 0, 0, 0))
                                                    }
                                                    isFit && fitBgMode == FitBgMode.WHITE -> canvas.drawColor(android.graphics.Color.WHITE)
                                                    isFit && fitBgMode == FitBgMode.ACCENT -> canvas.drawColor(activeAccentInt)
                                                    else -> canvas.drawColor(android.graphics.Color.BLACK)
                                                }
                                            }

                                            val fw = frameSize.width.coerceAtLeast(1).toFloat()
                                            val fh = frameSize.height.coerceAtLeast(1).toFloat()
                                            val baseScale = if (isFit) {
                                                minOf(outW.toFloat() / bmp.width, outH.toFloat() / bmp.height)
                                            } else {
                                                maxOf(outW.toFloat() / bmp.width, outH.toFloat() / bmp.height)
                                            }
                                            val totalScale = baseScale * zoom
                                            val clampedPan = clampCropPan(pan, bmp.width, bmp.height, fw, fh, zoom, isFit)
                                            val dx = clampedPan.x * (outW / fw)
                                            val dy = clampedPan.y * (outH / fh)

                                            val m = Matrix().apply {
                                                postTranslate(-bmp.width / 2f, -bmp.height / 2f)
                                                postScale(totalScale, totalScale)
                                                postTranslate(outW / 2f + dx, outH / 2f + dy)
                                            }
                                            canvas.drawBitmap(bmp, m, paint)

                                            val ext = if (keepAlpha) "png" else "jpg"
                                            val file = File(context.cacheDir, "zager_crop_${System.currentTimeMillis()}.$ext")
                                            file.outputStream().use {
                                                if (keepAlpha) out.compress(Bitmap.CompressFormat.PNG, 100, it)
                                                else out.compress(Bitmap.CompressFormat.JPEG, 92, it)
                                            }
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
}

private data class DrawStroke(val points: List<Offset>, val color: Color, val width: Float)
private data class StickerOverlayItem(
    val text: String,
    val isEmoji: Boolean,
    val offset: Offset,
    val color: Color = Color.White,
    val scale: Float = 1f
)

/**
 * Full-featured Image Editor before posting/sending:
 * Interactive pan/zoom inside crop ratio, Rotate 90°, Flip H, Color Filters + Brightness/Contrast,
 * Freehand Drawing (+Undo), Draggable/Resizable/Deletable Text & Emoji Stickers.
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
    val zc = LocalZagerColors.current
    var baseBitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var rotationDeg by remember { mutableIntStateOf(0) }
    var flipH by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(MediaFilterPreset.ORIGINAL) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var cropRatio by remember { mutableStateOf<Float?>(null) } // null = original
    var cropZoom by remember { mutableFloatStateOf(1f) }
    var cropPan by remember { mutableStateOf(Offset.Zero) }
    var tab by remember { mutableIntStateOf(1) } // 0: Lọc, 1: Cắt/Xoay, 2: Vẽ, 3: Chữ/Emoji
    var brushColor by remember { mutableStateOf(Color(0xFF22D3EE)) }
    var brushWidth by remember { mutableFloatStateOf(10f) }
    val strokes = remember { mutableStateListOf<DrawStroke>() }
    var currentStroke by remember { mutableStateOf<DrawStroke?>(null) }
    val overlays = remember { mutableStateListOf<StickerOverlayItem>() }
    var selectedOverlayIdx by remember { mutableStateOf<Int?>(null) }
    var textDraft by remember { mutableStateOf("") }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var exporting by remember { mutableStateOf(false) }

    LaunchedEffect(sourceUri) {
        baseBitmap = withContext(Dispatchers.IO) { loadOrientedBitmap(context, sourceUri, 2048) }
    }

    val displayBitmap = remember(baseBitmap, rotationDeg, flipH) {
        baseBitmap?.let { rotateAndFlipBitmap(it, rotationDeg.toFloat(), flipH) }
    }
    DisposableEffect(displayBitmap) {
        val cur = displayBitmap
        onDispose {
            if (cur != null && cur !== baseBitmap && !cur.isRecycled) cur.recycle()
        }
    }
    val activeAspect = cropRatio ?: displayBitmap?.let { it.width.toFloat() / it.height.coerceAtLeast(1) } ?: 1f

    LaunchedEffect(displayBitmap, canvasSize, activeAspect, cropZoom) {
        val bmp = displayBitmap ?: return@LaunchedEffect
        cropPan = clampCropPan(cropPan, bmp.width, bmp.height, canvasSize.width.toFloat(), canvasSize.height.toFloat(), cropZoom, isFit = false)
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
                        colors = ButtonDefaults.buttonColors(containerColor = zc.accent, contentColor = zc.onAccent),
                        onClick = {
                            val bmp = displayBitmap ?: return@Button
                            exporting = true
                            scope.launch {
                                val outUri = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val keepAlpha = bmp.hasAlpha()
                                        val targetRatio = activeAspect.coerceIn(0.4f, 2.5f)
                                        val srcRatio = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                                        val (outW, outH) = if (srcRatio > targetRatio) {
                                            val nw = (bmp.height * targetRatio).roundToInt().coerceIn(1, bmp.width)
                                            nw to bmp.height
                                        } else {
                                            val nh = (bmp.width / targetRatio).roundToInt().coerceIn(1, bmp.height)
                                            bmp.width to nh
                                        }
                                        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                                        val canvas = Canvas(out)
                                        if (!keepAlpha) canvas.drawColor(android.graphics.Color.BLACK)

                                        val fw = canvasSize.width.coerceAtLeast(1).toFloat()
                                        val fh = canvasSize.height.coerceAtLeast(1).toFloat()
                                        val baseScale = maxOf(outW.toFloat() / bmp.width, outH.toFloat() / bmp.height)
                                        val totalScale = baseScale * cropZoom
                                        val clampedPan = clampCropPan(cropPan, bmp.width, bmp.height, fw, fh, cropZoom, isFit = false)
                                        val dx = clampedPan.x * (outW / fw)
                                        val dy = clampedPan.y * (outH / fh)

                                        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                                            if (filter != MediaFilterPreset.ORIGINAL || brightness != 0f || contrast != 1f) {
                                                colorFilter = ColorMatrixColorFilter(buildAndroidColorMatrix(filter, brightness, contrast))
                                            }
                                        }
                                        val m = Matrix().apply {
                                            postTranslate(-bmp.width / 2f, -bmp.height / 2f)
                                            postScale(totalScale, totalScale)
                                            postTranslate(outW / 2f + dx, outH / 2f + dy)
                                        }
                                        canvas.drawBitmap(bmp, m, paint)

                                        val sx = outW.toFloat() / fw
                                        val sy = outH.toFloat() / fh
                                        val avgScale = (sx + sy) / 2f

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
                                                    strokeWidth = st.width * avgScale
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
                                                textSize = (if (ov.isEmoji) 54f else 34f) * ov.scale * avgScale
                                                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                                                textAlign = Paint.Align.CENTER
                                                if (!ov.isEmoji) setShadowLayer(8f, 0f, 2f, android.graphics.Color.argb(200, 0, 0, 0))
                                            }
                                            canvas.drawText(
                                                ov.text,
                                                outW / 2f + ov.offset.x * sx,
                                                outH / 2f + ov.offset.y * sy,
                                                tp
                                            )
                                        }

                                        val ext = if (keepAlpha) "png" else "jpg"
                                        val file = File(context.cacheDir, "zager_edit_${System.currentTimeMillis()}.$ext")
                                        file.outputStream().use {
                                            if (keepAlpha) out.compress(Bitmap.CompressFormat.PNG, 100, it)
                                            else out.compress(Bitmap.CompressFormat.JPEG, 92, it)
                                        }
                                        out.recycle()
                                        Uri.fromFile(file)
                                    }.getOrNull()
                                }
                                exporting = false
                                onDone(outUri ?: sourceUri)
                            }
                        }
                    ) { Text(if (exporting) "..." else "Xong", fontWeight = FontWeight.Bold) }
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
                    CircularProgressIndicator(color = zc.accent)
                } else {
                    Box(
                        modifier = Modifier
                            .aspectRatio(activeAspect.coerceIn(0.4f, 2.5f))
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                            .onSizeChanged { canvasSize = it }
                            .then(
                                when (tab) {
                                    1 -> Modifier
                                        .pointerInput(displayBitmap, canvasSize, activeAspect) {
                                            detectTapGestures(onDoubleTap = {
                                                cropZoom = 1f
                                                cropPan = Offset.Zero
                                            })
                                        }
                                        .pointerInput(displayBitmap, canvasSize, activeAspect) {
                                            detectTransformGestures { _, panChange, zoomChange, _ ->
                                                val bmp = displayBitmap ?: return@detectTransformGestures
                                                val nextZoom = (cropZoom * zoomChange).coerceIn(1f, 4f)
                                                cropZoom = nextZoom
                                                cropPan = clampCropPan(
                                                    cropPan + panChange,
                                                    bmp.width,
                                                    bmp.height,
                                                    canvasSize.width.toFloat(),
                                                    canvasSize.height.toFloat(),
                                                    nextZoom,
                                                    isFit = false
                                                )
                                            }
                                        }
                                    2 -> Modifier.pointerInput(brushColor, brushWidth) {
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
                                    else -> Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.foundation.Image(
                            bitmap = displayBitmap.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            colorFilter = buildComposeColorFilter(filter, brightness, contrast),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = cropZoom
                                    scaleY = cropZoom
                                    translationX = cropPan.x
                                    translationY = cropPan.y
                                }
                        )
                        if (tab == 1) {
                            RuleOfThirdsGrid()
                        }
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
                            val isSelected = selectedOverlayIdx == i && tab == 3
                            Text(
                                text = ov.text,
                                color = ov.color,
                                fontSize = ((if (ov.isEmoji) 44f else 26f) * ov.scale).sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .offset { IntOffset(ov.offset.x.roundToInt(), ov.offset.y.roundToInt()) }
                                    .then(
                                        if (isSelected) {
                                            Modifier
                                                .border(1.5.dp, zc.accent, RoundedCornerShape(8.dp))
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        } else Modifier
                                    )
                                    .clickable(enabled = tab == 3) { selectedOverlayIdx = i }
                                    .pointerInput(ov.text, i, overlays.size) {
                                        detectDragGestures { change, drag ->
                                            change.consume()
                                            selectedOverlayIdx = i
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
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Sáng", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = brightness,
                                    onValueChange = { brightness = it },
                                    valueRange = -0.35f..0.35f,
                                    colors = SliderDefaults.colors(thumbColor = zc.accent, activeTrackColor = zc.accent),
                                    modifier = Modifier.weight(1f)
                                )
                                Text("Tương phản", color = Color.White, style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = contrast,
                                    onValueChange = { contrast = it },
                                    valueRange = 0.65f..1.45f,
                                    colors = SliderDefaults.colors(thumbColor = zc.accent, activeTrackColor = zc.accent),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        1 -> {
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOf(null to "Gốc", 1f to "1:1", 4f / 5f to "4:5", 4f / 3f to "4:3", 16f / 9f to "16:9", 9f / 16f to "9:16").forEach { (r, label) ->
                                    FilterChip(
                                        selected = cropRatio == r,
                                        onClick = {
                                            cropRatio = r
                                            cropPan = Offset.Zero
                                        },
                                        label = { Text(label) }
                                    )
                                }
                                FilledTonalIconButton(onClick = { rotationDeg = (rotationDeg + 90) % 360; cropPan = Offset.Zero }) {
                                    Icon(Icons.Rounded.RotateRight, contentDescription = "Xoay 90°")
                                }
                                FilterChip(
                                    selected = flipH,
                                    onClick = { flipH = !flipH; cropPan = Offset.Zero },
                                    label = { Text("⇄ Lật") }
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Thu phóng", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
                                Slider(
                                    value = cropZoom,
                                    onValueChange = { nextZoom ->
                                        cropZoom = nextZoom
                                        displayBitmap?.let { bmp ->
                                            cropPan = clampCropPan(cropPan, bmp.width, bmp.height, canvasSize.width.toFloat(), canvasSize.height.toFloat(), nextZoom, isFit = false)
                                        }
                                    },
                                    valueRange = 1f..4f,
                                    colors = SliderDefaults.colors(thumbColor = zc.accent, activeTrackColor = zc.accent),
                                    modifier = Modifier.weight(1f)
                                )
                                Text("%.1fx".format(cropZoom), color = zc.accent, style = MaterialTheme.typography.labelSmall)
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
                            val selIdx = selectedOverlayIdx?.takeIf { it in overlays.indices }
                            if (selIdx != null) {
                                val selItem = overlays[selIdx]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text("Đang chọn: ${selItem.text.take(10)}", color = zc.accent, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                    FilledTonalIconButton(onClick = {
                                        overlays[selIdx] = selItem.copy(scale = (selItem.scale - 0.15f).coerceAtLeast(0.55f))
                                    }, modifier = Modifier.size(32.dp)) { Text("−", fontWeight = FontWeight.Bold) }
                                    FilledTonalIconButton(onClick = {
                                        overlays[selIdx] = selItem.copy(scale = (selItem.scale + 0.15f).coerceAtMost(2.5f))
                                    }, modifier = Modifier.size(32.dp)) { Text("+", fontWeight = FontWeight.Bold) }
                                    IconButton(onClick = {
                                        overlays.removeAt(selIdx)
                                        selectedOverlayIdx = null
                                    }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Xóa", tint = zc.danger)
                                    }
                                }
                            }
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
                                        selectedOverlayIdx = overlays.lastIndex
                                        textDraft = ""
                                    }
                                ) { Text("Thêm") }
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(Color.White, Color(0xFF22D3EE), Color(0xFFFACC15), Color(0xFFEF4444), Color(0xFF22C55E), Color(0xFFEC4899)).forEach { col ->
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(col)
                                            .border(if (brushColor == col) 2.dp else 1.dp, Color.White, CircleShape)
                                            .clickable {
                                                brushColor = col
                                                selIdx?.let { i ->
                                                    if (!overlays[i].isEmoji) overlays[i] = overlays[i].copy(color = col)
                                                }
                                            }
                                    )
                                }
                                listOf("😂", "❤️", "🔥", "✨", "😍", "😎", "🎉", "👍", "💯", "🥳").forEach { em ->
                                    Surface(
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.14f),
                                        modifier = Modifier.clickable {
                                            overlays.add(StickerOverlayItem(em, true, Offset.Zero))
                                            selectedOverlayIdx = overlays.lastIndex
                                        }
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
                                    color = if (tab == idx) zc.accent else Color.White.copy(alpha = 0.65f),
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
