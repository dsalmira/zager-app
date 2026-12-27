package com.zager.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.zager.app.data.*
import com.zager.app.util.FileUtils
import kotlinx.coroutines.launch

// MARK: - Soft Glass iOS Helpers

val SoftGlassFieldShape = RoundedCornerShape(16.dp)

@Composable
fun SoftGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val zc = com.zager.app.ui.theme.LocalZagerColors.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(zc.backdropBrush),
        content = {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                content()
            }
        }
    )
}

@Composable
fun SoftGlassCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val zc = com.zager.app.ui.theme.LocalZagerColors.current
    Surface(
        modifier = modifier,
        shape = shape,
        color = zc.glassSurface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, zc.glassBorder),
        tonalElevation = 0.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun SkeletonShimmerBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(14.dp)
) {
    ZagerShimmerBox(modifier = modifier.clip(shape), cornerRadius = 0.dp)
}

@Composable
fun SoftGlassDialog(
    onDismissRequest: () -> Unit,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable (() -> Unit)? = null,
    widthFraction: Float = 0.90f
) {
    val zc = com.zager.app.ui.theme.LocalZagerColors.current
    val glassGradient = Brush.verticalGradient(
        listOf(zc.glassSurfaceStrong, zc.glassSurface)
    )
    val borderColor = zc.glassBorderStrong

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (zc.isDark) 0.56f else 0.36f))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                ),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(widthFraction)
                    .widthIn(max = 440.dp)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = RoundedCornerShape(26.dp),
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, borderColor),
                shadowElevation = 24.dp
            ) {
                Column(
                    modifier = Modifier
                        .background(glassGradient)
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (title != null) {
                        ProvideTextStyle(
                            MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            title()
                        }
                    }
                    if (text != null) {
                        ProvideTextStyle(
                            MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        ) {
                            text()
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (dismissButton != null) {
                            dismissButton()
                            Spacer(Modifier.width(6.dp))
                        }
                        confirmButton()
                    }
                }
            }
        }
    }
}

// MARK: - Zager Notes 24h Strip

