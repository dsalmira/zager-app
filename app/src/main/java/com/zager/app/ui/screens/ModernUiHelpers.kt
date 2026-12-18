package com.zager.app.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.zager.app.data.MessageType
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class GalleryMediaEntry(
    val id: String,
    val type: MessageType,
    val fileId: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val subtitle: String
)

fun formatLastSeenVi(lastSeenAt: Long?): String {
    if (lastSeenAt == null || lastSeenAt <= 0L) return "Ngoại tuyến"
    val diffSec = ((System.currentTimeMillis() - lastSeenAt) / 1000L).coerceAtLeast(0L)
    if (diffSec < 60L) return "Vừa mới truy cập"
    val mins = diffSec / 60L
    if (mins < 60L) return "Hoạt động $mins phút trước"
    val hrs = mins / 60L
    if (hrs < 24L) return "Hoạt động $hrs giờ trước"
    return "Hoạt động ${hrs / 24L} ngày trước"
}

private val DAY_DMY_FORMAT = ThreadLocal.withInitial { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()) }
private val URL_EXTRACT_REGEX = Regex("https?://[^\\s<>\"']+")
private val MENTION_EXTRACT_REGEX = Regex("(^|\\s)(@[a-z0-9._-]{2,})", RegexOption.IGNORE_CASE)

fun formatDaySeparatorVi(timestamp: Long): String {
    val tzOffset = java.util.TimeZone.getDefault().getOffset(timestamp)
    val now = System.currentTimeMillis()
    val nowTzOffset = java.util.TimeZone.getDefault().getOffset(now)
    val targetDay = (timestamp + tzOffset) / 86_400_000L
    val todayDay = (now + nowTzOffset) / 86_400_000L
    return when (targetDay) {
        todayDay -> "Hôm nay"
        todayDay - 1L -> "Hôm qua"
        else -> DAY_DMY_FORMAT.get()!!.format(Date(timestamp))
    }
}

fun chatFontSp(chatFontSize: String): TextUnit = when (chatFontSize) {
    "small" -> 13.sp
    "large" -> 17.sp
    else -> 15.sp
}

fun extractUrlsFromText(text: String): List<String> {
    return URL_EXTRACT_REGEX.findAll(text).map { it.value }.toList()
}

@Composable
fun DateSeparatorPill(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun TypingIndicatorBubble() {
    val transition = rememberInfiniteTransition(label = "typing")
    val a1 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "d1"
    )
    val a2 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550, delayMillis = 160), RepeatMode.Reverse), label = "d2"
    )
    val a3 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(550, delayMillis = 320), RepeatMode.Reverse), label = "d3"
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(a1, a2, a3).forEach { alpha ->
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .alpha(alpha)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }
        }
    }
}

@Composable
fun VoiceWaveformRow(isPlaying: Boolean, tint: Color) {
    val heights = remember { listOf(7, 13, 18, 9, 15, 20, 11, 17, 8, 14, 18, 10) }
    val pulse = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "wave")
        val anim by transition.animateFloat(
            initialValue = 0.55f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "wp"
        )
        anim
    } else {
        0.75f
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(22.dp)
    ) {
        heights.forEachIndexed { idx, h ->
            val factor = if (isPlaying) (if (idx % 2 == 0) pulse else 1.55f - pulse) else 0.75f
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height((h * factor).coerceIn(5f, 21f).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(tint.copy(alpha = 0.85f))
            )
        }
    }
}

@Composable
fun QuickEmojiBar(onPick: (String) -> Unit) {
    val emojis = remember { listOf("😀", "😂", "🥰", "😎", "😭", "😡", "👍", "❤️", "🔥", "🎉", "🙏", "👏", "🤔", "🥳", "😮", "😢", "💯", "✨") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        emojis.forEach { emoji ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                modifier = Modifier.clickable { onPick(emoji) }
            ) {
                Text(emoji, fontSize = 20.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun RichChatText(
    text: String,
    textColor: Color,
    fontSize: TextUnit,
    onOpenUrl: (String) -> Unit
) {
    val annotated = remember(text, textColor) {
        buildAnnotatedString {
            append(text)
            URL_EXTRACT_REGEX.findAll(text).forEach { m ->
                addStyle(
                    style = SpanStyle(
                        color = textColor,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline
                    ),
                    start = m.range.first,
                    end = m.range.last + 1
                )
                addStringAnnotation("URL", m.value, m.range.first, m.range.last + 1)
            }
            MENTION_EXTRACT_REGEX.findAll(text).forEach { m ->
                val g = m.groups[2] ?: return@forEach
                addStyle(
                    style = SpanStyle(
                        fontWeight = FontWeight.Bold,
                        background = textColor.copy(alpha = 0.16f)
                    ),
                    start = g.range.first,
                    end = g.range.last + 1
                )
            }
        }
    }
    ClickableText(
        text = annotated,
        style = TextStyle(color = textColor, fontSize = fontSize, lineHeight = fontSize * 1.35f),
        onClick = { offset ->
            annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { ann ->
                onOpenUrl(ann.item)
            }
        }
    )
}

@Composable
fun ThreeTabGalleryDialog(
    mediaItems: List<GalleryMediaEntry>,
    links: List<Pair<String, Long>>,
    resolveFileUrl: (String) -> String,
    onOpenImage: (String, String) -> Unit,
    onOpenVideo: (String, String) -> Unit,
    onOpenExternal: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    val visualMedia = remember(mediaItems) {
        mediaItems.filter { it.type == MessageType.IMAGE || it.type == MessageType.VIDEO }
    }
    val files = remember(mediaItems) {
        mediaItems.filter { it.type == MessageType.FILE || it.type == MessageType.AUDIO }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kho lưu trữ") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Ảnh/Video", maxLines = 1) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Tệp (${files.size})", maxLines = 1) })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Link (${links.size})", maxLines = 1) })
                }
                Spacer(Modifier.height(10.dp))
                when (tab) {
                    0 -> {
                        if (visualMedia.isEmpty()) {
                            Text("Chưa có ảnh hoặc video nào.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(3),
                                modifier = Modifier.heightIn(max = 360.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(visualMedia, key = { it.id }) { item ->
                                    val url = resolveFileUrl(item.fileId)
                                    Box(
                                        modifier = Modifier
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .clickable {
                                                onDismiss()
                                                if (item.type == MessageType.IMAGE) onOpenImage(url, item.fileName)
                                                else onOpenVideo(url, item.fileName)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (item.type == MessageType.IMAGE) {
                                            AsyncImage(
                                                model = url,
                                                contentDescription = item.fileName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Rounded.PlayCircleFilled, null, tint = Color.White, modifier = Modifier.size(34.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (files.isEmpty()) {
                            Text("Chưa có tệp tin nào.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(files, key = { it.id }) { item ->
                                    val url = resolveFileUrl(item.fileId)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                            .clickable { onDismiss(); onOpenExternal(url) }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(if (item.type == MessageType.AUDIO) Icons.Rounded.Mic else Icons.Rounded.AttachFile, null)
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(item.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                            Text(item.subtitle, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        if (links.isEmpty()) {
                            Text("Chưa có liên kết nào.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(links.indices.toList()) { idx ->
                                    val (url, ts) = links[idx]
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                            .clickable { onDismiss(); onOpenExternal(url) }
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.Link, null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(url, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                                            Text(SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(ts)), style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}
