package com.zager.app.ui.screens

import android.net.Uri
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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

@Composable
fun FullscreenImageViewerDialog(
    imageUrl: String,
    fileName: String,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformableState = rememberTransformableState { zoomChange, offsetChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        offset = if (nextScale > 1f) offset + offsetChange else Offset.Zero
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AsyncImage(
                model = imageUrl,
                contentDescription = fileName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .transformable(state = transformableState)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
            ViewerTopBar(fileName = fileName, onDownload = onDownload, onDismiss = onDismiss)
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
    var cachedFile by remember(videoUrl) { mutableStateOf<File?>(null) }
    var loadError by remember(videoUrl) { mutableStateOf<String?>(null) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPlaying by remember { mutableStateOf(true) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }

    LaunchedEffect(videoUrl) {
        loadError = null
        cachedFile = null
        FileUtils.downloadUrlToCacheFile(context, videoUrl, fileName)
            .onSuccess { cachedFile = it }
            .onFailure { loadError = it.message ?: "Không tải được video" }
    }

    LaunchedEffect(videoViewRef, isPlaying) {
        while (true) {
            val vv = videoViewRef
            if (vv != null) {
                runCatching {
                    if (vv.duration > 0) durationMs = vv.duration
                    positionMs = vv.currentPosition
                    isPlaying = vv.isPlaying
                }
            }
            delay(350)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { videoViewRef?.stopPlayback() }
            videoViewRef = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            val readyFile = cachedFile
            when {
                loadError != null -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(loadError ?: "Lỗi phát video", color = Color.White)
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onDismiss) { Text("Đóng") }
                    }
                }
                readyFile == null -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(color = Color.White)
                        Spacer(Modifier.height(10.dp))
                        Text("Đang tải video...", color = Color.White.copy(alpha = 0.85f))
                    }
                }
                else -> {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(Uri.fromFile(readyFile))
                                setOnPreparedListener { mp ->
                                    durationMs = mp.duration.coerceAtLeast(0)
                                    start()
                                    isPlaying = true
                                }
                                setOnCompletionListener {
                                    isPlaying = false
                                }
                                videoViewRef = this
                            }
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .align(Alignment.Center)
                    )

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
                                tint = Color.White
                            )
                        }
                        Text(formatMediaMillis(positionMs), color = Color.White, fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        Slider(
                            value = if (durationMs > 0) positionMs.toFloat() / durationMs.toFloat() else 0f,
                            onValueChange = { fraction ->
                                val vv = videoViewRef ?: return@Slider
                                if (durationMs > 0) {
                                    val target = (fraction * durationMs).toInt()
                                    vv.seekTo(target)
                                    positionMs = target
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(formatMediaMillis(durationMs), color = Color.White, fontSize = 12.sp)
                    }
                }
            }
            ViewerTopBar(fileName = fileName, onDownload = onDownload, onDismiss = onDismiss)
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
            .background(Color.Black.copy(alpha = 0.5f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
    onDismiss: () -> Unit
) {
    val myReaction = reactions.firstOrNull { it.userId == currentUserId }?.emoji
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tin nhắn") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(previewText, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("❤️", "👍", "😂", "😮", "😢").forEach { emoji ->
                        val isSelected = myReaction == emoji
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .border(
                                    width = if (isSelected) 1.5.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    onReact(emoji, isSelected)
                                    onDismiss()
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) { Text(emoji, fontSize = 18.sp) }
                    }
                }
                if (myReaction != null) {
                    Text(
                        text = "Chạm lại $myReaction để gỡ icon",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onReply(); onDismiss() }) { Text("Trả lời") }
                TextButton(onClick = { onTogglePin(); onDismiss() }) {
                    Text(if (isPinned) "Bỏ ghim" else "Ghim")
                }
            }
        },
        dismissButton = {
            Row {
                if (senderId == currentUserId && !isDeleted) {
                    if (messageType == MessageType.TEXT) {
                        TextButton(onClick = { onEdit(); onDismiss() }) { Text("Sửa") }
                    }
                    TextButton(onClick = { onRecall(); onDismiss() }) { Text("Thu hồi") }
                }
                TextButton(onClick = onDismiss) { Text("Đóng") }
            }
        }
    )
}