@Composable
fun NotesStripRow(
    currentUser: UserAccount,
    notes: List<UserNote>,
    resolveFileUrl: (String) -> String,
    onUpdateMyNote: (text: String, musicTitle: String, musicArtist: String, musicPreviewUrl: String, musicArtworkUrl: String) -> Unit,
    onSearchMusic: suspend (String) -> Result<List<MusicTrack>> = { Result.success(emptyList()) },
    onReplyToNote: (friendId: String, noteText: String, replyText: String) -> Unit = { _, _, _ -> },
    onReactToNote: (ownerId: String, emoji: String) -> Unit = { _, _ -> },
    onOpenFriendChat: (String) -> Unit
) {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val zc = com.zager.app.ui.theme.LocalZagerColors.current
    var showEditMyNote by remember { mutableStateOf(false) }
    var viewingNote by remember { mutableStateOf<UserNote?>(null) }
    val myNote = notes.firstOrNull { it.userId == currentUser.id }
    val friendNotes = notes.filter { it.userId != currentUser.id }

    val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "noteSpin")
    val spinDeg by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(4200, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "noteSpinDeg"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // My Note pill (tap anywhere opens Note editor directly)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .widthIn(min = 78.dp, max = 104.dp)
                .springPress { showEditMyNote = true }
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = zc.glassSurfaceAlt,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, zc.glassBorderStrong)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    if (!myNote?.musicTitle.isNullOrBlank()) {
                        Text(
                            text = "♪",
                            style = MaterialTheme.typography.labelSmall,
                            color = zc.accentText,
                            modifier = Modifier.graphicsLayer { rotationZ = spinDeg }
                        )
                    }
                    Text(
                        text = when {
                            myNote == null -> "+ Ghi chú"
                            myNote.text.isNotBlank() -> myNote.text
                            myNote.musicTitle.isNotBlank() -> myNote.musicTitle
                            else -> "+ Ghi chú"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .border(2.dp, zc.accentBrush, CircleShape)
                    .padding(2.dp)
            ) {
                AvatarBadge(
                    name = currentUser.displayName,
                    color = Color(currentUser.avatarColor),
                    sizeDp = 44,
                    avatarUrl = currentUser.avatarFileId?.let(resolveFileUrl)
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Bạn",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }

        // Friend 24h Notes
        friendNotes.forEach { n ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(min = 72.dp, max = 96.dp)
                    .springPress { viewingNote = n }
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        if (n.musicTitle.isNotBlank()) {
                            Text(
                                text = "♪",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.graphicsLayer { rotationZ = spinDeg }
                            )
                        }
                        Text(
                            text = n.text.ifBlank { n.musicTitle },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                AvatarBadge(
                    name = n.displayName,
                    color = Color(n.avatarColor),
                    sizeDp = 44,
                    avatarUrl = n.avatarFileId?.let(resolveFileUrl)
                )
                Text(n.displayName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }

    if (showEditMyNote) {
        val musicScope = rememberCoroutineScope()
        var draft by remember(myNote?.text) { mutableStateOf(myNote?.text ?: "") }
        var musicTitle by remember(myNote?.musicTitle) { mutableStateOf(myNote?.musicTitle ?: "") }
        var musicArtist by remember(myNote?.musicArtist) { mutableStateOf(myNote?.musicArtist ?: "") }
        var musicPreviewUrl by remember(myNote?.musicPreviewUrl) { mutableStateOf(myNote?.musicPreviewUrl ?: "") }
        var musicArtworkUrl by remember(myNote?.musicArtworkUrl) { mutableStateOf(myNote?.musicArtworkUrl ?: "") }
        var musicQuery by remember { mutableStateOf("") }
        var musicResults by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
        var searchingMusic by remember { mutableStateOf(false) }
        var musicSearchHint by remember { mutableStateOf<String?>(null) }
        var previewingUrl by remember { mutableStateOf<String?>(null) }
        var pickerPlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }

        DisposableEffect(Unit) {
            onDispose {
                runCatching { pickerPlayer?.stop(); pickerPlayer?.release() }
                pickerPlayer = null
            }
        }

        fun togglePickerPreview(url: String) {
            if (previewingUrl == url) {
                runCatching { pickerPlayer?.stop(); pickerPlayer?.release() }
                pickerPlayer = null
                previewingUrl = null
                return
            }
            runCatching { pickerPlayer?.stop(); pickerPlayer?.release() }
            previewingUrl = url
            pickerPlayer = runCatching {
                android.media.MediaPlayer().apply {
                    setDataSource(url)
                    setOnPreparedListener { it.start() }
                    setOnCompletionListener { previewingUrl = null }
                    prepareAsync()
                }
            }.getOrNull()
        }

        SoftGlassDialog(
            onDismissRequest = { showEditMyNote = false },
            title = { Text("Ghi chú 24h của bạn") },
            text = {
                Column(modifier = Modifier.heightIn(max = 430.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        shape = SoftGlassFieldShape,
                        value = draft,
                        onValueChange = { if (it.length <= 60) draft = it },
                        label = { Text("Trạng thái ngắn (tối đa 60 ký tự)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("🎵 Nhạc đính kèm (preview 30s miễn phí)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            if (musicTitle.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (musicArtworkUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = musicArtworkUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
                                            )
                                        }
                                        Column(Modifier.weight(1f)) {
                                            Text(musicTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (musicArtist.isNotBlank()) Text(musicArtist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        }
                                        if (musicPreviewUrl.isNotBlank()) {
                                            TextButton(onClick = { togglePickerPreview(musicPreviewUrl) }) {
                                                Text(if (previewingUrl == musicPreviewUrl) "⏸" else "▶")
                                            }
                                        }
                                        TextButton(onClick = {
                                            musicTitle = ""; musicArtist = ""; musicPreviewUrl = ""; musicArtworkUrl = ""
                                            runCatching { pickerPlayer?.stop(); pickerPlayer?.release() }; pickerPlayer = null; previewingUrl = null
                                        }) { Text("✕", color = MaterialTheme.colorScheme.error) }
                                    }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    shape = SoftGlassFieldShape,
                                    value = musicQuery,
                                    onValueChange = { musicQuery = it },
                                    placeholder = { Text("Tìm bài hát / ca sĩ...") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    enabled = musicQuery.isNotBlank() && !searchingMusic,
                                    shape = RoundedCornerShape(12.dp),
                                    onClick = {
                                        searchingMusic = true
                                        musicSearchHint = null
                                        musicScope.launch {
                                            onSearchMusic(musicQuery.trim())
                                                .onSuccess { list ->
                                                    musicResults = list
                                                    if (list.isEmpty()) musicSearchHint = "Không tìm thấy bài hát phù hợp."
                                                }
                                                .onFailure {
                                                    musicResults = emptyList()
                                                    musicSearchHint = it.message ?: "Lỗi tìm nhạc. Kiểm tra mạng và thử lại."
                                                }
                                            searchingMusic = false
                                        }
                                    }
                                ) { Text(if (searchingMusic) "..." else "Tìm") }
                            }
                            if (!musicSearchHint.isNullOrBlank()) {
                                Text(musicSearchHint!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (musicResults.isNotEmpty()) {
                                LazyColumn(modifier = Modifier.heightIn(max = 170.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(musicResults, key = { it.id + it.previewUrl }) { tr ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (musicPreviewUrl == tr.previewUrl) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                            modifier = Modifier.fillMaxWidth().clickable {
                                                musicTitle = tr.title
                                                musicArtist = tr.artist
                                                musicPreviewUrl = tr.previewUrl
                                                musicArtworkUrl = tr.artworkUrl
                                                togglePickerPreview(tr.previewUrl)
                                            }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                if (tr.artworkUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = tr.artworkUrl,
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp))
                                                    )
                                                }
                                                Column(Modifier.weight(1f)) {
                                                    Text(tr.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(tr.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                TextButton(onClick = { togglePickerPreview(tr.previewUrl) }) {
                                                    Text(if (previewingUrl == tr.previewUrl) "⏸" else "▶")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateMyNote(draft.trim(), musicTitle.trim(), musicArtist.trim(), musicPreviewUrl.trim(), musicArtworkUrl.trim())
                    showEditMyNote = false
                }) { Text("Đăng") }
            },
            dismissButton = {
                Row {
                    if (myNote != null) {
                        TextButton(onClick = {
                            onUpdateMyNote("", "", "", "", "")
                            showEditMyNote = false
                        }) { Text("Xóa", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = { showEditMyNote = false }) { Text("Hủy") }
                }
            }
        )
    }

    // Messenger/Instagram-style Note Reply Dialog + Auto-Play 30s Music Preview
    viewingNote?.let { n ->
        var replyDraft by remember(n.userId) { mutableStateOf("") }
        var isPlayingNoteMusic by remember(n.musicPreviewUrl) { mutableStateOf(false) }
        var notePlayer by remember(n.musicPreviewUrl) { mutableStateOf<android.media.MediaPlayer?>(null) }

        DisposableEffect(n.userId, n.musicPreviewUrl) {
            if (n.musicPreviewUrl.isNotBlank()) {
                val mp = runCatching {
                    android.media.MediaPlayer().apply {
                        setDataSource(n.musicPreviewUrl)
                        isLooping = true
                        setOnPreparedListener {
                            it.start()
                            isPlayingNoteMusic = true
                        }
                        setOnErrorListener { _, _, _ ->
                            isPlayingNoteMusic = false
                            true
                        }
                        prepareAsync()
                    }
                }.getOrNull()
                notePlayer = mp
            }
            onDispose {
                runCatching { notePlayer?.stop(); notePlayer?.release() }
                notePlayer = null
                isPlayingNoteMusic = false
            }
        }

        val quickEmojis = listOf("❤️", "😂", "🔥", "👍", "😮")
        val quotedSummary = buildString {
            if (n.text.isNotBlank()) append(n.text)
            if (n.musicTitle.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append("🎵 ${n.musicTitle}")
                if (n.musicArtist.isNotBlank()) append(" - ${n.musicArtist}")
            }
        }
        SoftGlassDialog(
            onDismissRequest = { viewingNote = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AvatarBadge(
                        name = n.displayName,
                        color = Color(n.avatarColor),
                        sizeDp = 32,
                        avatarUrl = n.avatarFileId?.let(resolveFileUrl)
                    )
                    Text(n.displayName, fontWeight = FontWeight.SemiBold)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (n.text.isNotBlank()) {
                                Text(n.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                            }
                            if (n.musicTitle.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (n.musicArtworkUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = n.musicArtworkUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .graphicsLayer { if (isPlayingNoteMusic) rotationZ = spinDeg }
                                        )
                                    } else {
                                        Text("♪", color = MaterialTheme.colorScheme.primary, modifier = Modifier.graphicsLayer { if (isPlayingNoteMusic) rotationZ = spinDeg })
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = n.musicTitle,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (n.musicArtist.isNotBlank()) {
                                            Text(
                                                text = n.musicArtist,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    if (n.musicPreviewUrl.isNotBlank()) {
                                        Surface(
                                            onClick = {
                                                val p = notePlayer ?: return@Surface
                                                runCatching {
                                                    if (p.isPlaying) { p.pause(); isPlayingNoteMusic = false }
                                                    else { p.start(); isPlayingNoteMusic = true }
                                                }
                                            },
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary,
                                            contentColor = Color.White,
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(if (isPlayingNoteMusic) "⏸" else "▶", fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Quick emoji reactions (saved to DB + Notifications, NOT DM chat)
                    val liveNote = notes.firstOrNull { it.userId == n.userId } ?: n
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        quickEmojis.forEach { emoji ->
                            val selected = liveNote.myReaction == emoji
                            Surface(
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                border = if (selected) androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier.springPress(targetScale = 0.85f) {
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    onReactToNote(liveNote.userId, emoji)
                                }
                            ) {
                                Text(emoji, fontSize = 20.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                    }

                    if (liveNote.userId == currentUser.id && liveNote.reactions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Cảm xúc (${liveNote.reactions.size})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                liveNote.reactions.forEach { r ->
                                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)) {
                                        Text("${r.emoji} ${r.displayName}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Quick text reply straight to DM
                    if (liveNote.userId != currentUser.id) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                shape = SoftGlassFieldShape,
                                value = replyDraft,
                                onValueChange = { replyDraft = it },
                                placeholder = { Text("Trả lời ghi chú...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                enabled = replyDraft.isNotBlank(),
                                shape = RoundedCornerShape(14.dp),
                                onClick = {
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    onReplyToNote(n.userId, quotedSummary, replyDraft.trim())
                                    viewingNote = null
                                }
                            ) {
                                Text("Gửi")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewingNote = null; onOpenFriendChat(n.userId) }) { Text("Mở chat") }
            },
            dismissButton = {
                TextButton(onClick = { viewingNote = null }) { Text("Đóng") }
            }
        )
    }
}

// MARK: - Sticker Picker Dialog (Built-in + Custom Server Stickers)

@Composable
fun StickerPickerDialog(
    stickers: List<PersonalSticker>,
    resolveFileUrl: (String) -> String,
    onPickBuiltin: (String) -> Unit,
    onPickCustom: (PersonalSticker) -> Unit,
    onAddSticker: (Uri) -> Unit,
    onDeleteSticker: (PersonalSticker) -> Unit,
    onDismiss: () -> Unit
) {
    val builtins = remember {
        listOf(
            "🔥 Cháy quá!", "❤️‍🔥 Yêu luôn", "🎉 Chúc mừng", "😂 Cười xỉu", "🥳 Quẩy lên",
            "👍 Quá đỉnh", "🙏 Cảm ơn", "😎 Ngầu đét", "🥺 Năn nỉ", "💯 Chuẩn 100%"
        )
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onAddSticker(uri)
    }

    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("🎭 Sticker")
                TextButton(onClick = { picker.launch(arrayOf("image/*")) }) { Text("+ Tạo sticker") }
            }
        },
        text = {
            Column(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sticker nhanh", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.height(145.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(builtins) { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                            modifier = Modifier.clickable { onPickBuiltin(item); onDismiss() }
                        ) {
                            Text(item, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp))
                        }
                    }
                }
                Text("Sticker của bạn (${stickers.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (stickers.isEmpty()) {
                    Text("Bấm '+ Tạo sticker' để tải ảnh làm sticker cá nhân.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.height(140.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(stickers, key = { it.id }) { stk ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { onPickCustom(stk); onDismiss() }
                            ) {
                                AsyncImage(model = resolveFileUrl(stk.fileId), contentDescription = stk.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                IconButton(
                                    onClick = { onDeleteSticker(stk) },
                                    modifier = Modifier.align(Alignment.TopEnd).size(22.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Xóa", tint = Color.White, modifier = Modifier.size(13.dp))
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

// MARK: - Forward Message Dialog

@Composable
fun ForwardMessageDialog(
    friends: List<Friend>,
    groups: List<GroupInfo>,
    onConfirm: (List<Pair<String, String>>) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf<Set<Pair<String, String>>>(emptySet()) }
    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("↪ Chuyển tiếp tới (${selected.size})") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                items(friends, key = { "dm_${it.id}" }) { f ->
                    val key = "dm" to f.id
                    val checked = key in selected
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selected = if (checked) selected - key else selected + key
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = { selected = if (checked) selected - key else selected + key })
                        Text(f.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                items(groups, key = { "grp_${it.id}" }) { g ->
                    val key = "group" to g.id
                    val checked = key in selected
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            selected = if (checked) selected - key else selected + key
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = { selected = if (checked) selected - key else selected + key })
                        Text("[Nhóm] ${g.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected.isNotEmpty(), onClick = { onConfirm(selected.toList()); onDismiss() }) { Text("Gửi") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

// MARK: - Schedule Message Dialog

@Composable
fun ScheduleMessageDialog(
    pending: List<ScheduledMessageItem>,
    onCreate: (content: String, delayMinutes: Int) -> Unit,
    onCancelItem: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("5") }
    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("⏰ Hẹn giờ gửi tin nhắn") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(shape = SoftGlassFieldShape, value = text, onValueChange = { text = it }, label = { Text("Nội dung tin nhắn") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(shape = SoftGlassFieldShape, value = minutes, onValueChange = { minutes = it.filter(Char::isDigit) }, label = { Text("Gửi sau (phút)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (pending.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Đang chờ gửi (${pending.size})", style = MaterialTheme.typography.labelMedium)
                    pending.take(4).forEach { s ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.content, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                Text(FileUtils.formatFullDateTime(s.sendAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { onCancelItem(s.id) }) { Text("Hủy", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank(),
                onClick = {
                    val m = (minutes.toIntOrNull() ?: 5).coerceAtLeast(1)
                    onCreate(text.trim(), m)
                    onDismiss()
                }
            ) { Text("Đặt lịch") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}

// MARK: - Group Polls Dialog

@Composable
fun GroupPollsDialog(
    currentUserId: String,
    polls: List<GroupPoll>,
    onVote: (pollId: String, optionIndex: Int) -> Unit,
    onCreatePoll: (question: String, options: List<String>, multiSelect: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var question by remember { mutableStateOf("") }
    var opt1 by remember { mutableStateOf("") }
    var opt2 by remember { mutableStateOf("") }
    var opt3 by remember { mutableStateOf("") }
    var multiSelect by remember { mutableStateOf(false) }

    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("📊 Bình chọn nhóm") },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(polls, key = { it.id }) { poll ->
                    val totalVotes = poll.options.sumOf { it.voterIds.size }
                    SoftGlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(poll.question, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            poll.options.forEach { opt ->
                                val voted = currentUserId in opt.voterIds
                                val pct = if (totalVotes > 0) (opt.voterIds.size * 100 / totalVotes) else 0
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (voted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth().clickable { onVote(poll.id, opt.index) }
                                ) {
                                    Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text((if (voted) "✓ " else "") + opt.text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                        Text("${opt.voterIds.size} ($pct%)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                item(key = "new_poll") {
                    HorizontalDivider()
                    Spacer(Modifier.height(6.dp))
                    Text("Tạo bình chọn mới", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(shape = SoftGlassFieldShape, value = question, onValueChange = { question = it }, label = { Text("Câu hỏi") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(shape = SoftGlassFieldShape, value = opt1, onValueChange = { opt1 = it }, label = { Text("Lựa chọn 1") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(shape = SoftGlassFieldShape, value = opt2, onValueChange = { opt2 = it }, label = { Text("Lựa chọn 2") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(shape = SoftGlassFieldShape, value = opt3, onValueChange = { opt3 = it }, label = { Text("Lựa chọn 3 (tùy chọn)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = multiSelect, onCheckedChange = { multiSelect = it })
                        Text("Cho phép chọn nhiều đáp án", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        enabled = question.isNotBlank() && opt1.isNotBlank() && opt2.isNotBlank(),
                        onClick = {
                            val opts = listOf(opt1, opt2, opt3).map(String::trim).filter(String::isNotBlank)
                            onCreatePoll(question.trim(), opts, multiSelect)
                            question = ""; opt1 = ""; opt2 = ""; opt3 = ""
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Đăng bình chọn") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}

// MARK: - Chat Folder Dialog

@Composable
fun ChatFolderDialog(
    friends: List<Friend>,
    groups: List<GroupInfo>,
    onCreate: (name: String, targets: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("📂 Tạo thư mục chat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(shape = SoftGlassFieldShape, value = name, onValueChange = { name = it }, label = { Text("Tên thư mục (VD: Công việc)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                    items(friends, key = { "dm:${it.id}" }) { f ->
                        val k = "dm:${f.id}"
                        Row(Modifier.fillMaxWidth().clickable { selected = if (k in selected) selected - k else selected + k }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = k in selected, onCheckedChange = { selected = if (k in selected) selected - k else selected + k })
                            Text(f.displayName)
                        }
                    }
                    items(groups, key = { "group:${it.id}" }) { g ->
                        val k = "group:${g.id}"
                        Row(Modifier.fillMaxWidth().clickable { selected = if (k in selected) selected - k else selected + k }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = k in selected, onCheckedChange = { selected = if (k in selected) selected - k else selected + k })
                            Text("[Nhóm] ${g.name}")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name.trim(), selected.toList()); onDismiss() }) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

// MARK: - Chat Lock PIN Dialog

@Composable
fun ChatLockPinDialog(
    title: String,
    expectedPin: String = "",
    isSettingNew: Boolean,
    verifyPin: ((String) -> Boolean)? = null,
    allowBiometric: Boolean = true,
    onSuccess: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? androidx.fragment.app.FragmentActivity
    val hasBio = remember(context, isSettingNew, allowBiometric) {
        !isSettingNew && allowBiometric && com.zager.app.util.BiometricHelper.canUseBiometric(context)
    }
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(hasBio, activity) {
        if (hasBio && activity != null) {
            com.zager.app.util.BiometricHelper.prompt(
                activity = activity,
                title = title,
                subtitle = "Chạm vân tay hoặc quét khuôn mặt để mở",
                negativeText = "Dùng mã PIN",
                onSuccess = { onSuccess("") }
            )
        }
    }

    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    shape = SoftGlassFieldShape,
                    value = pin,
                    onValueChange = { if (it.length <= 6) { pin = it.filter(Char::isDigit); err = null } },
                    label = { Text(if (isSettingNew) "Đặt mã PIN khóa đoạn chat (4-6 số)" else "Nhập mã PIN để mở đoạn chat") },
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (hasBio && activity != null) {
                    TextButton(
                        onClick = {
                            com.zager.app.util.BiometricHelper.prompt(
                                activity = activity,
                                title = title,
                                subtitle = "Chạm vân tay hoặc quét khuôn mặt để mở",
                                negativeText = "Dùng mã PIN",
                                onSuccess = { onSuccess("") }
                            )
                        },
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Text("Dùng vân tay / khuôn mặt")
                    }
                }
                if (err != null) Text(err ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (isSettingNew) {
                    if (pin.length < 4) err = "Cần ít nhất 4 chữ số" else onSuccess(pin)
                } else {
                    val ok = verifyPin?.invoke(pin) ?: (pin == expectedPin)
                    if (ok) onSuccess(pin) else err = "Sai mã PIN"
                }
            }) { Text("Xác nhận") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    )
}

// MARK: - QR Web Login Dialog (Camera-First + Manual Fallback)

@Composable
fun QrWebLoginDialog(
    onApproveCode: suspend (String) -> Result<Unit>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var manualMode by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var hasCameraPerm by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.CAMERA
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    val camPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
        if (!granted) manualMode = true
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) {
            camPermLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    fun submitCode(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank() || busy) return
        busy = true
        scope.launch {
            onApproveCode(trimmed)
                .onSuccess {
                    Toast.makeText(context, "Đã xác nhận đăng nhập Zager Web!", Toast.LENGTH_LONG).show()
                    onDismiss()
                }
                .onFailure {
                    Toast.makeText(context, it.message ?: "Mã QR không hợp lệ", Toast.LENGTH_SHORT).show()
                    busy = false
                }
        }
    }

    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (manualMode) "⌨️ Nhập mã QR đăng nhập Web" else "📷 Quét mã QR đăng nhập Web") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (!manualMode && hasCameraPerm) {
                    Text(
                        "Đưa camera vào mã QR trên Zager Web để đăng nhập ngay:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        QrCameraScannerPreview(
                            enabled = !busy,
                            onQrDetected = { qrText -> submitCode(qrText) }
                        )
                        Box(
                            modifier = Modifier
                                .size(190.dp)
                                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                        )
                        if (busy) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    TextButton(onClick = { manualMode = true }) {
                        Text("Nhập mã thủ công thay thế")
                    }
                } else {
                    Text(
                        "Mở Zager Web → bấm 'Hiện mã QR đăng nhập' rồi nhập hoặc dán mã hiển thị dưới QR:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        shape = SoftGlassFieldShape,
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("Mã QR (VD: ZAGER_QR:...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (hasCameraPerm) {
                        TextButton(onClick = { manualMode = false }) {
                            Text("📷 Quay lại quét bằng Camera")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (manualMode || !hasCameraPerm) {
                TextButton(
                    enabled = code.isNotBlank() && !busy,
                    onClick = { submitCode(code) }
                ) { Text(if (busy) "Đang xác nhận..." else "Xác nhận") }
            } else {
                TextButton(onClick = onDismiss) { Text("Đóng") }
            }
        },
        dismissButton = {
            if (manualMode || !hasCameraPerm) {
                TextButton(onClick = onDismiss) { Text("Đóng") }
            }
        }
    )
}

@android.annotation.SuppressLint("MissingPermission")
@Composable
private fun QrCameraScannerPreview(
    enabled: Boolean,
    onQrDetected: (String) -> Unit
) {
    val latestEnabled by rememberUpdatedState(enabled)
    val latestCallback by rememberUpdatedState(onQrDetected)
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }

    fun applyCenterCropTransform(
        tv: android.view.TextureView,
        viewW: Int,
        viewH: Int,
        bufW: Int,
        bufH: Int,
        sensorOrientation: Int
    ) {
        if (viewW <= 0 || viewH <= 0 || bufW <= 0 || bufH <= 0) return
        val isRotated = sensorOrientation == 90 || sensorOrientation == 270
        val effW = if (isRotated) bufH.toFloat() else bufW.toFloat()
        val effH = if (isRotated) bufW.toFloat() else bufH.toFloat()
        val viewRatio = viewW.toFloat() / viewH.toFloat()
        val bufRatio = effW / effH
        val scaleX: Float
        val scaleY: Float
        if (bufRatio > viewRatio) {
            scaleX = bufRatio / viewRatio
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewRatio / bufRatio
        }
        val matrix = android.graphics.Matrix()
        matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
        tv.setTransform(matrix)
    }

    fun rotateY90(src: ByteArray, rowStride: Int, width: Int, height: Int): ByteArray {
        val dst = ByteArray(width * height)
        for (y in 0 until height) {
            val rowOffset = y * rowStride
            for (x in 0 until width) {
                dst[x * height + (height - 1 - y)] = src[rowOffset + x]
            }
        }
        return dst
    }

    androidx.compose.ui.viewinterop.AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val tv = android.view.TextureView(ctx)
            val bgThread = android.os.HandlerThread("ZagerQrCam").apply { start() }
            val bgHandler = android.os.Handler(bgThread.looper)
            val reader = com.google.zxing.MultiFormatReader()
            var lastScanAt = 0L
            var camDev: android.hardware.camera2.CameraDevice? = null
            var capSess: android.hardware.camera2.CameraCaptureSession? = null
            var imgReader: android.media.ImageReader? = null
            var selectedBufW = 1280
            var selectedBufH = 720
            var sensorOrientation = 90

            tv.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(surface: android.graphics.SurfaceTexture, w: Int, h: Int) {
                    runCatching {
                        val cm = ctx.getSystemService(android.content.Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
                        val backId = cm.cameraIdList.firstOrNull { id ->
                            cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.LENS_FACING) ==
                                android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK
                        } ?: cm.cameraIdList.firstOrNull() ?: return

                        val chars = cm.getCameraCharacteristics(backId)
                        sensorOrientation = chars.get(android.hardware.camera2.CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                        val map = chars.get(android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                        val sizes = map?.getOutputSizes(android.graphics.SurfaceTexture::class.java).orEmpty()
                        val best = sizes
                            .filter { it.width in 640..1280 && it.height in 480..960 }
                            .minByOrNull { kotlin.math.abs((it.width.toFloat() / it.height) - (4f / 3f)) }
                            ?: sizes.firstOrNull { it.width >= 640 }
                            ?: android.util.Size(640, 480)
                        selectedBufW = best.width
                        selectedBufH = best.height

                        surface.setDefaultBufferSize(selectedBufW, selectedBufH)
                        applyCenterCropTransform(tv, w, h, selectedBufW, selectedBufH, sensorOrientation)

                        val previewSurface = android.view.Surface(surface)
                        imgReader = android.media.ImageReader.newInstance(selectedBufW, selectedBufH, android.graphics.ImageFormat.YUV_420_888, 2)
                        imgReader?.setOnImageAvailableListener({ ir ->
                            val img = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                            try {
                                val now = System.currentTimeMillis()
                                if (!latestEnabled || now - lastScanAt < 300L) return@setOnImageAvailableListener
                                lastScanAt = now
                                val plane = img.planes[0]
                                val buf = plane.buffer
                                val bytes = ByteArray(buf.remaining())
                                buf.get(bytes)

                                val src = if (sensorOrientation == 90 || sensorOrientation == 270) {
                                    val rotated = rotateY90(bytes, plane.rowStride, img.width, img.height)
                                    com.google.zxing.PlanarYUVLuminanceSource(
                                        rotated, img.height, img.width, 0, 0, img.height, img.width, false
                                    )
                                } else {
                                    com.google.zxing.PlanarYUVLuminanceSource(
                                        bytes, plane.rowStride, img.height, 0, 0, img.width, img.height, false
                                    )
                                }
                                val bitmap = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(src))
                                val res = runCatching { reader.decodeWithState(bitmap) }.getOrNull()
                                reader.reset()
                                val text = res?.text
                                if (!text.isNullOrBlank()) {
                                    mainHandler.post { latestCallback(text) }
                                }
                            } finally {
                                img.close()
                            }
                        }, bgHandler)

                        cm.openCamera(backId, object : android.hardware.camera2.CameraDevice.StateCallback() {
                            override fun onOpened(camera: android.hardware.camera2.CameraDevice) {
                                camDev = camera
                                val irSurface = imgReader?.surface ?: return
                                runCatching {
                                    @Suppress("DEPRECATION")
                                    camera.createCaptureSession(
                                        listOf(previewSurface, irSurface),
                                        object : android.hardware.camera2.CameraCaptureSession.StateCallback() {
                                            override fun onConfigured(session: android.hardware.camera2.CameraCaptureSession) {
                                                capSess = session
                                                runCatching {
                                                    val req = camera.createCaptureRequest(android.hardware.camera2.CameraDevice.TEMPLATE_PREVIEW).apply {
                                                        addTarget(previewSurface)
                                                        addTarget(irSurface)
                                                        set(
                                                            android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE,
                                                            android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                                                        )
                                                    }
                                                    session.setRepeatingRequest(req.build(), null, bgHandler)
                                                }
                                            }
                                            override fun onConfigureFailed(session: android.hardware.camera2.CameraCaptureSession) {}
                                        },
                                        bgHandler
                                    )
                                }
                            }
                            override fun onDisconnected(camera: android.hardware.camera2.CameraDevice) { camera.close() }
                            override fun onError(camera: android.hardware.camera2.CameraDevice, error: Int) { camera.close() }
                        }, bgHandler)
                    }
                }
                override fun onSurfaceTextureSizeChanged(surface: android.graphics.SurfaceTexture, w: Int, h: Int) {
                    applyCenterCropTransform(tv, w, h, selectedBufW, selectedBufH, sensorOrientation)
                }
                override fun onSurfaceTextureDestroyed(surface: android.graphics.SurfaceTexture): Boolean {
                    runCatching { capSess?.close() }
                    runCatching { camDev?.close() }
                    runCatching { imgReader?.close() }
                    bgThread.quitSafely()
                    return true
                }
                override fun onSurfaceTextureUpdated(surface: android.graphics.SurfaceTexture) {}
            }
            tv
        }
    )
}

@Composable
fun MusicTrackPickerDialog(
    title: String = "Chọn nhạc nền (30s)",
    allowSkip: Boolean = false,
    onSearchMusic: suspend (String) -> Result<List<MusicTrack>>,
    onSelect: (MusicTrack) -> Unit,
    onSkip: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var previewingUrl by remember { mutableStateOf<String?>(null) }
    val previewPlayer = remember { mutableStateOf<android.media.MediaPlayer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { previewPlayer.value?.stop(); previewPlayer.value?.release() }
            previewPlayer.value = null
        }
    }

    fun togglePreview(url: String) {
        if (previewingUrl == url) {
            runCatching { previewPlayer.value?.stop(); previewPlayer.value?.release() }
            previewPlayer.value = null
            previewingUrl = null
            return
        }
        runCatching { previewPlayer.value?.stop(); previewPlayer.value?.release() }
        previewingUrl = url
        previewPlayer.value = runCatching {
            android.media.MediaPlayer().apply {
                setDataSource(url)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { previewingUrl = null }
                prepareAsync()
            }
        }.getOrNull()
    }

    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Tên bài hát hoặc ca sĩ...") },
                        singleLine = true,
                        shape = SoftGlassFieldShape,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = query.isNotBlank() && !loading,
                        onClick = {
                            loading = true
                            errorMsg = null
                            scope.launch {
                                onSearchMusic(query.trim())
                                    .onSuccess {
                                        results = it
                                        if (it.isEmpty()) errorMsg = "Không tìm thấy bài hát phù hợp"
                                    }
                                    .onFailure { errorMsg = it.message ?: "Lỗi tìm nhạc" }
                                loading = false
                            }
                        }
                    ) { Text("Tìm") }
                }
                if (loading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(results, key = { it.id }) { track ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth().clickable {
                                runCatching { previewPlayer.value?.stop(); previewPlayer.value?.release() }
                                onSelect(track)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (track.artworkUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = track.artworkUrl,
                                        contentDescription = track.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                    Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (track.previewUrl.isNotBlank()) {
                                    TextButton(onClick = { togglePreview(track.previewUrl) }) {
                                        Text(if (previewingUrl == track.previewUrl) "⏸" else "▶")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (allowSkip && onSkip != null) {
                TextButton(onClick = onSkip) { Text("Không chèn nhạc") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Đóng") }
        }
    )
}
