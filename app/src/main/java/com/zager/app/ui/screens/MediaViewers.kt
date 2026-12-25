package com.zager.app.ui.screens

import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.zager.app.data.MessageReaction
import com.zager.app.data.MessageType
import com.zager.app.util.FileUtils
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SwipeToReplyBox(
    enabled: Boolean,
    onReply: () -> Unit,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var offsetX by remember { mutableFloatStateOf(0f) }
    var triggered by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.fillMaxWidth()
    ) {
        if (abs(offsetX) > 12f) {
            Box(
                modifier = Modifier
                    .align(if (offsetX >= 0f) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 12.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Reply,
                    contentDescription = "Trả lời",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .then(
                    if (!enabled) Modifier else Modifier.pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { triggered = false },
                            onHorizontalDrag = { _, dragAmount ->
                                offsetX = (offsetX + dragAmount).coerceIn(-160f, 160f)
                                if (!triggered && abs(offsetX) >= 110f) {
                                    triggered = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                            },
                            onDragEnd = {
                                if (triggered || abs(offsetX) >= 110f) onReply()
                                offsetX = 0f
                                triggered = false
                            },
                            onDragCancel = {
                                offsetX = 0f
                                triggered = false
                            }
                        )
                    }
                )
        ) {
            content()
        }
    }
}

data class ViewerGalleryImage(
    val url: String,
    val fileName: String,
    val mimeType: String = "image/jpeg"
)

