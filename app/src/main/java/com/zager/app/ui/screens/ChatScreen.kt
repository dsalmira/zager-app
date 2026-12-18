package com.zager.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import java.io.File
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.zager.app.data.ChatMessage
import com.zager.app.data.ChatPreferences
import com.zager.app.data.Friend
import com.zager.app.data.MessageType
import com.zager.app.util.FileUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    currentUserId: String,
    friend: Friend,
    messages: List<ChatMessage>,
    uploadProgress: Float?,
    transferStatusText: String?,
    resolveFileUrl: (String) -> String,
    onBack: () -> Unit,
    onSendText: (String, String?) -> Unit,
    initialDraft: String = "",
    onDraftChange: (String) -> Unit = {},
    onMessageAction: (ChatMessage, String, String?) -> Unit = { _, _, _ -> },
    onLoadOlder: () -> Unit = {},
    chatPreferences: ChatPreferences = ChatPreferences(),
    onChatPreferencesChange: (ChatPreferences) -> Unit = {},
    onBlockUser: () -> Unit = {},
    onClearMessages: () -> Unit = {},
    onGalleryOpen: (String) -> Unit = {},
    friendIsTyping: Boolean = false,
    connectionActive: Boolean = true,
    onTypingChanged: (Boolean) -> Unit = {},
    onSendMedia: (type: MessageType, uri: Uri) -> Unit,
    onSendP2PFile: (uri: Uri) -> Unit,
    onStartCall: (isVideo: Boolean) -> Unit,
    chatFontSize: String = "medium"
) {
    val context = LocalContext.current
    val textFontSize = chatFontSp(chatFontSize)
    var inputText by remember(friend.id) { mutableStateOf(initialDraft) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showProfileSheet by remember { mutableStateOf(false) }
    var pinnedIdx by remember { mutableIntStateOf(0) }
    var searchMatchIdx by remember { mutableIntStateOf(0) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showGallery by remember { mutableStateOf(false) }
    var pendingImageToSend by remember { mutableStateOf<Uri?>(null) }
    var viewingMedia by remember { mutableStateOf<Pair<MessageType, Triple<String, String, String>>?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editText by remember { mutableStateOf("") }
    var replyMessage by remember(friend.id) { mutableStateOf<ChatMessage?>(null) }
    var showChatSettings by remember { mutableStateOf(false) }
    var editablePreferences by remember(friend.id, chatPreferences) { mutableStateOf(chatPreferences) }
    var accentHex by remember(friend.id, chatPreferences.accentColor) { mutableStateOf(chatPreferences.accentColor?.let { "#%08X".format(it) } ?: "") }
    val chatBackground = remember(chatPreferences.wallpaper) {
        runCatching { Color(android.graphics.Color.parseColor(chatPreferences.wallpaper)) }.getOrNull()
    }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var recording by remember { mutableStateOf(false) }
    var audioRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (messages.lastIndex + if (messages.size >= 50) 1 else 0).coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = 10_000
    )
    val scope = rememberCoroutineScope()
    val pinnedMessages = remember(messages) { messages.filter { it.isPinned && !it.isDeleted } }
    var initialScrollDone by remember(friend.id) { mutableStateOf(false) }
    var prevLastMsgId by remember(friend.id) { mutableStateOf<String?>(null) }
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var prevImeBottomPx by remember(friend.id) { mutableIntStateOf(0) }
    var stickToBottomOnIme by remember(friend.id) { mutableStateOf(true) }
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount == 0 || lastVisible >= info.totalItemsCount - 2
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { audioRecorder?.stop() }
            runCatching { audioRecorder?.release() }
            audioRecorder = null
            recording = false
        }
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.id, friendIsTyping, friend.id) {
        if (messages.isEmpty()) {
            prevLastMsgId = null
            return@LaunchedEffect
        }
        val lastIdx = (listState.layoutInfo.totalItemsCount - 1)
            .coerceAtLeast(messages.lastIndex + if (messages.size >= 50) 1 else 0)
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
        if (isNewTailMessage && (isNearBottom || messages.lastOrNull()?.fromUserId == currentUserId)) {
            listState.animateScrollToItem(lastIdx)
        } else if (friendIsTyping && isNearBottom) {
            listState.animateScrollToItem(lastIdx)
        }
    }

    LaunchedEffect(imeBottomPx, isNearBottom) {
        if (imeBottomPx == 0 && prevImeBottomPx == 0) {
            stickToBottomOnIme = isNearBottom
        }
    }

    LaunchedEffect(imeBottomPx) {
        if (imeBottomPx > prevImeBottomPx && stickToBottomOnIme && messages.isNotEmpty()) {
            val lastIdx = (listState.layoutInfo.totalItemsCount - 1)
                .coerceAtLeast(messages.lastIndex + if (messages.size >= 50) 1 else 0)
                .coerceAtLeast(0)
            listState.scrollToItem(lastIdx, 10_000)
        } else if (imeBottomPx == 0) {
            stickToBottomOnIme = isNearBottom
        }
        prevImeBottomPx = imeBottomPx
    }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) pendingImageToSend = uri
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val (uri, _) = FileUtils.createCameraPhotoUri(context)
            pendingCameraUri = uri
            takePhotoLauncher.launch(uri)
        } else {
            Toast.makeText(context, "Cần quyền Camera để chụp ảnh", Toast.LENGTH_SHORT).show()
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> pendingImageToSend = uri }

    val pickVideoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { onSendMedia(MessageType.VIDEO, it) } }

    val pickServerFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { onSendMedia(MessageType.FILE, it) } }

    val pickP2PFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { onSendP2PFile(it) } }

    val startAudioRecording: () -> Unit = {
        runCatching {
            val file = File(context.cacheDir, "zager_voice_${System.currentTimeMillis()}.m4a")
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(64_000)
            recorder.setAudioSamplingRate(32_000)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
            audioRecorder = recorder
            recordingFile = file
            recording = true
        }.onFailure { Toast.makeText(context, "Không thể bắt đầu ghi âm", Toast.LENGTH_SHORT).show() }
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startAudioRecording() else Toast.makeText(context, "Cần quyền Micro để ghi âm", Toast.LENGTH_SHORT).show()
    }
    val ringtonePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val selected = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)?.toString() ?: "default"
        editablePreferences = editablePreferences.copy(notificationSound = selected)
    }

    fun stopAndSendVoiceNote() {
        val recorder = audioRecorder ?: return
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
        audioRecorder = null
        recording = false
        recordingFile?.let { file ->
            runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) }
                .onSuccess { onSendMedia(MessageType.AUDIO, it) }
        }
        recordingFile = null
    }

    Scaffold(
        containerColor = chatBackground ?: MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { showProfileSheet = true }
                    ) {
                        AvatarBadge(
                            name = friend.displayName,
                            color = Color(friend.avatarColor),
                            sizeDp = 38,
                            avatarUrl = friend.avatarFileId?.let(resolveFileUrl)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = friend.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = when {
                                    !connectionActive -> "Đang kết nối lại…"
                                    friendIsTyping -> "Đang nhập…"
                                    friend.isOnline -> "Đang trực tuyến"
                                    else -> formatLastSeenVi(friend.lastSeenAt)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (!connectionActive) MaterialTheme.colorScheme.error else if (friendIsTyping) MaterialTheme.colorScheme.primary else if (friend.isOnline) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { searchQuery = if (searchQuery.isBlank()) " " else "" }) {
                        Icon(imageVector = Icons.Rounded.Search, contentDescription = "Tìm trong cuộc trò chuyện")
                    }
                    IconButton(onClick = { showGallery = true }) { Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Ảnh và tệp đã gửi") }
                    IconButton(onClick = { editablePreferences = chatPreferences; showChatSettings = true }) {
                        Icon(imageVector = Icons.Rounded.Settings, contentDescription = "Tùy chọn cuộc trò chuyện")
                    }
                    IconButton(onClick = { onStartCall(false) }) {
                        Icon(imageVector = Icons.Rounded.Call, contentDescription = "Gọi thoại", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { onStartCall(true) }) {
                        Icon(imageVector = Icons.Rounded.Videocam, contentDescription = "Gọi video", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (replyMessage != null) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Trả lời: ${replyMessage?.content?.take(48)}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = { replyMessage = null }) { Text("Hủy") }
                        }
                    }
                    if (searchQuery.isNotEmpty()) {
                        val qTrim = if (searchQuery == " ") "" else searchQuery.trim()
                        val matched = remember(messages, qTrim) {
                            if (qTrim.isBlank()) emptyList()
                            else messages.mapIndexedNotNull { idx, m ->
                                if (!m.isDeleted && (m.content.contains(qTrim, true) || (m.fileName?.contains(qTrim, true) == true))) idx else null
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            OutlinedTextField(
                                value = if (searchQuery == " ") "" else searchQuery,
                                onValueChange = { searchQuery = it; searchMatchIdx = 0 },
                                placeholder = { Text("Tìm tin nhắn") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (matched.isNotEmpty()) {
                                val safeIdx = searchMatchIdx.coerceIn(0, matched.lastIndex)
                                Text("${safeIdx + 1}/${matched.size}", style = MaterialTheme.typography.labelSmall)
                                IconButton(onClick = {
                                    val next = (safeIdx - 1 + matched.size) % matched.size
                                    searchMatchIdx = next
                                    scope.launch { listState.animateScrollToItem(matched[next] + if (messages.size >= 50) 1 else 0) }
                                }) { Icon(Icons.Rounded.KeyboardArrowUp, "Trước") }
                                IconButton(onClick = {
                                    val next = (safeIdx + 1) % matched.size
                                    searchMatchIdx = next
                                    scope.launch { listState.animateScrollToItem(matched[next] + if (messages.size >= 50) 1 else 0) }
                                }) { Icon(Icons.Rounded.KeyboardArrowDown, "Sau") }
                            }
                            IconButton(onClick = { searchQuery = "" }) { Icon(Icons.Rounded.Close, "Đóng") }
                        }
                    }
                    if (showEmojiBar) {
                        QuickEmojiBar { em ->
                            inputText += em
                            onDraftChange(inputText)
                        }
                    }
                    if (uploadProgress != null) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Text(
                                text = transferStatusText ?: "Đang truyền (${(uploadProgress * 100).toInt()}%)...",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            LinearProgressIndicator(progress = { uploadProgress }, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { showAttachSheet = true }) {
                            Icon(imageVector = Icons.Rounded.AttachFile, contentDescription = "Đính kèm", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { showEmojiBar = !showEmojiBar }) {
                            Icon(imageVector = Icons.Rounded.EmojiEmotions, contentDescription = "Emoji", tint = if (showEmojiBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it; onDraftChange(it); onTypingChanged(it.isNotBlank()) },
                            placeholder = { Text("Nhắn tin trực tuyến...") },
                            maxLines = 4,
                            shape = RoundedCornerShape(22.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                unfocusedBorderColor = Color.Transparent,
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    if (inputText.isNotBlank()) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable(enabled = inputText.isNotBlank()) {
                                    onSendText(inputText.trim(), replyMessage?.id)
                                    inputText = ""
                                    onDraftChange("")
                                    replyMessage = null
                                    showEmojiBar = false
                                    onTypingChanged(false)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Gửi",
                                tint = if (inputText.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        val showScrollToBottom by remember { derivedStateOf { listState.canScrollForward } }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (pinnedMessages.isNotEmpty()) {
                val safePinIdx = pinnedIdx.coerceIn(0, pinnedMessages.lastIndex)
                val pinned = pinnedMessages[safePinIdx]
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val idx = messages.indexOfFirst { it.id == pinned.id }
                            if (idx >= 0) {
                                scope.launch {
                                    listState.animateScrollToItem(idx + if (messages.size >= 50) 1 else 0)
                                }
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (pinnedMessages.size > 1) "📌 Tin nhắn đã ghim (${safePinIdx + 1}/${pinnedMessages.size})" else "📌 Tin nhắn đã ghim",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = pinned.content.ifBlank { pinned.fileName ?: "Tệp đính kèm" },
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (pinnedMessages.size > 1) {
                            IconButton(onClick = { pinnedIdx = (safePinIdx + 1) % pinnedMessages.size }) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Tin ghim tiếp", modifier = Modifier.size(18.dp))
                            }
                        }
                        TextButton(onClick = { onMessageAction(pinned, "unpin", null) }) {
                            Text("Bỏ ghim")
                        }
                    }
                }
            }
            val messageMap = remember(messages) { messages.associateBy { it.id } }
            val dayLabels = remember(messages) { messages.map { formatDaySeparatorVi(it.timestamp) } }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (messages.size >= 50) {
                    item(key = "load_older") {
                        TextButton(onClick = onLoadOlder, modifier = Modifier.fillMaxWidth()) { Text("Tải tin nhắn cũ hơn") }
                    }
                }
                itemsIndexed(messages, key = { _, m -> m.id }) { index, message ->
                    val prevMsg = if (index > 0) messages[index - 1] else null
                    val dayLabel = dayLabels[index]
                    val prevDayLabel = if (index > 0) dayLabels[index - 1] else null
                    if (dayLabel != prevDayLabel) {
                        DateSeparatorPill(dayLabel)
                    }
                    if (message.type == MessageType.SYSTEM) {
                        Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)) {
                                Text(
                                    text = message.content,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                )
                            }
                        }
                    } else {
                        val isMe = message.fromUserId == currentUserId
                        val isGrouped = prevMsg != null && prevMsg.type != MessageType.SYSTEM && prevMsg.fromUserId == message.fromUserId && (message.timestamp - prevMsg.timestamp) < 180_000L && dayLabel == prevDayLabel
                        val fileUrl = message.fileId?.let { resolveFileUrl(it) }
                        SwipeToReplyBox(
                            enabled = !message.isDeleted,
                            onReply = { replyMessage = message }
                        ) {
                            Box(modifier = Modifier.padding(top = if (isGrouped) 0.dp else 4.dp)) {
                            MessageBubble(
                                message = message,
                                isMe = isMe,
                                myBubbleColor = chatPreferences.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary,
                                fontSize = textFontSize,
                                replyText = message.replyToMessageId?.let { replyId -> messageMap[replyId]?.content },
                                fileUrl = fileUrl,
                                onOpenImage = { url ->
                                    viewingMedia = MessageType.IMAGE to Triple(
                                        url,
                                        message.fileName ?: "zager_${message.id}.jpg",
                                        message.mimeType ?: "image/jpeg"
                                    )
                                },
                                onOpenVideo = { url ->
                                    viewingMedia = MessageType.VIDEO to Triple(
                                        url,
                                        message.fileName ?: "zager_${message.id}.mp4",
                                        message.mimeType ?: "video/mp4"
                                    )
                                },
                                onOpenUrl = { url ->
                                    if (!FileUtils.openExternalUrl(context, url)) {
                                        Toast.makeText(context, "Không thể mở liên kết tệp", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onJumpToReply = {
                                    val targetId = message.replyToMessageId ?: return@MessageBubble
                                    val idx = messages.indexOfFirst { it.id == targetId }
                                    if (idx >= 0) {
                                        scope.launch {
                                            listState.animateScrollToItem(idx + if (messages.size >= 50) 1 else 0)
                                        }
                                    }
                                },
                                onLongPress = { selectedMessage = message }
                            )
                            }
                        }
                    }
                }
                if (friendIsTyping) {
                    item(key = "typing_indicator") {
                        Spacer(Modifier.height(4.dp))
                        TypingIndicatorBubble()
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

    selectedMessage?.let { message ->
        MessageActionDialog(
            previewText = message.content.ifBlank { message.fileName ?: "Tệp đính kèm" },
            currentUserId = currentUserId,
            senderId = message.fromUserId,
            messageType = message.type,
            isDeleted = message.isDeleted,
            isPinned = message.isPinned,
            reactions = message.reactions,
            onReact = { emoji, remove ->
                onMessageAction(message, if (remove) "unreact" else "react", emoji)
            },
            onReply = { replyMessage = message },
            onTogglePin = { onMessageAction(message, if (message.isPinned) "unpin" else "pin", null) },
            onEdit = { editText = message.content; editMessage = message },
            onRecall = { onMessageAction(message, "delete", null) },
            onDismiss = { selectedMessage = null }
        )
    }
    editMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { editMessage = null },
            title = { Text("Sửa tin nhắn") },
            text = { OutlinedTextField(value = editText, onValueChange = { editText = it }, label = { Text("Nội dung") }) },
            confirmButton = { TextButton(onClick = { onMessageAction(message, "edit", editText); editMessage = null }) { Text("Lưu") } },
            dismissButton = { TextButton(onClick = { editMessage = null }) { Text("Hủy") } }
        )
    }
    if (showChatSettings) {
        AlertDialog(
            onDismissRequest = { showChatSettings = false },
            title = { Text("Tùy chọn với ${friend.displayName}") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = editablePreferences.nickname,
                        onValueChange = { editablePreferences = editablePreferences.copy(nickname = it) },
                        label = { Text("Biệt danh của ${friend.displayName} (cả 2 thấy)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = editablePreferences.myNickname,
                        onValueChange = { editablePreferences = editablePreferences.copy(myNickname = it) },
                        label = { Text("Biệt danh của bạn trong chat này (cả 2 thấy)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Hình nền cuộc trò chuyện", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("", "#18222F", "#1B2E26", "#2B1D2E", "#F1F5F9", "#FDF2F8").forEach { hex ->
                            val swatchColor = if (hex.isEmpty()) MaterialTheme.colorScheme.background else runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(MaterialTheme.colorScheme.background)
                            val selected = editablePreferences.wallpaper.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                                    .clickable { editablePreferences = editablePreferences.copy(wallpaper = hex) }
                            )
                        }
                    }
                    OutlinedTextField(value = editablePreferences.wallpaper, onValueChange = { editablePreferences = editablePreferences.copy(wallpaper = it) }, label = { Text("Mã màu nền (ví dụ #18222F)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = accentHex, onValueChange = { raw ->
                        accentHex = raw
                        val parsed = runCatching { android.graphics.Color.parseColor(raw).toLong() }.getOrNull()
                        editablePreferences = editablePreferences.copy(accentColor = parsed)
                    }, label = { Text("Màu bong bóng (#RRGGBB)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = {
                        val intent = android.content.Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Âm báo Zager")
                            putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, editablePreferences.notificationSound.takeIf { it != "default" }?.let(Uri::parse))
                        }
                        ringtonePickerLauncher.launch(intent)
                    }) { Text(if (editablePreferences.notificationSound == "default") "Chọn âm báo" else "Đã chọn âm báo • Chạm để đổi") }
                    SettingSwitchRow("Tắt thông báo", "Im lặng cuộc trò chuyện này", editablePreferences.muted) { editablePreferences = editablePreferences.copy(muted = it) }
                    SettingSwitchRow("Ẩn nội dung khóa màn hình", "Chỉ hiện có tin nhắn mới", editablePreferences.hidePreview) { editablePreferences = editablePreferences.copy(hidePreview = it) }
                    SettingSwitchRow("Ghim cuộc trò chuyện", "Đưa lên đầu danh sách", editablePreferences.pinned) { editablePreferences = editablePreferences.copy(pinned = it) }
                    SettingSwitchRow("Đánh dấu chưa đọc", "Hiện nhắc chưa đọc trong danh sách chat", editablePreferences.unread) { editablePreferences = editablePreferences.copy(unread = it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { showChatSettings = false; searchQuery = " " }) { Text("Tìm tin nhắn") }
                        TextButton(onClick = { showChatSettings = false; showGallery = true }) { Text("Ảnh & Tệp") }
                    }
                    TextButton(onClick = { showChatSettings = false; confirmClear = true }) {
                        Text("Xóa tin nhắn (chỉ phía bạn)", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onChatPreferencesChange(editablePreferences); showChatSettings = false }) { Text("Lưu") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = onBlockUser) { Text("Chặn") }
                    TextButton(onClick = { showChatSettings = false }) { Text("Đóng") }
                }
            }
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Xóa tin nhắn?") },
            text = { Text("Lịch sử đoạn chat với ${friend.displayName} sẽ chỉ bị xóa trên máy bạn.") },
            confirmButton = {
                TextButton(onClick = { onClearMessages(); confirmClear = false }) {
                    Text("Xóa", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Hủy") } }
        )
    }

    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Gửi ảnh, video & tệp không giới hạn dung lượng",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AttachOption(
                        icon = Icons.Rounded.CameraAlt,
                        label = "Chụp ảnh",
                        onClick = {
                            showAttachSheet = false
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                val (uri, _) = FileUtils.createCameraPhotoUri(context)
                                pendingCameraUri = uri
                                takePhotoLauncher.launch(uri)
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        }
                    )
                    AttachOption(
                        icon = Icons.Rounded.Image,
                        label = "Hình ảnh",
                        onClick = { showAttachSheet = false; pickImageLauncher.launch(arrayOf("image/*")) }
                    )
                    AttachOption(
                        icon = Icons.Rounded.Movie,
                        label = "Video",
                        onClick = { showAttachSheet = false; pickVideoLauncher.launch(arrayOf("video/*")) }
                    )
                    AttachOption(
                        icon = Icons.Rounded.FolderOpen,
                        label = "Tệp Server",
                        onClick = { showAttachSheet = false; pickServerFileLauncher.launch(arrayOf("*/*")) }
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    AttachOption(
                        icon = Icons.Rounded.Mic,
                        label = if (recording) "Dừng & gửi" else "Tin thoại",
                        onClick = {
                            if (recording) {
                                stopAndSendVoiceNote()
                                showAttachSheet = false
                            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                startAudioRecording()
                            } else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    )
                }
                if (recording) Text("Đang ghi âm… Nhấn ‘Dừng & gửi’ để gửi tin thoại.", color = MaterialTheme.colorScheme.error)
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showAttachSheet = false
                            if (!friend.isOnline) {
                                Toast.makeText(
                                    context,
                                    "${friend.displayName} cần online để nhận tệp P2P trực tiếp",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                pickP2PFileLauncher.launch(arrayOf("*/*"))
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(imageVector = Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Truyền thẳng P2P (Không giới hạn GB)",
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Gửi thẳng máy-sang-máy qua WebRTC, không tốn dung lượng Cloudflare",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
    if (showGallery) {
        val mediaEntries = remember(messages) {
            messages.filter {
                !it.isDeleted && it.fileId != null && (it.type == MessageType.IMAGE || it.type == MessageType.VIDEO || it.type == MessageType.AUDIO || it.type == MessageType.FILE)
            }.reversed().map { item ->
                GalleryMediaEntry(
                    id = item.id,
                    type = item.type,
                    fileId = item.fileId.orEmpty(),
                    fileName = item.fileName ?: item.content,
                    fileSizeBytes = item.fileSizeBytes,
                    subtitle = FileUtils.formatFileSize(item.fileSizeBytes)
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
            onOpenImage = { url, name -> viewingMedia = MessageType.IMAGE to Triple(url, name, "image/jpeg") },
            onOpenVideo = { url, name -> viewingMedia = MessageType.VIDEO to Triple(url, name, "video/mp4") },
            onOpenExternal = onGalleryOpen,
            onDismiss = { showGallery = false }
        )
    }
    if (showProfileSheet) {
        AlertDialog(
            onDismissRequest = { showProfileSheet = false },
            title = { Text("Hồ sơ cá nhân") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AvatarBadge(
                        name = friend.displayName,
                        color = Color(friend.avatarColor),
                        sizeDp = 72,
                        avatarUrl = friend.avatarFileId?.let(resolveFileUrl)
                    )
                    Text(friend.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("@${friend.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    if (friend.bio.isNotBlank()) {
                        Text(friend.bio, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = if (friend.isOnline) "● Đang trực tuyến" else formatLastSeenVi(friend.lastSeenAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (friend.isOnline) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { showProfileSheet = false; onStartCall(false) }) { Text("Gọi thoại") }
                    TextButton(onClick = { showProfileSheet = false; onStartCall(true) }) { Text("Video") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showProfileSheet = false; editablePreferences = chatPreferences; showChatSettings = true }) {
                    Text("Biệt danh & Cài đặt")
                }
            }
        )
    }
    viewingMedia?.let { (mediaType, info) ->
        val (mediaUrl, fileName, mimeType) = info
        val onSave: () -> Unit = {
            scope.launch {
                FileUtils.saveUrlToDownloads(context, mediaUrl, fileName, mimeType)
                    .onSuccess { Toast.makeText(context, "Đã lưu vào Downloads/Zager", Toast.LENGTH_SHORT).show() }
                    .onFailure { Toast.makeText(context, it.message ?: "Không thể tải tệp", Toast.LENGTH_SHORT).show() }
            }
        }
        if (mediaType == MessageType.VIDEO) {
            FullscreenVideoPlayerDialog(
                videoUrl = mediaUrl,
                fileName = fileName,
                onDownload = onSave,
                onDismiss = { viewingMedia = null }
            )
        } else {
            FullscreenImageViewerDialog(
                imageUrl = mediaUrl,
                fileName = fileName,
                onDownload = onSave,
                onDismiss = { viewingMedia = null }
            )
        }
    }
    pendingImageToSend?.let { imageUri ->
        AlertDialog(
            onDismissRequest = { pendingImageToSend = null },
            title = { Text("Chất lượng ảnh") },
            text = { Text("Gửi ảnh gốc giữ nguyên chất lượng hoặc nén ảnh để giảm dung lượng tải lên.") },
            confirmButton = {
                Row {
                    TextButton(onClick = { onSendMedia(MessageType.IMAGE, imageUri); pendingImageToSend = null }) { Text("Ảnh gốc") }
                    TextButton(onClick = {
                        pendingImageToSend = null
                        scope.launch {
                            val compressed = withContext(Dispatchers.IO) {
                                runCatching { FileUtils.compressImageForSending(context, imageUri) }
                            }
                            compressed
                                .onSuccess { onSendMedia(MessageType.IMAGE, it) }
                                .onFailure { Toast.makeText(context, it.message ?: "Không nén được ảnh", Toast.LENGTH_SHORT).show() }
                        }
                    }) { Text("Nén ảnh") }
                }
            },
            dismissButton = { TextButton(onClick = { pendingImageToSend = null }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun AttachOption(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: ChatMessage,
    isMe: Boolean,
    myBubbleColor: Color,
    fontSize: androidx.compose.ui.unit.TextUnit = 15.sp,
    replyText: String?,
    fileUrl: String?,
    onOpenImage: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onJumpToReply: () -> Unit,
    onLongPress: () -> Unit
) {
    val bubbleColor = if (isMe) myBubbleColor else MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (isMe) Color.White else MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 285.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isMe) 18.dp else 4.dp,
                        bottomEnd = if (isMe) 4.dp else 18.dp
                    )
                )
                .background(bubbleColor)
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
                .padding(10.dp)
        ) {
            if (replyText != null) {
                Text(
                    text = "↪ $replyText",
                    color = textColor.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onJumpToReply)
                        .padding(vertical = 2.dp)
                )
            }
            when (message.type) {
                MessageType.TEXT, MessageType.SYSTEM -> {
                    if (message.isDeleted) {
                        Text(
                            text = "Tin nhắn đã thu hồi",
                            color = textColor.copy(alpha = 0.72f),
                            fontSize = fontSize,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                        )
                    } else {
                        RichChatText(
                            text = message.content,
                            textColor = textColor,
                            fontSize = fontSize,
                            onOpenUrl = onOpenUrl
                        )
                    }
                }

                MessageType.IMAGE -> {
                    if (fileUrl != null && !message.isDeleted) {
                        AsyncImage(
                            model = fileUrl,
                            contentDescription = message.fileName ?: "Hình ảnh",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(onClick = { onOpenImage(fileUrl) }, onLongClick = onLongPress)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    Text(
                        text = if (message.isDeleted) "Tin nhắn đã thu hồi" else "${message.fileName ?: "Hình ảnh"} • ${FileUtils.formatFileSize(message.fileSizeBytes)}",
                        color = textColor.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                MessageType.VIDEO -> {
                    if (message.isDeleted) {
                        Text("Tin nhắn đã thu hồi", color = textColor, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.25f))
                                .combinedClickable(
                                    enabled = fileUrl != null,
                                    onClick = { fileUrl?.let(onOpenVideo) },
                                    onLongClick = onLongPress
                                )
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = "Phát", tint = textColor)
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = message.fileName ?: "Video",
                                    color = textColor,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Video • ${FileUtils.formatFileSize(message.fileSizeBytes)} • Nhấn để phát",
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                MessageType.FILE -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.16f))
                            .combinedClickable(
                                enabled = fileUrl != null && !message.isDeleted,
                                onClick = { fileUrl?.let(onOpenUrl) },
                                onLongClick = onLongPress
                            )
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.InsertDriveFile,
                            contentDescription = "Tệp",
                            tint = textColor,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (message.isDeleted) "Tin nhắn đã thu hồi" else (message.fileName ?: message.content),
                                color = textColor,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (!message.isDeleted) {
                                Text(
                                    text = if (fileUrl != null) "${FileUtils.formatFileSize(message.fileSizeBytes)} • Nhấn để tải"
                                    else "${FileUtils.formatFileSize(message.fileSizeBytes)} • Truyền P2P",
                                    color = textColor.copy(alpha = 0.8f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                MessageType.AUDIO -> {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.16f))
                            .combinedClickable(
                                enabled = fileUrl != null && !message.isDeleted,
                                onClick = { fileUrl?.let(onOpenUrl) },
                                onLongClick = onLongPress
                            ).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Tin thoại", tint = textColor)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (message.isDeleted) "Tin nhắn đã thu hồi" else "Phát tin thoại • ${FileUtils.formatFileSize(message.fileSizeBytes)}",
                            color = textColor,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                MessageType.CALL -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = message.content,
                            color = textColor,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (message.reactions.isNotEmpty() || message.isPinned || message.editedAt != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    message.reactions.groupingBy { it.emoji }.eachCount().forEach { (emoji, count) ->
                        Text(if (count > 1) "$emoji $count" else emoji, fontSize = 12.sp)
                    }
                    if (message.isPinned) Text("📌", fontSize = 11.sp)
                    if (message.editedAt != null) Text("đã sửa", color = textColor.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
                }
            }

            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = FileUtils.formatTimeShort(message.timestamp) + if (isMe) "  ${when (message.status) { "READ" -> "đã đọc"; "DELIVERED" -> "đã nhận"; "QUEUED" -> "đang chờ mạng"; else -> "đã gửi" }}" else "",
                color = textColor.copy(alpha = 0.65f),
                fontSize = 10.sp,
                modifier = Modifier.align(Alignment.End)
            )
        }
    }
}
