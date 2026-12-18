package com.zager.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.zager.app.data.Friend
import com.zager.app.data.GroupChatMessage
import com.zager.app.data.GroupInfo
import com.zager.app.data.MessageType
import com.zager.app.util.FileUtils
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val GROUP_WALLPAPERS = listOf(
    "" to "Mặc định",
    "aurora" to "Cực quang",
    "sunset" to "Hoàng hôn",
    "ocean" to "Đại dương",
    "forest" to "Rừng xanh",
    "midnight" to "Đêm sâu",
    "rose" to "Hoa hồng"
)

private val GROUP_ACCENT_COLORS = listOf(
    null to "Mặc định",
    0xFF2563EB to "Xanh dương",
    0xFF0D9488 to "Ngọc lục",
    0xFF7C3AED to "Tím",
    0xFFDB2777 to "Hồng",
    0xFFEA580C to "Cam"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GroupChatScreen(
    group: GroupInfo,
    currentUserId: String,
    friends: List<Friend>,
    messages: List<GroupChatMessage>,
    uploadProgress: Float? = null,
    transferStatusText: String? = null,
    resolveFileUrl: (String) -> String,
    onBack: () -> Unit,
    onSendText: (String, String?) -> Unit,
    onSendMedia: (MessageType, Uri) -> Unit,
    onMessageAction: (GroupChatMessage, String, String?) -> Unit,
    onAddMember: (String) -> Unit,
    onRemoveMember: (String) -> Unit,
    onSetRole: (String, String) -> Unit,
    onRenameGroup: (String) -> Unit,
    onChangeGroupAvatar: (Uri) -> Unit,
    onRemoveGroupAvatar: () -> Unit,
    onUpdateGroupPermissions: (Boolean, List<String>) -> Unit,
    onUpdateGroupPreferences: (Boolean?, Boolean?, String?, Long?, Boolean) -> Unit,
    onClearMessages: () -> Unit,
    onLeaveGroup: () -> Unit,
    onGalleryOpen: (String) -> Unit,
    chatFontSize: String = "medium"
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = messages.lastIndex.coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = 10_000
    )
    var initialScrollDone by remember(group.id) { mutableStateOf(false) }
    var prevLastMsgId by remember(group.id) { mutableStateOf<String?>(null) }
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var prevImeBottomPx by remember(group.id) { mutableIntStateOf(0) }
    var stickToBottomOnIme by remember(group.id) { mutableStateOf(true) }
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        }
    }
    val memberMap = remember(group.members) { group.members.associateBy { it.id } }
    val messageMap = remember(messages) { messages.associateBy { it.id } }
    val isAdmin = group.ownerId == currentUserId || group.members.any { it.id == currentUserId && it.role == "ADMIN" }
    val canEditInfo = canUserEditGroupInfo(group, currentUserId)
    val textFontSize = chatFontSp(chatFontSize)

    var text by remember(group.id) { mutableStateOf("") }
    var replyingTo by remember(group.id) { mutableStateOf<GroupChatMessage?>(null) }
    var actionMessage by remember { mutableStateOf<GroupChatMessage?>(null) }
    var editingMessage by remember { mutableStateOf<GroupChatMessage?>(null) }
    var editDraft by remember { mutableStateOf("") }

    var showAttachMenu by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var pendingImageUri by remember { mutableStateOf<Uri?>(null) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchMatchIdx by remember { mutableIntStateOf(0) }
    var pinnedIdx by remember { mutableIntStateOf(0) }
    var showGallery by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }

    var viewerImage by remember { mutableStateOf<Pair<String, String>?>(null) }
    var viewerVideo by remember { mutableStateOf<Pair<String, String>?>(null) }

    // Audio recording & playback
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var playingMsgId by remember { mutableStateOf<String?>(null) }
    var playingTitle by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    val showScrollToBottom by remember { derivedStateOf { listState.canScrollForward } }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder?.stop(); recorder?.release() }
            runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
        }
    }

    val startVoiceRecording: () -> Unit = {
        val file = File(context.cacheDir, "zager_group_voice_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        runCatching {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(96_000)
            mr.setAudioSamplingRate(44_100)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            recordingFile = file
            isRecording = true
        }.onFailure {
            runCatching { mr.release() }
            Toast.makeText(context, "Không thể ghi âm: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val stopVoiceRecording: (Boolean) -> Unit = { send ->
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        isRecording = false
        val file = recordingFile
        recordingFile = null
        if (send && file != null && file.exists() && file.length() > 0L) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            onSendMedia(MessageType.AUDIO, uri)
        } else {
            file?.delete()
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceRecording()
        else Toast.makeText(context, "Cần quyền micro để gửi tin nhắn thoại", Toast.LENGTH_SHORT).show()
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pendingImageUri = uri
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onSendMedia(MessageType.VIDEO, uri)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onSendMedia(MessageType.FILE, uri)
    }
    val groupAvatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onChangeGroupAvatar(uri)
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.id, group.id) {
        if (messages.isEmpty()) {
            prevLastMsgId = null
            return@LaunchedEffect
        }
        val lastIdx = (listState.layoutInfo.totalItemsCount - 1)
            .coerceAtLeast(messages.lastIndex)
            .coerceAtLeast(0)
        val curLastId = messages.lastOrNull()?.id
        if (!initialScrollDone) {
            listState.scrollToItem(lastIdx, 10_000)
            initialScrollDone = true
            prevLastMsgId = curLastId
            return@LaunchedEffect
        }
        val isNewTailMessage = curLastId != null && curLastId != prevLastMsgId
        prevLastMsgId = curLastId
        if (!showSearch && isNewTailMessage && (isNearBottom || messages.lastOrNull()?.fromUserId == currentUserId)) {
            runCatching { listState.animateScrollToItem(lastIdx) }
        }
    }

    LaunchedEffect(imeBottomPx, isNearBottom) {
        if (imeBottomPx == 0 && prevImeBottomPx == 0) {
            stickToBottomOnIme = isNearBottom
        }
    }

    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > prevImeBottomPx && stickToBottomOnIme && messages.isNotEmpty() && !showSearch) {
            val lastIdx = (listState.layoutInfo.totalItemsCount - 1)
                .coerceAtLeast(messages.lastIndex)
                .coerceAtLeast(0)
            listState.scrollToItem(lastIdx, 10_000)
        } else if (imeBottomPx == 0) {
            stickToBottomOnIme = isNearBottom
        }
        prevImeBottomPx = imeBottomPx
    }

    val wallpaperModifier = remember(group.wallpaper) {
        groupWallpaperModifier(group.wallpaper)
    }

    val bubbleAccent = group.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { showSettings = true }
                    ) {
                        AvatarBadge(
                            name = group.name,
                            color = Color(0xFF0EA5E9),
                            sizeDp = 36,
                            avatarUrl = group.avatarFileId?.let(resolveFileUrl)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f, fill = false)) {
                            Text(
                                group.name,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${group.members.size} thành viên",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                actions = {
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) searchQuery = "" }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Tìm tin nhắn")
                    }
                    IconButton(onClick = { showGallery = true }) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Kho ảnh & tệp")
                    }
                    IconButton(onClick = { showMembers = true }) {
                        Icon(Icons.Rounded.Group, contentDescription = "Thành viên")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Cài đặt nhóm")
                    }
                }
            )
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                if (uploadProgress != null) {
                    LinearProgressIndicator(progress = { uploadProgress }, modifier = Modifier.fillMaxWidth())
                    if (!transferStatusText.isNullOrBlank()) {
                        Text(
                            text = transferStatusText,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                }
                val reply = replyingTo
                if (reply != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Reply,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Trả lời ${reply.senderName}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (reply.type == MessageType.TEXT) reply.content else (reply.fileName ?: reply.type.name),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(onClick = { replyingTo = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Hủy trả lời")
                        }
                    }
                }

                val mentionQuery = remember(text) {
                    Regex("(?:^|\\s)@([a-z0-9._-]*)$", RegexOption.IGNORE_CASE).find(text)?.groupValues?.getOrNull(1)
                }
                val mentionCandidates = remember(mentionQuery, group.members, currentUserId) {
                    if (mentionQuery == null) emptyList()
                    else group.members.filter {
                        it.id != currentUserId && (mentionQuery.isBlank() ||
                            it.username.contains(mentionQuery, ignoreCase = true) ||
                            it.displayName.contains(mentionQuery, ignoreCase = true))
                    }
                }
                if (mentionCandidates.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        mentionCandidates.forEach { cand ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    text = text.replace(Regex("@([a-z0-9._-]*)$", RegexOption.IGNORE_CASE), "@${cand.username} ")
                                },
                                label = { Text("@${cand.username} • ${cand.displayName}", maxLines = 1) }
                            )
                        }
                    }
                }
                if (showEmojiBar && !isRecording) {
                    QuickEmojiBar { em -> text += em }
                }

                if (isRecording) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text("Đang ghi âm tin nhắn thoại...", color = MaterialTheme.colorScheme.error)
                        }
                        Row {
                            TextButton(onClick = { stopVoiceRecording(false) }) { Text("Hủy") }
                            Button(onClick = { stopVoiceRecording(true) }) { Text("Gửi") }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            IconButton(onClick = { showAttachMenu = true }) {
                                Icon(Icons.Rounded.AddCircleOutline, contentDescription = "Đính kèm")
                            }
                            DropdownMenu(expanded = showAttachMenu, onDismissRequest = { showAttachMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Gửi ảnh") },
                                    leadingIcon = { Icon(Icons.Rounded.Image, null) },
                                    onClick = { showAttachMenu = false; imagePicker.launch("image/*") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Gửi video") },
                                    leadingIcon = { Icon(Icons.Rounded.Videocam, null) },
                                    onClick = { showAttachMenu = false; videoPicker.launch("video/*") }
                                )
                                DropdownMenuItem(
                                    text = { Text("Gửi tệp") },
                                    leadingIcon = { Icon(Icons.Rounded.AttachFile, null) },
                                    onClick = { showAttachMenu = false; filePicker.launch("*/*") }
                                )
                            }
                        }
                        IconButton(onClick = { showEmojiBar = !showEmojiBar }) {
                            Icon(Icons.Rounded.EmojiEmotions, contentDescription = "Emoji", tint = if (showEmojiBar) bubbleAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Nhắn trong ${group.name}") },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp)
                        )
                        if (text.isBlank()) {
                            IconButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                    if (granted) startVoiceRecording()
                                    else audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            ) {
                                Icon(Icons.Rounded.Mic, contentDescription = "Ghi âm")
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val clean = text.trim()
                                    if (clean.isNotEmpty()) {
                                        onSendText(clean, replyingTo?.id)
                                        text = ""
                                        replyingTo = null
                                        showEmojiBar = false
                                    }
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Gửi", tint = bubbleAccent)
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .then(wallpaperModifier)
        ) {
            if (showSearch) {
                val matchedIndices = remember(messages, searchQuery) {
                    if (searchQuery.isBlank()) emptyList()
                    else {
                        val q = searchQuery.trim().lowercase()
                        messages.mapIndexedNotNull { idx, m ->
                            if (!m.isDeleted && (m.content.lowercase().contains(q) || (m.fileName?.lowercase()?.contains(q) == true) || m.senderName.lowercase().contains(q))) idx else null
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            searchMatchIdx = 0
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Tìm trong nhóm...") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, null) }
                    )
                    if (matchedIndices.isNotEmpty()) {
                        val safeIdx = searchMatchIdx.coerceIn(0, matchedIndices.lastIndex)
                        Text("${safeIdx + 1}/${matchedIndices.size}", style = MaterialTheme.typography.labelSmall)
                        IconButton(onClick = {
                            val next = (safeIdx - 1 + matchedIndices.size) % matchedIndices.size
                            searchMatchIdx = next
                            scope.launch { listState.animateScrollToItem(matchedIndices[next]) }
                        }) { Icon(Icons.Rounded.KeyboardArrowUp, "Trước") }
                        IconButton(onClick = {
                            val next = (safeIdx + 1) % matchedIndices.size
                            searchMatchIdx = next
                            scope.launch { listState.animateScrollToItem(matchedIndices[next]) }
                        }) { Icon(Icons.Rounded.KeyboardArrowDown, "Sau") }
                    }
                    IconButton(onClick = { searchQuery = ""; showSearch = false }) { Icon(Icons.Rounded.Close, "Đóng") }
                }
            }

            if (playingMsgId != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(playingTitle ?: "Đang phát tin nhắn thoại...", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = {
                            runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
                            mediaPlayer = null
                            playingMsgId = null
                            playingTitle = null
                        }) { Text("Dừng") }
                    }
                }
            }

            val pinnedList = remember(messages) { messages.filter { it.isPinned && !it.isDeleted } }
            if (pinnedList.isNotEmpty()) {
                val safePinIdx = pinnedIdx.coerceIn(0, pinnedList.lastIndex)
                val currentPin = pinnedList[safePinIdx]
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val idx = messages.indexOfFirst { it.id == currentPin.id }
                            if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (pinnedList.size > 1) "Tin nhắn đã ghim (${safePinIdx + 1}/${pinnedList.size}) • ${currentPin.senderName}" else "Tin nhắn đã ghim • ${currentPin.senderName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                if (currentPin.type == MessageType.TEXT) currentPin.content else (currentPin.fileName ?: currentPin.type.name),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (pinnedList.size > 1) {
                            IconButton(onClick = { pinnedIdx = (safePinIdx + 1) % pinnedList.size }) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Tin ghim tiếp", modifier = Modifier.size(18.dp))
                            }
                        }
                        TextButton(onClick = { onMessageAction(currentPin, "unpin", null) }) {
                            Text("Bỏ ghim", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            val dayLabels = remember(messages) { messages.map { formatDaySeparatorVi(it.timestamp) } }
            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(messages, key = { _, m -> m.id }) { index, message ->
                    val prevMsg = if (index > 0) messages[index - 1] else null
                    val dayLabel = dayLabels[index]
                    val prevDayLabel = if (index > 0) dayLabels[index - 1] else null
                    if (dayLabel != prevDayLabel) {
                        DateSeparatorPill(dayLabel)
                    }
                    if (message.type == MessageType.SYSTEM) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    } else {
                        val mine = message.fromUserId == currentUserId
                        val isGrouped = prevMsg != null && prevMsg.type != MessageType.SYSTEM && prevMsg.fromUserId == message.fromUserId && (message.timestamp - prevMsg.timestamp) < 180_000L && dayLabel == prevDayLabel
                        val senderMember = memberMap[message.fromUserId]
                        val senderAvatar = senderMember?.avatarFileId?.let(resolveFileUrl)
                        val senderDisplay = senderMember?.displayName ?: message.senderName
                        val repliedMsg = message.replyToMessageId?.let { messageMap[it] }

                        SwipeToReplyBox(
                            enabled = !message.isDeleted,
                            onReply = { replyingTo = message }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = if (isGrouped) 0.dp else 4.dp),
                                horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                if (!mine) {
                                    if (isGrouped) {
                                        Spacer(Modifier.width(28.dp))
                                    } else {
                                        AvatarBadge(
                                            name = senderDisplay,
                                            color = Color(0xFF64748B),
                                            sizeDp = 28,
                                            avatarUrl = senderAvatar
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                }

                                Column(
                                    horizontalAlignment = if (mine) Alignment.End else Alignment.Start
                                ) {
                                    if (!mine && !isGrouped) {
                                        Text(
                                            text = senderDisplay,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                                        )
                                    }

                                    Surface(
                                        color = if (mine) bubbleAccent else MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.combinedClickable(
                                            onClick = {
                                                if (!message.isDeleted) {
                                                    val fid = message.fileId
                                                    val url = fid?.let(resolveFileUrl)
                                                    when (message.type) {
                                                        MessageType.IMAGE -> if (url != null) viewerImage = url to (message.fileName ?: "image.jpg")
                                                        MessageType.VIDEO -> if (url != null) viewerVideo = url to (message.fileName ?: "video.mp4")
                                                        MessageType.FILE -> if (url != null) onGalleryOpen(url)
                                                        MessageType.AUDIO -> if (url != null) {
                                                            if (playingMsgId == message.id) {
                                                                runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
                                                                mediaPlayer = null
                                                                playingMsgId = null
                                                                playingTitle = null
                                                            } else {
                                                                runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
                                                                val mp = MediaPlayer()
                                                                runCatching {
                                                                    mp.setDataSource(url)
                                                                    mp.setOnPreparedListener {
                                                                        it.start()
                                                                        playingMsgId = message.id
                                                                        playingTitle = "${senderDisplay}: ${message.fileName ?: "Tin nhắn thoại"}"
                                                                    }
                                                                    mp.setOnCompletionListener {
                                                                        playingMsgId = null
                                                                        playingTitle = null
                                                                        runCatching { it.release() }
                                                                        if (mediaPlayer === it) mediaPlayer = null
                                                                    }
                                                                    mp.prepareAsync()
                                                                    mediaPlayer = mp
                                                                }.onFailure {
                                                                    runCatching { mp.release() }
                                                                    Toast.makeText(context, "Không phát được âm thanh", Toast.LENGTH_SHORT).show()
                                                                }
                                                            }
                                                        }
                                                        else -> Unit
                                                    }
                                                }
                                            },
                                            onLongClick = {
                                                if (!message.isDeleted) actionMessage = message
                                            }
                                        )
                                    ) {
                                        val textColor = if (mine) Color.White else MaterialTheme.colorScheme.onSurface
                                        Column(
                                            modifier = Modifier
                                                .widthIn(min = 64.dp, max = 285.dp)
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (repliedMsg != null && !message.isDeleted) {
                                                Surface(
                                                    color = if (mine) Color.White.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            val idx = messages.indexOfFirst { it.id == repliedMsg.id }
                                                            if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) }
                                                        }
                                                ) {
                                                    Column(Modifier.padding(6.dp)) {
                                                        Text(
                                                            "↪ ${repliedMsg.senderName}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = textColor
                                                        )
                                                        Text(
                                                            if (repliedMsg.isDeleted) "Tin nhắn đã thu hồi"
                                                            else if (repliedMsg.type == MessageType.TEXT) repliedMsg.content
                                                            else (repliedMsg.fileName ?: repliedMsg.type.name),
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = textColor.copy(alpha = 0.85f)
                                                        )
                                                    }
                                                }
                                            }

                                            if (message.isDeleted) {
                                                Text(
                                                    "Tin nhắn đã thu hồi",
                                                    fontStyle = FontStyle.Italic,
                                                    color = textColor.copy(alpha = 0.75f)
                                                )
                                            } else {
                                                when (message.type) {
                                                    MessageType.IMAGE -> {
                                                        val imgUrl = message.fileId?.let(resolveFileUrl)
                                                        if (imgUrl != null) {
                                                            AsyncImage(
                                                                model = imgUrl,
                                                                contentDescription = message.fileName ?: "Ảnh",
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .heightIn(min = 120.dp, max = 230.dp)
                                                                    .clip(RoundedCornerShape(10.dp))
                                                            )
                                                        }
                                                    }
                                                    MessageType.VIDEO -> {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(Color.Black.copy(alpha = 0.25f))
                                                                .padding(10.dp)
                                                        ) {
                                                            Icon(Icons.Rounded.PlayCircleFilled, null, tint = Color.White, modifier = Modifier.size(32.dp))
                                                            Spacer(Modifier.width(8.dp))
                                                            Column(Modifier.weight(1f)) {
                                                                Text(message.fileName ?: "Video", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                                Text("Chạm để xem video trong app", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                                                            }
                                                        }
                                                    }
                                                    MessageType.AUDIO -> {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(
                                                                if (playingMsgId == message.id) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                                contentDescription = null,
                                                                tint = textColor
                                                            )
                                                            Spacer(Modifier.width(6.dp))
                                                            VoiceWaveformRow(isPlaying = playingMsgId == message.id, tint = textColor)
                                                        }
                                                    }
                                                    MessageType.FILE -> {
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Icon(Icons.Rounded.AttachFile, null, tint = textColor)
                                                            Spacer(Modifier.width(6.dp))
                                                            Column(Modifier.weight(1f)) {
                                                                Text(message.fileName ?: message.content, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                                if (message.fileSizeBytes > 0) {
                                                                    Text(formatFileSizeCompact(message.fileSizeBytes), style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.8f))
                                                                }
                                                            }
                                                        }
                                                    }
                                                    else -> {
                                                        RichChatText(
                                                            text = message.content,
                                                            textColor = textColor,
                                                            fontSize = textFontSize,
                                                            onOpenUrl = { urlStr -> onGalleryOpen(urlStr) }
                                                        )
                                                    }
                                                }
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.align(Alignment.End)
                                            ) {
                                                if (message.isPinned && !message.isDeleted) {
                                                    Icon(Icons.Rounded.PushPin, null, tint = textColor.copy(alpha = 0.8f), modifier = Modifier.size(12.dp))
                                                }
                                                if (message.editedAt != null && !message.isDeleted) {
                                                    Text("đã sửa", style = MaterialTheme.typography.labelSmall, color = textColor.copy(alpha = 0.75f))
                                                }
                                                Text(
                                                    FileUtils.formatClockHm(message.timestamp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = textColor.copy(alpha = 0.8f)
                                                )
                                            }
                                        }
                                    }

                                    if (message.reactions.isNotEmpty() && !message.isDeleted) {
                                        val grouped = message.reactions.groupBy { it.emoji }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(top = 2.dp)
                                        ) {
                                            grouped.forEach { (emoji, list) ->
                                                val mineReacted = list.any { it.userId == currentUserId }
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = if (mineReacted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                                    border = if (mineReacted) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                                    modifier = Modifier.clickable {
                                                        onMessageAction(message, if (mineReacted) "unreact" else "react", emoji)
                                                    }
                                                ) {
                                                    Text(
                                                        text = if (list.size > 1) "$emoji ${list.size}" else emoji,
                                                        fontSize = 12.sp,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (showScrollToBottom) {
                SmallFloatingActionButton(
                    onClick = {
                        if (messages.isNotEmpty()) scope.launch { listState.animateScrollToItem(messages.lastIndex) }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp),
                    shape = CircleShape,
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Cuộn xuống cuối")
                }
            }
            }
        }
    }

    // Image compression choice before upload
    val pendingImg = pendingImageUri
    if (pendingImg != null) {
        AlertDialog(
            onDismissRequest = { pendingImageUri = null },
            title = { Text("Gửi hình ảnh") },
            text = { Text("Bạn muốn nén ảnh để gửi nhanh hơn hay giữ nguyên chất lượng gốc?") },
            confirmButton = {
                Button(
                    onClick = {
                        pendingImageUri = null
                        val compressed = runCatching { FileUtils.compressImageForSending(context, pendingImg) }.getOrDefault(pendingImg)
                        onSendMedia(MessageType.IMAGE, compressed)
                    }
                ) { Text("Nén ảnh") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { pendingImageUri = null; onSendMedia(MessageType.IMAGE, pendingImg) }) {
                        Text("Ảnh gốc")
                    }
                    TextButton(onClick = { pendingImageUri = null }) { Text("Hủy") }
                }
            }
        )
    }

    // Long-press message actions
    val selectedMsg = actionMessage
    if (selectedMsg != null) {
        MessageActionDialog(
            previewText = if (selectedMsg.type == MessageType.TEXT) selectedMsg.content else (selectedMsg.fileName ?: selectedMsg.type.name),
            currentUserId = currentUserId,
            senderId = selectedMsg.fromUserId,
            messageType = selectedMsg.type,
            isDeleted = selectedMsg.isDeleted,
            isPinned = selectedMsg.isPinned,
            reactions = selectedMsg.reactions,
            onReact = { emoji, remove ->
                onMessageAction(selectedMsg, if (remove) "unreact" else "react", emoji)
            },
            onReply = { replyingTo = selectedMsg },
            onTogglePin = {
                onMessageAction(selectedMsg, if (selectedMsg.isPinned) "unpin" else "pin", null)
            },
            onEdit = {
                editingMessage = selectedMsg
                editDraft = selectedMsg.content
            },
            onRecall = {
                onMessageAction(selectedMsg, "delete", null)
            },
            onDismiss = { actionMessage = null }
        )
    }

    val editing = editingMessage
    if (editing != null) {
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Sửa tin nhắn") },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = editDraft.isNotBlank(),
                    onClick = {
                        onMessageAction(editing, "edit", editDraft.trim())
                        editingMessage = null
                    }
                ) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { editingMessage = null }) { Text("Hủy") } }
        )
    }

    // In-app media viewers
    val imgView = viewerImage
    if (imgView != null) {
        FullscreenImageViewerDialog(
            imageUrl = imgView.first,
            fileName = imgView.second,
            onDownload = {
                scope.launch {
                    FileUtils.saveUrlToDownloads(context, imgView.first, imgView.second, "image/jpeg")
                        .onSuccess { Toast.makeText(context, "Đã lưu ảnh vào Tải xuống", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, it.message ?: "Không tải được ảnh", Toast.LENGTH_SHORT).show() }
                }
            },
            onDismiss = { viewerImage = null }
        )
    }

    val vidView = viewerVideo
    if (vidView != null) {
        FullscreenVideoPlayerDialog(
            videoUrl = vidView.first,
            fileName = vidView.second,
            onDownload = {
                scope.launch {
                    FileUtils.saveUrlToDownloads(context, vidView.first, vidView.second, "video/mp4")
                        .onSuccess { Toast.makeText(context, "Đã lưu video vào Tải xuống", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, it.message ?: "Không tải được video", Toast.LENGTH_SHORT).show() }
                }
            },
            onDismiss = { viewerVideo = null }
        )
    }

    // Gallery Dialog (3 Tabs: Media Grid | Files | Links)
    if (showGallery) {
        val mediaEntries = remember(messages) {
            messages.filter {
                !it.isDeleted && it.fileId != null && (it.type == MessageType.IMAGE || it.type == MessageType.VIDEO || it.type == MessageType.FILE || it.type == MessageType.AUDIO)
            }.reversed().map { m ->
                GalleryMediaEntry(
                    id = m.id,
                    type = m.type,
                    fileId = m.fileId.orEmpty(),
                    fileName = m.fileName ?: m.content,
                    fileSizeBytes = m.fileSizeBytes,
                    subtitle = "${m.senderName} • ${formatFileSizeCompact(m.fileSizeBytes)}"
                )
            }
        }
        val linkEntries = remember(messages) {
            messages.asReversed().flatMap { m ->
                if (m.isDeleted || m.type != MessageType.TEXT) emptyList()
                else extractUrlsFromText(m.content).map { it to m.timestamp }
            }
        }
        ThreeTabGalleryDialog(
            mediaItems = mediaEntries,
            links = linkEntries,
            resolveFileUrl = resolveFileUrl,
            onOpenImage = { url, name -> viewerImage = url to name },
            onOpenVideo = { url, name -> viewerVideo = url to name },
            onOpenExternal = onGalleryOpen,
            onDismiss = { showGallery = false }
        )
    }

    // Members Dialog
    if (showMembers) {
        val memberIds = group.members.map { it.id }.toSet()
        AlertDialog(
            onDismissRequest = { showMembers = false },
            title = { Text("Thành viên nhóm (${group.members.size})") },
            text = {
                Column(Modifier.heightIn(max = 420.dp)) {
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        items(group.members, key = { it.id }) { member ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarBadge(
                                    name = member.displayName,
                                    color = Color(0xFF0EA5E9),
                                    sizeDp = 34,
                                    avatarUrl = member.avatarFileId?.let(resolveFileUrl)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(member.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        when {
                                            member.id == group.ownerId -> "Trưởng nhóm"
                                            member.role == "ADMIN" -> "Quản trị viên"
                                            else -> "Thành viên"
                                        },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                if (isAdmin && member.id != group.ownerId && member.id != currentUserId) {
                                    TextButton(onClick = { onRemoveMember(member.id) }) { Text("Xóa") }
                                }
                                if (group.ownerId == currentUserId && member.id != group.ownerId) {
                                    TextButton(
                                        onClick = { onSetRole(member.id, if (member.role == "ADMIN") "demote" else "promote") }
                                    ) {
                                        Text(if (member.role == "ADMIN") "Hạ quyền" else "Quản trị")
                                    }
                                }
                            }
                        }
                    }
                    if (isAdmin) {
                        HorizontalDivider(Modifier.padding(vertical = 6.dp))
                        Text("Thêm bạn bè", style = MaterialTheme.typography.labelLarge)
                        val addable = friends.filterNot { it.id in memberIds }
                        if (addable.isEmpty()) {
                            Text("Tất cả bạn bè đều đã ở trong nhóm.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            LazyColumn(Modifier.heightIn(max = 140.dp)) {
                                items(addable, key = { it.id }) { friend ->
                                    TextButton(onClick = { onAddMember(friend.id) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("+ ${friend.displayName}")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMembers = false }) { Text("Đóng") } }
        )
    }

    // Unified Group Settings Dialog
    if (showSettings) {
        var groupNameDraft by remember(group.id, group.name) { mutableStateOf(group.name) }
        var allowAllEdit by remember(group.id, group.allowMemberInfoEdit) { mutableStateOf(group.allowMemberInfoEdit) }
        var allowedEditorIds by remember(group.id, group.infoEditUserIds) { mutableStateOf(group.infoEditUserIds.toSet()) }
        var wallpaperDraft by remember(group.id, group.wallpaper) { mutableStateOf(group.wallpaper) }

        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Cài đặt nhóm") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AvatarBadge(
                            name = group.name,
                            color = Color(0xFF0EA5E9),
                            sizeDp = 52,
                            avatarUrl = group.avatarFileId?.let(resolveFileUrl)
                        )
                        if (canEditInfo) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedButton(onClick = { groupAvatarPicker.launch("image/*") }) {
                                    Text("Đổi ảnh nhóm")
                                }
                                if (!group.avatarFileId.isNullOrBlank()) {
                                    TextButton(onClick = onRemoveGroupAvatar) { Text("Gỡ ảnh nhóm") }
                                }
                            }
                        } else {
                            Text(
                                "Quản trị viên đã giới hạn quyền đổi tên & ảnh nhóm",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (canEditInfo) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = groupNameDraft,
                                onValueChange = { groupNameDraft = it },
                                label = { Text("Tên nhóm") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                enabled = groupNameDraft.isNotBlank() && groupNameDraft.trim() != group.name,
                                onClick = { onRenameGroup(groupNameDraft.trim()) }
                            ) { Text("Lưu") }
                        }
                    }

                    if (isAdmin) {
                        HorizontalDivider()
                        Text("Quyền chỉnh sửa tên & ảnh nhóm", style = MaterialTheme.typography.labelLarge)
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Cho phép mọi thành viên đổi", modifier = Modifier.weight(1f))
                            Switch(checked = allowAllEdit, onCheckedChange = { allowAllEdit = it })
                        }
                        if (!allowAllEdit) {
                            Text("Chọn thành viên được phép đổi:", style = MaterialTheme.typography.labelMedium)
                            group.members.filter { it.id != group.ownerId && it.role != "ADMIN" }.forEach { member ->
                                val checked = member.id in allowedEditorIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            allowedEditorIds = if (checked) allowedEditorIds - member.id else allowedEditorIds + member.id
                                        },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { on ->
                                            allowedEditorIds = if (on) allowedEditorIds + member.id else allowedEditorIds - member.id
                                        }
                                    )
                                    Text(member.displayName)
                                }
                            }
                        }
                        Button(
                            onClick = { onUpdateGroupPermissions(allowAllEdit, allowedEditorIds.toList()) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Lưu quyền đổi thông tin nhóm")
                        }
                    }

                    HorizontalDivider()
                    Text("Giao diện & thông báo", style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GROUP_WALLPAPERS.forEach { (key, label) ->
                            FilterChip(
                                selected = group.wallpaper == key,
                                onClick = {
                                    wallpaperDraft = key
                                    onUpdateGroupPreferences(null, null, key, null, false)
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = wallpaperDraft,
                            onValueChange = { wallpaperDraft = it },
                            label = { Text("Mã màu nền (#RRGGBB)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onUpdateGroupPreferences(null, null, wallpaperDraft.trim(), null, false) }) {
                            Text("Áp dụng")
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GROUP_ACCENT_COLORS.forEach { (colorVal, label) ->
                            FilterChip(
                                selected = group.accentColor == colorVal,
                                onClick = { onUpdateGroupPreferences(null, null, null, colorVal, true) },
                                label = { Text(label) }
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tắt thông báo nhóm")
                        Switch(checked = group.muted, onCheckedChange = { onUpdateGroupPreferences(it, null, null, null, false) })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Ghim nhóm lên đầu")
                        Switch(checked = group.pinned, onCheckedChange = { onUpdateGroupPreferences(null, it, null, null, false) })
                    }

                    HorizontalDivider()
                    OutlinedButton(onClick = { showSettings = false; showMembers = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Quản lý thành viên (${group.members.size})")
                    }
                    OutlinedButton(onClick = { showSettings = false; showGallery = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Kho ảnh & tệp nhóm")
                    }
                    OutlinedButton(onClick = { showSettings = false; showSearch = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Tìm kiếm tin nhắn")
                    }
                    OutlinedButton(
                        onClick = { showSettings = false; confirmClear = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Xóa tin nhắn (chỉ phía mình)")
                    }
                    Button(
                        onClick = { showSettings = false; confirmLeave = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Rời nhóm")
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("Đóng") } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Xóa tin nhắn nhóm") },
            text = { Text("Lịch sử tin nhắn nhóm sẽ chỉ bị xóa trên tài khoản của bạn. Các thành viên khác vẫn thấy bình thường.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = { confirmClear = false; onClearMessages() }
                ) { Text("Xóa phía mình") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Hủy") } }
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Rời nhóm ${group.name}?") },
            text = { Text("Bạn sẽ không còn nhận tin nhắn từ nhóm này. Nếu bạn là Trưởng nhóm, quyền trưởng nhóm sẽ tự động chuyển cho thành viên khác.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = { confirmLeave = false; onLeaveGroup() }
                ) { Text("Rời nhóm") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Hủy") } }
        )
    }
}

private fun groupWallpaperModifier(wallpaper: String): Modifier {
    val clean = wallpaper.trim()
    val brush = when (clean.lowercase()) {
        "aurora" -> Brush.verticalGradient(listOf(Color(0xFF0F172A), Color(0xFF134E4A), Color(0xFF0F172A)))
        "sunset" -> Brush.verticalGradient(listOf(Color(0xFF431407), Color(0xFF9A3412), Color(0xFF1E1B4B)))
        "ocean" -> Brush.verticalGradient(listOf(Color(0xFF0C4A6E), Color(0xFF0369A1), Color(0xFF0F172A)))
        "forest" -> Brush.verticalGradient(listOf(Color(0xFF052E16), Color(0xFF14532D), Color(0xFF0F172A)))
        "midnight" -> Brush.verticalGradient(listOf(Color(0xFF020617), Color(0xFF1E1B4B)))
        "rose" -> Brush.verticalGradient(listOf(Color(0xFF4C0519), Color(0xFF831843), Color(0xFF1F2937)))
        else -> {
            if (clean.startsWith("#")) {
                val parsed = runCatching { Color(android.graphics.Color.parseColor(clean)) }.getOrNull()
                if (parsed != null) return Modifier.background(parsed)
            }
            null
        }
    }
    return if (brush != null) Modifier.background(brush) else Modifier
}

private fun formatFileSizeCompact(bytes: Long): String {
    return when {
        bytes <= 0L -> ""
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }
}