@Composable
fun FullscreenImageViewerDialog(
    imageUrl: String,
    fileName: String,
    onDownload: () -> Unit,
    onDismiss: () -> Unit,
    gallery: List<ViewerGalleryImage> = emptyList(),
    initialIndex: Int = 0,
    onDownloadItem: ((ViewerGalleryImage) -> Unit)? = null
) {
    val items = remember(gallery, imageUrl, fileName) {
        if (gallery.isNotEmpty()) gallery else listOf(ViewerGalleryImage(imageUrl, fileName))
    }
    var currentIndex by remember(items, initialIndex) {
        mutableIntStateOf(initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
    }
    val activeItem = items[currentIndex]
    var scale by remember(currentIndex) { mutableFloatStateOf(1f) }
    var offset by remember(currentIndex) { mutableStateOf(Offset.Zero) }
    var dismissDragY by remember { mutableFloatStateOf(0f) }
    var swipeDragX by remember { mutableFloatStateOf(0f) }
    var viewSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val transformableState = rememberTransformableState { zoomChange, offsetChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        if (nextScale > 1.01f) {
            val maxX = ((viewSize.width * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
            val maxY = ((viewSize.height * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
            offset = Offset(
                (offset.x + offsetChange.x).coerceIn(-maxX, maxX),
                (offset.y + offsetChange.y).coerceIn(-maxY, maxY)
            )
        } else {
            offset = Offset.Zero
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = (1f - (dismissDragY / 650f)).coerceIn(0.3f, 1f)))
                .pointerInput(scale, currentIndex, items.size) {
                    if (scale <= 1.05f) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dismissDragY > 180f) onDismiss()
                                dismissDragY = 0f
                            },
                            onDragCancel = { dismissDragY = 0f }
                        ) { _, dragAmount ->
                            dismissDragY = (dismissDragY + dragAmount).coerceAtLeast(0f)
                        }
                    }
                }
                .pointerInput(scale, currentIndex, items.size) {
                    if (scale <= 1.05f && items.size > 1) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (swipeDragX < -100f && currentIndex < items.lastIndex) {
                                    currentIndex++
                                } else if (swipeDragX > 100f && currentIndex > 0) {
                                    currentIndex--
                                }
                                swipeDragX = 0f
                            },
                            onDragCancel = { swipeDragX = 0f }
                        ) { _, dragAmount ->
                            swipeDragX += dragAmount
                        }
                    }
                }
        ) {
            AsyncImage(
                model = activeItem.url,
                contentDescription = activeItem.fileName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentIndex) {
                        viewSize = size
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 3f
                                }
                            }
                        )
                    }
                    .transformable(state = transformableState)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x + if (scale <= 1.05f) swipeDragX * 0.35f else 0f,
                        translationY = offset.y + dismissDragY
                    )
            )
            ViewerTopBar(
                fileName = if (items.size > 1) "${activeItem.fileName} (${currentIndex + 1}/${items.size})" else activeItem.fileName,
                onDownload = {
                    if (onDownloadItem != null) onDownloadItem(activeItem) else onDownload()
                },
                onDismiss = onDismiss
            )
            if (items.size > 1) {
                if (currentIndex > 0) {
                    IconButton(
                        onClick = { currentIndex-- },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 10.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = "Ảnh trước", tint = Color.White)
                    }
                }
                if (currentIndex < items.lastIndex) {
                    IconButton(
                        onClick = { currentIndex++ },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Rounded.ChevronRight, contentDescription = "Ảnh sau", tint = Color.White)
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (scale > 1.05f) 74.dp else 24.dp)
                ) {
                    Text(
                        text = "${currentIndex + 1} / ${items.size}",
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
            if (scale > 1.05f) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 26.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable { scale = 1f; offset = Offset.Zero }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1fx • Chạm để đặt lại", scale),
                        color = Color.White,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun VideoThumbnailPreview(
    videoUrl: String,
    modifier: Modifier = Modifier,
    showCenterPlay: Boolean = true,
    showDurationBadge: Boolean = true
) {
    val context = LocalContext.current
    var thumbFile by remember(videoUrl) { mutableStateOf<File?>(null) }
    var durationMs by remember(videoUrl) { mutableStateOf(0L) }

    LaunchedEffect(videoUrl) {
        val result = FileUtils.getOrCreateVideoThumbnail(context, videoUrl)
        if (result != null) {
            thumbFile = result.first
            durationMs = result.second
        }
    }

    Box(
        modifier = modifier.background(Color(0xFF0F172A)),
        contentAlignment = Alignment.Center
    ) {
        val tf = thumbFile
        if (tf != null) {
            AsyncImage(
                model = tf,
                contentDescription = "Xem trước video",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (showCenterPlay) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(Color.Black.copy(alpha = 0.58f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Phát video",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        if (showDurationBadge && durationMs > 0L) {
            Text(
                text = formatMediaMillis(durationMs.toInt()),
                color = Color.White,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
fun FullscreenVideoPlayerDialog(
    videoUrl: String,
    fileName: String,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var playbackUri by remember(videoUrl) { mutableStateOf<Uri?>(Uri.parse(videoUrl)) }
    var triedCacheFallback by remember(videoUrl) { mutableStateOf(false) }
    var isBuffering by remember(videoUrl) { mutableStateOf(true) }
    var isDownloadingFallback by remember(videoUrl) { mutableStateOf(false) }
    var loadError by remember(videoUrl) { mutableStateOf<String?>(null) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var mediaPlayerRef by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var isPlaying by remember { mutableStateOf(true) }
    var playbackSpeed by remember { mutableStateOf(1f) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    var pendingResumeMs by remember(videoUrl) { mutableIntStateOf(0) }
    var isSeeking by remember { mutableStateOf(false) }
    var videoAspect by remember(videoUrl) { mutableFloatStateOf(0f) }

    val safeMp4Name = remember(fileName) {
        if (fileName.endsWith(".mp4", ignoreCase = true) ||
            fileName.endsWith(".webm", ignoreCase = true) ||
            fileName.endsWith(".mkv", ignoreCase = true)
        ) fileName else "${fileName.ifBlank { "video" }}.mp4"
    }

    LaunchedEffect(triedCacheFallback, videoUrl) {
        if (triedCacheFallback) {
            isDownloadingFallback = true
            isBuffering = true
            loadError = null
            FileUtils.downloadUrlToCacheFile(context, videoUrl, safeMp4Name)
                .onSuccess {
                    isDownloadingFallback = false
                    playbackUri = Uri.fromFile(it)
                }
                .onFailure {
                    isDownloadingFallback = false
                    isBuffering = false
                    loadError = it.message ?: "Không tải được video"
                }
        }
    }

    LaunchedEffect(videoViewRef, isSeeking) {
        while (true) {
            val vv = videoViewRef
            if (vv != null && !isSeeking) {
                runCatching {
                    if (vv.duration > 0) durationMs = vv.duration
                    positionMs = vv.currentPosition.coerceIn(0, durationMs.coerceAtLeast(1))
                    isPlaying = vv.isPlaying
                }
            }
            delay(250)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            videoViewRef = null
            mediaPlayerRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            ViewerTopBar(fileName = safeMp4Name, onDownload = onDownload, onDismiss = onDismiss)

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val boxW = maxWidth
                val boxH = maxHeight
                val curUri = playbackUri
                if (loadError != null) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(loadError ?: "Lỗi phát video", color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onDismiss) { Text("Đóng") }
                    }
                } else if (curUri != null && !isDownloadingFallback) {
                    val fitMod = if (videoAspect > 0f && boxH.value > 0f) {
                        val boxAspect = boxW.value / boxH.value
                        if (videoAspect > boxAspect) {
                            Modifier.fillMaxWidth().aspectRatio(videoAspect)
                        } else {
                            Modifier.fillMaxHeight().aspectRatio(videoAspect)
                        }
                    } else {
                        Modifier.fillMaxSize()
                    }
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                tag = curUri.toString()
                                setVideoURI(curUri)
                                setOnPreparedListener { mp ->
                                    mediaPlayerRef = mp
                                    durationMs = mp.duration.coerceAtLeast(0)
                                    isBuffering = false
                                    if (mp.videoWidth > 0 && mp.videoHeight > 0) {
                                        videoAspect = mp.videoWidth.toFloat() / mp.videoHeight.toFloat()
                                    }
                                    mp.setOnVideoSizeChangedListener { _, w, h ->
                                        if (w > 0 && h > 0) {
                                            videoAspect = w.toFloat() / h.toFloat()
                                        }
                                    }
                                    if (pendingResumeMs > 0) {
                                        val resumeTo = pendingResumeMs.coerceIn(0, durationMs.coerceAtLeast(0))
                                        pendingResumeMs = 0
                                        runCatching { seekTo(resumeTo) }
                                        positionMs = resumeTo
                                    }
                                    runCatching {
                                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M && playbackSpeed != 1f) {
                                            mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
                                        }
                                    }
                                    start()
                                    isPlaying = true
                                }
                                setOnInfoListener { _, what, _ ->
                                    when (what) {
                                        android.media.MediaPlayer.MEDIA_INFO_BUFFERING_START -> isBuffering = true
                                        android.media.MediaPlayer.MEDIA_INFO_BUFFERING_END,
                                        android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> isBuffering = false
                                    }
                                    false
                                }
                                setOnErrorListener { _, _, _ ->
                                    if (!triedCacheFallback) {
                                        pendingResumeMs = positionMs
                                        triedCacheFallback = true
                                    } else {
                                        isBuffering = false
                                        loadError = "Không phát được video này"
                                    }
                                    true
                                }
                                setOnCompletionListener {
                                    isPlaying = false
                                }
                                videoViewRef = this
                            }
                        },
                        update = { vv ->
                            if (vv.tag != curUri.toString()) {
                                vv.tag = curUri.toString()
                                isBuffering = true
                                vv.setVideoURI(curUri)
                            }
                        },
                        modifier = fitMod
                    )
                }

                if (isBuffering && loadError == null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (isDownloadingFallback) "Đang tải bộ nhớ đệm video..." else "Đang phát trực tiếp...",
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            if (loadError == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xE6111622))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(formatMediaMillis(positionMs), color = Color.White, fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        Slider(
                            value = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                            onValueChange = { fraction ->
                                isSeeking = true
                                if (durationMs > 0) {
                                    positionMs = (fraction * durationMs).toInt()
                                }
                            },
                            onValueChangeFinished = {
                                val target = positionMs.coerceIn(0, durationMs.coerceAtLeast(0))
                                pendingResumeMs = target
                                isBuffering = true
                                runCatching {
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                        mediaPlayerRef?.seekTo(target.toLong(), android.media.MediaPlayer.SEEK_CLOSEST)
                                            ?: videoViewRef?.seekTo(target)
                                    } else {
                                        videoViewRef?.seekTo(target)
                                    }
                                }
                                isSeeking = false
                                isBuffering = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(formatMediaMillis(durationMs), color = Color.White, fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = {
                            val vv = videoViewRef ?: return@TextButton
                            val target = (vv.currentPosition - 10_000).coerceAtLeast(0)
                            vv.seekTo(target)
                            positionMs = target
                        }) { Text("-10s", color = Color.White) }

                        IconButton(onClick = {
                            val vv = videoViewRef ?: return@IconButton
                            if (vv.isPlaying) {
                                vv.pause()
                                isPlaying = false
                            } else {
                                vv.start()
                                isPlaying = true
                            }
                        }) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        TextButton(onClick = {
                            val vv = videoViewRef ?: return@TextButton
                            val target = (vv.currentPosition + 10_000).coerceAtMost(durationMs.coerceAtLeast(0))
                            vv.seekTo(target)
                            positionMs = target
                        }) { Text("+10s", color = Color.White) }

                        TextButton(onClick = {
                            val next = when (playbackSpeed) {
                                1f -> 1.5f
                                1.5f -> 2f
                                else -> 1f
                            }
                            playbackSpeed = next
                            runCatching {
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                    mediaPlayerRef?.let { mp ->
                                        mp.playbackParams = mp.playbackParams.setSpeed(next)
                                    }
                                }
                            }
                        }) {
                            Text(
                                text = if (playbackSpeed == 1.5f) "1.5x" else "${playbackSpeed.toInt()}x",
                                color = Color(0xFF38BDF8)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerTopBar(
    fileName: String,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(top = 28.dp, start = 12.dp, end = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = fileName,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDownload) {
            Icon(Icons.Rounded.Download, contentDescription = "Lưu về máy", tint = Color.White)
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Đóng", tint = Color.White)
        }
    }
}

private fun formatMediaMillis(ms: Int): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.US, "%02d:%02d", totalSec / 60, totalSec % 60)
}

@Composable
fun MessageActionDialog(
    previewText: String,
    currentUserId: String,
    senderId: String,
    messageType: MessageType,
    isDeleted: Boolean,
    isPinned: Boolean,
    reactions: List<MessageReaction>,
    onReact: (emoji: String, remove: Boolean) -> Unit,
    onReply: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onRecall: () -> Unit,
    onForward: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    anchorBounds: Rect? = null,
    bubbleColor: Color? = null,
    imagePreviewUrl: String? = null,
    onDismiss: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val myReaction = reactions.firstOrNull { it.userId == currentUserId }?.emoji
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val popScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (visible) 1f else 0.88f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
        ),
        label = "menu_pop_scale"
    )
    val popAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = androidx.compose.animation.core.tween(160),
        label = "menu_pop_alpha"
    )
    val isDark = MaterialTheme.colorScheme.surface.red < 0.5f
    val glassGradient = if (isDark) {
        Brush.verticalGradient(
            listOf(
                Color(0xFF1A2332).copy(alpha = 0.88f),
                Color(0xFF0F1520).copy(alpha = 0.94f)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.90f),
                Color(0xFFF1F5F9).copy(alpha = 0.95f)
            )
        )
    }
    val borderColor = if (isDark) Color.White.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.82f)
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { config.screenHeightDp.dp.toPx() }
    val menuWidthPx = with(density) { 268.dp.toPx() }
    val sidePadPx = with(density) { 14.dp.toPx() }
    val estimatedTotalHeightPx = with(density) { if (!imagePreviewUrl.isNullOrBlank()) 460.dp.toPx() else 360.dp.toPx() }
    val isMine = senderId == currentUserId
    val resolvedBubbleColor = bubbleColor ?: if (isMine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val bubbleTextColor = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface
    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isMine) 18.dp else 4.dp,
        bottomEnd = if (isMine) 4.dp else 18.dp
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.28f * popAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            val offsetX = if (anchorBounds != null) {
                val desired = if (isMine) anchorBounds.right - menuWidthPx else anchorBounds.left
                desired.coerceIn(sidePadPx, (screenWidthPx - menuWidthPx - sidePadPx).coerceAtLeast(sidePadPx))
            } else {
                ((screenWidthPx - menuWidthPx) / 2f).coerceAtLeast(sidePadPx)
            }
            val offsetY = if (anchorBounds != null) {
                val reactionAndGapPx = with(density) { 64.dp.toPx() }
                val desiredTop = anchorBounds.top - reactionAndGapPx
                desiredTop.coerceIn(sidePadPx * 4, (screenHeightPx - estimatedTotalHeightPx - sidePadPx).coerceAtLeast(sidePadPx * 4))
            } else {
                ((screenHeightPx - estimatedTotalHeightPx) / 2f).coerceAtLeast(sidePadPx * 3)
            }

            Column(
                modifier = Modifier
                    .offset { IntOffset(offsetX.toInt(), offsetY.toInt()) }
                    .width(268.dp)
                    .graphicsLayer {
                        scaleX = popScale
                        scaleY = popScale
                        alpha = popAlpha
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Tier 1: Detached Soft Glass emoji reaction pill
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, borderColor),
                    shadowElevation = 18.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(glassGradient)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("❤️", "👍", "😂", "😮", "😢").forEach { emoji ->
                            val isSelected = myReaction == emoji
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f) else Color.Transparent)
                                    .border(
                                        width = if (isSelected) 1.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onReact(emoji, isSelected)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                            ) { Text(emoji, fontSize = 20.sp) }
                        }
                    }
                }

                // Tier 2: Crisp unblurred original message bubble (real image preview when applicable)
                if (!isDeleted && !imagePreviewUrl.isNullOrBlank()) {
                    Surface(
                        shape = bubbleShape,
                        color = resolvedBubbleColor,
                        contentColor = bubbleTextColor,
                        shadowElevation = 16.dp
                    ) {
                        AsyncImage(
                            model = imagePreviewUrl,
                            contentDescription = previewText,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .widthIn(min = 120.dp, max = 230.dp)
                                .height(160.dp)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }
                } else if (previewText.isNotBlank()) {
                    Surface(
                        shape = bubbleShape,
                        color = resolvedBubbleColor,
                        contentColor = bubbleTextColor,
                        shadowElevation = 16.dp
                    ) {
                        Text(
                            text = previewText,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            color = bubbleTextColor,
                            modifier = Modifier
                                .widthIn(min = 56.dp, max = 268.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }

                // Tier 3: Detached Soft Glass action menu
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, borderColor),
                    shadowElevation = 20.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(glassGradient)
                            .padding(vertical = 4.dp)
                    ) {
                        if (!isDeleted && onCopy != null) {
                            SoftGlassMenuRow("📋  Sao chép tin nhắn") { onCopy(); onDismiss() }
                        }
                        SoftGlassMenuRow("↩️  Trả lời") { onReply(); onDismiss() }
                        if (!isDeleted && onForward != null) {
                            SoftGlassMenuRow("↪️  Chuyển tiếp") { onForward(); onDismiss() }
                        }
                        SoftGlassMenuRow(if (isPinned) "📌  Bỏ ghim tin nhắn" else "📌  Ghim tin nhắn") { onTogglePin(); onDismiss() }
                        if (isMine && !isDeleted && messageType == MessageType.TEXT) {
                            SoftGlassMenuRow("✏️  Sửa tin nhắn") { onEdit(); onDismiss() }
                        }
                        if (isMine && !isDeleted) {
                            HorizontalDivider(color = borderColor.copy(alpha = 0.35f))
                            SoftGlassMenuRow("🗑️  Thu hồi tin nhắn", isDanger = true) { onRecall(); onDismiss() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SoftGlassMenuRow(
    label: String,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp)
    )
}
