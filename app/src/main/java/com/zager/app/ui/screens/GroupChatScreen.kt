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
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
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
    chatFontSize: String = "medium",
    allGroups: List<GroupInfo> = emptyList(),
    stickers: List<com.zager.app.data.PersonalSticker> = emptyList(),
    scheduledMessages: List<com.zager.app.data.ScheduledMessageItem> = emptyList(),
    polls: List<com.zager.app.data.GroupPoll> = emptyList(),
    readReceipts: List<com.zager.app.data.GroupReadReceipt> = emptyList(),
    onForwardMessage: (GroupChatMessage, List<Pair<String, String>>) -> Unit = { _, _ -> },
    onSendSticker: (com.zager.app.data.PersonalSticker) -> Unit = {},
    onAddSticker: (Uri) -> Unit = {},
    onDeleteSticker: (com.zager.app.data.PersonalSticker) -> Unit = {},
    onScheduleMessage: (String, Int) -> Unit = { _, _ -> },
    onCancelScheduled: (String) -> Unit = {},
    onCreatePoll: (String, List<String>, Boolean) -> Unit = { _, _, _ -> },
    onVotePoll: (String, Int) -> Unit = { _, _ -> },
    onRefreshPolls: () -> Unit = {},
    listenTogetherState: com.zager.app.data.ListenTogetherState? = null,
    listenPositionMs: Long = 0L,
    listenDurationMs: Long = 0L,
    listenVolume: Float = 0.85f,
    onSearchYoutube: suspend (String) -> Result<List<com.zager.app.data.MusicTrack>> = { Result.success(emptyList()) },
    onSearchMusic: suspend (String) -> Result<List<com.zager.app.data.MusicTrack>> = { Result.success(emptyList()) },
    onUploadListenAudio: suspend (Uri, String) -> Result<com.zager.app.data.MusicTrack> = { _, _ -> Result.failure(Exception("Chưa hỗ trợ")) },
    onListenVolumeChange: (Float) -> Unit = {},
    onListenTogetherAction: (action: String, track: com.zager.app.data.MusicTrack?, positionMs: Long, extra: String?) -> Unit = { _, _, _, _ -> },
    sleepTimerLabel: String = "",
    onFetchLyrics: suspend (com.zager.app.data.MusicTrack) -> Result<com.zager.app.data.LyricsResult> = { Result.failure(Exception("Chưa hỗ trợ")) },
    onLoadPlaylists: suspend () -> Result<List<com.zager.app.data.ListenPlaylist>> = { Result.success(emptyList()) },
    onCreatePlaylist: suspend (String, List<com.zager.app.data.MusicTrack>) -> Result<com.zager.app.data.ListenPlaylist> = { _, _ -> Result.failure(Exception("Chưa hỗ trợ")) },
    onAddToPlaylist: suspend (String, com.zager.app.data.MusicTrack) -> Result<com.zager.app.data.ListenPlaylist> = { _, _ -> Result.failure(Exception("Chưa hỗ trợ")) },
    onDeletePlaylist: suspend (String) -> Result<Unit> = { Result.success(Unit) },
    onUpdatePlaylistTracks: suspend (String, String, List<com.zager.app.data.MusicTrack>) -> Result<com.zager.app.data.ListenPlaylist> = { _, _, _ -> Result.failure(Exception("Chưa hỗ trợ")) },
    onLoadPlaylistIntoRoom: (List<com.zager.app.data.MusicTrack>, Boolean) -> Unit = { _, _ -> },
    onSetSleepTimerMinutes: (Int?) -> Unit = {},
    onSetSleepAfterTrack: () -> Unit = {},
    onActivityAction: (activity: String, action: String, extras: org.json.JSONObject) -> Unit = { _, _, _ -> },
    onLoadActivityState: suspend () -> Unit = {},
    onLoadActivityLeaderboard: suspend () -> Result<com.zager.app.data.ActivityLeaderboardResult> = { Result.failure(Exception("Chưa hỗ trợ")) },
    onExportWhiteboardUri: (Uri) -> Unit = {},
    onRetryMessage: (String) -> Unit = {}
) {
    val actRoomKey = remember(group.id) { com.zager.app.util.ActivitySessionStore.groupRoomKey(group.id) }
    val allActRooms by com.zager.app.util.ActivitySessionStore.roomsByKey.collectAsState()
    val actRooms = allActRooms[actRoomKey].orEmpty()
    val actWatchReacts by com.zager.app.util.ActivitySessionStore.watchReactions.collectAsState()
    val actPresets by com.zager.app.util.ActivitySessionStore.presets.collectAsState()
    val actTriviaCats by com.zager.app.util.ActivitySessionStore.triviaCategories.collectAsState()
    var showActivityPicker by remember { mutableStateOf(false) }
    var selectedActivity by remember(group.id) { mutableStateOf("") }
    var activityMinimized by remember(group.id) { mutableStateOf(false) }
    var showActivityLeaderboard by remember { mutableStateOf(false) }
    var actLbLoading by remember { mutableStateOf(false) }
    var actLbData by remember { mutableStateOf<com.zager.app.data.ActivityLeaderboardResult?>(null) }
    LaunchedEffect(actRoomKey) { onLoadActivityState() }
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
    var actionMessageBounds by remember { mutableStateOf<Rect?>(null) }
    val clipboardManager = LocalClipboardManager.current
    var editingMessage by remember { mutableStateOf<GroupChatMessage?>(null) }
    var editDraft by remember { mutableStateOf("") }

    var showAttachMenu by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showListenPicker by remember { mutableStateOf(false) }
    var showListenQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var savePlaylistTrack by remember { mutableStateOf<com.zager.app.data.MusicTrack?>(null) }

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
    var recordingFile by remember(group.id) { mutableStateOf<File?>(null) }
    var recorder by remember(group.id) { mutableStateOf<MediaRecorder?>(null) }
    var isRecording by remember(group.id) { mutableStateOf(false) }
    var previewVoiceFile by remember(group.id) { mutableStateOf<File?>(null) }
    var previewDurationMs by remember(group.id) { mutableIntStateOf(0) }
    var previewPosMs by remember(group.id) { mutableIntStateOf(0) }
    var previewPlaying by remember(group.id) { mutableStateOf(false) }
    var previewPlayer by remember(group.id) { mutableStateOf<MediaPlayer?>(null) }
    var playingMsgId by remember { mutableStateOf<String?>(null) }
    var playingTitle by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    val showScrollToBottom by remember { derivedStateOf { listState.canScrollForward } }

    DisposableEffect(group.id) {
        onDispose {
            runCatching { recorder?.stop(); recorder?.release() }
            runCatching { mediaPlayer?.stop(); mediaPlayer?.release() }
            runCatching { previewPlayer?.stop(); previewPlayer?.release() }
            previewVoiceFile?.let { runCatching { it.delete() } }
        }
    }

    LaunchedEffect(previewPlaying) {
        while (previewPlaying) {
            val mp = previewPlayer ?: break
            runCatching { previewPosMs = mp.currentPosition.coerceIn(0, previewDurationMs.coerceAtLeast(1)) }
            kotlinx.coroutines.delay(80L)
        }
    }

    val discardVoicePreview: () -> Unit = {
        runCatching { previewPlayer?.stop(); previewPlayer?.release() }
        previewPlayer = null
        previewPlaying = false
        previewPosMs = 0
        previewDurationMs = 0
        previewVoiceFile?.let { runCatching { it.delete() } }
        previewVoiceFile = null
    }

    val toggleVoicePreviewPlay: () -> Unit = {
        val file = previewVoiceFile
        if (file != null) {
            val existing = previewPlayer
            if (existing != null && previewPlaying) {
                runCatching { existing.pause() }
                previewPlaying = false
            } else if (existing != null) {
                runCatching { existing.start(); previewPlaying = true }
            } else {
                runCatching {
                    val mp = MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        setOnCompletionListener {
                            previewPlaying = false
                            previewPosMs = 0
                            runCatching { seekTo(0) }
                        }
                        prepare()
                        if (previewPosMs in 1 until duration) seekTo(previewPosMs)
                        start()
                    }
                    previewDurationMs = mp.duration.coerceAtLeast(1000)
                    previewPlayer = mp
                    previewPlaying = true
                }.onFailure { Toast.makeText(context, "Không phát lại được bản ghi", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    val sendVoicePreview: () -> Unit = {
        val file = previewVoiceFile
        if (file != null) {
            runCatching { previewPlayer?.stop(); previewPlayer?.release() }
            previewPlayer = null
            previewPlaying = false
            previewPosMs = 0
            previewDurationMs = 0
            previewVoiceFile = null
            runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file) }
                .onSuccess { onSendMedia(MessageType.AUDIO, it) }
                .onFailure { Toast.makeText(context, "Không gửi được tin thoại", Toast.LENGTH_SHORT).show() }
        }
    }

    val startVoiceRecording: () -> Unit = {
        discardVoicePreview()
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

    val stopVoiceRecording: (Boolean) -> Unit = { preview ->
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        isRecording = false
        val file = recordingFile
        recordingFile = null
        if (preview && file != null && file.exists() && file.length() > 512L) {
            previewVoiceFile = file
            previewDurationMs = runCatching {
                val mp = MediaPlayer().apply { setDataSource(file.absolutePath); prepare() }
                val d = mp.duration.coerceAtLeast(1000)
                mp.release()
                d
            }.getOrDefault(1000)
            previewPosMs = 0
        } else {
            file?.delete()
            if (preview) Toast.makeText(context, "Bản ghi quá ngắn", Toast.LENGTH_SHORT).show()
        }
    }

    val audioPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceRecording()
        else Toast.makeText(context, "Cần quyền micro để gửi tin nhắn thoại", Toast.LENGTH_SHORT).show()
    }

    var showStickerDialog by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showPollsDialog by remember { mutableStateOf(false) }
    var forwardTarget by remember { mutableStateOf<GroupChatMessage?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        uris.forEach { uri ->
            val mime = context.contentResolver.getType(uri).orEmpty()
            if (mime.startsWith("video/")) onSendMedia(MessageType.VIDEO, uri)
            else onSendMedia(MessageType.IMAGE, uri)
        }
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

    val zc = com.zager.app.ui.theme.LocalZagerColors.current
    var showGroupMoreMenu by remember { mutableStateOf(false) }
    var showAttachDrawer by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = zc.glassSurfaceStrong,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { showSettings = true }
                    ) {
                        AvatarBadge(
                            name = group.name,
                            color = Color(0xFFA78BFA),
                            sizeDp = 38,
                            avatarUrl = group.avatarFileId?.let(resolveFileUrl)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f, fill = false)) {
                            Text(
                                group.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "${group.members.size} thành viên",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                    IconButton(onClick = { showActivityPicker = true }) {
                        Text("🎮", fontSize = 18.sp)
                    }
                    Box {
                        IconButton(onClick = { showGroupMoreMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Thêm tùy chọn")
                        }
                        DropdownMenu(
                            expanded = showGroupMoreMenu,
                            onDismissRequest = { showGroupMoreMenu = false },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = zc.glassSurfaceStrong,
                            border = BorderStroke(1.dp, zc.glassBorderStrong)
                        ) {
                            DropdownMenuItem(
                                text = { Text("Nghe chung") },
                                leadingIcon = { Text("🎧", fontSize = 16.sp) },
                                onClick = { showGroupMoreMenu = false; showListenPicker = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Tìm tin nhắn") },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                onClick = { showGroupMoreMenu = false; showSearch = !showSearch; if (!showSearch) searchQuery = "" }
                            )
                            DropdownMenuItem(
                                text = { Text("Kho ảnh & tệp") },
                                leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null) },
                                onClick = { showGroupMoreMenu = false; showGallery = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Thành viên (${group.members.size})") },
                                leadingIcon = { Icon(Icons.Rounded.Group, null) },
                                onClick = { showGroupMoreMenu = false; showMembers = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Cài đặt nhóm") },
                                leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                                onClick = { showGroupMoreMenu = false; showSettings = true }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
            Column(modifier = Modifier.fillMaxWidth()) {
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
                            Button(onClick = { stopVoiceRecording(true) }) { Text("Dừng & nghe thử") }
                        }
                    }
                } else if (previewVoiceFile != null) {
                    val durSec = (previewDurationMs / 1000).coerceAtLeast(1)
                    val curSec = ((if (previewPlaying || previewPosMs > 0) previewPosMs else previewDurationMs) / 1000).coerceAtLeast(0)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(onClick = { discardVoicePreview() }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Xóa bản ghi", tint = MaterialTheme.colorScheme.error)
                        }
                        IconButton(onClick = { toggleVoicePreviewPlay() }) {
                            Icon(
                                imageVector = if (previewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (previewPlaying) "Tạm dừng" else "Nghe thử",
                                tint = bubbleAccent
                            )
                        }
                        Slider(
                            value = if (previewDurationMs > 0) (previewPosMs.toFloat() / previewDurationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                            onValueChange = { frac ->
                                val seekMs = (frac * previewDurationMs).toInt()
                                previewPosMs = seekMs
                                runCatching { previewPlayer?.seekTo(seekMs) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        Text("%d:%02d".format(curSec / 60, curSec % 60), style = MaterialTheme.typography.labelSmall)
                        IconButton(onClick = { sendVoicePreview() }) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Gửi tin thoại", tint = bubbleAccent)
                        }
                    }
                } else {
                    ZagerFloatingComposer(
                        value = text,
                        onValueChange = { text = it },
                        placeholder = "Nhắn trong ${group.name}...",
                        drawerOpen = showAttachDrawer,
                        onToggleDrawer = { showAttachDrawer = !showAttachDrawer },
                        drawerItems = listOf(
                            ZagerAttachOption("🖼️", "Ảnh/Video") {
                                showAttachDrawer = false
                                mediaPicker.launch(arrayOf("image/*", "video/*"))
                            },
                            ZagerAttachOption("📎", "Tệp tin") {
                                showAttachDrawer = false
                                filePicker.launch("*/*")
                            },
                            ZagerAttachOption("🎮", "Hoạt động") {
                                showAttachDrawer = false
                                showActivityPicker = true
                            },
                            ZagerAttachOption("📊", "Bình chọn") {
                                showAttachDrawer = false
                                onRefreshPolls()
                                showPollsDialog = true
                            },
                            ZagerAttachOption("🎭", "Sticker") {
                                showAttachDrawer = false
                                showStickerDialog = true
                            },
                            ZagerAttachOption("😊", "Emoji") {
                                showAttachDrawer = false
                                showEmojiBar = !showEmojiBar
                            },
                            ZagerAttachOption("⏰", "Hẹn giờ") {
                                showAttachDrawer = false
                                showScheduleDialog = true
                            },
                            ZagerAttachOption("🎧", "Nghe chung") {
                                showAttachDrawer = false
                                showListenPicker = true
                            }
                        ),
                        onSend = {
                            val clean = text.trim()
                            if (clean.isNotEmpty()) {
                                onSendText(clean, replyingTo?.id)
                                text = ""
                                replyingTo = null
                                showEmojiBar = false
                                showAttachDrawer = false
                            }
                        },
                        onMicClick = {
                            showAttachDrawer = false
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (granted) startVoiceRecording()
                            else audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    )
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

            if (listenTogetherState != null && listenTogetherState.groupId == group.id) {
                ListenTogetherBanner(
                    state = listenTogetherState,
                    currentUserId = currentUserId,
                    positionMs = listenPositionMs,
                    durationMs = listenDurationMs,
                    volume = listenVolume,
                    onJoin = { onListenTogetherAction("join", null, 0L, null) },
                    onDismissInvite = { onListenTogetherAction("dismiss", null, 0L, null) },
                    onTogglePlay = {
                        val nextAct = if (listenTogetherState.isPlaying) "pause" else "resume"
                        onListenTogetherAction(nextAct, listenTogetherState.currentTrack, listenPositionMs, null)
                    },
                    onSeek = { targetMs -> onListenTogetherAction("seek", null, targetMs, null) },
                    onSkip = { onListenTogetherAction("skip", null, 0L, "force") },
                    onResync = { onListenTogetherAction("resync", null, listenPositionMs, null) },
                    onOpenQueue = { showListenQueue = true },
                    onAddSong = { showListenPicker = true },
                    onToggleMv = { onListenTogetherAction("toggle_mv", null, 0L, null) },
                    onToggleHostOnly = { onListenTogetherAction("toggle_host_only", null, 0L, null) },
                    onVolumeChange = onListenVolumeChange,
                    onReact = { emoji -> onListenTogetherAction("react", null, 0L, emoji) },
                    onCloseOrLeave = {
                        val canClose = !listenTogetherState.hostOnly || listenTogetherState.hostUserId == currentUserId
                        onListenTogetherAction(if (canClose) "close" else "leave", null, 0L, null)
                    },
                    sleepTimerLabel = sleepTimerLabel,
                    onOpenLyrics = { showLyrics = true },
                    onToggleLoop = { onListenTogetherAction("set_loop", null, 0L, null) },
                    onToggleShuffle = { onListenTogetherAction("toggle_shuffle", null, 0L, null) },
                    onSaveTrack = { savePlaylistTrack = listenTogetherState.currentTrack },
                    onOpenSleepTimer = { showSleepTimer = true }
                )
            }
            ActivityDockBanner(
                activeRooms = actRooms,
                selectedActivity = selectedActivity,
                minimized = activityMinimized,
                currentUserId = currentUserId,
                watchReactions = actWatchReacts,
                wheelPresets = actPresets,
                triviaCategories = actTriviaCats,
                onSelectActivity = { selectedActivity = it },
                onSetMinimized = { activityMinimized = it },
                onOpenPicker = { showActivityPicker = true },
                onOpenLeaderboard = {
                    showActivityLeaderboard = true
                    actLbLoading = true
                    scope.launch {
                        onLoadActivityLeaderboard().onSuccess { actLbData = it }
                        actLbLoading = false
                    }
                },
                onAction = onActivityAction,
                onLocalStroke = { actId, st -> com.zager.app.util.ActivitySessionStore.appendLocalStroke(actRoomKey, actId, st) },
                onLocalWatchReact = { em -> com.zager.app.util.ActivitySessionStore.pushLocalReaction(em) },
                onSearchYoutube = onSearchYoutube,
                onExportWhiteboardUri = onExportWhiteboardUri
            )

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
                    if (message.type == MessageType.GAME_RESULT) {
                        GameResultChatCard(
                            rawContent = message.content,
                            onRematch = { act, extras ->
                                selectedActivity = act
                                activityMinimized = false
                                onActivityAction(act, "start", extras)
                            }
                        )
                    } else if (message.type == MessageType.SYSTEM) {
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

                                    var msgBounds by remember { mutableStateOf<Rect?>(null) }
                                    Surface(
                                        color = if (mine) bubbleAccent else MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .onGloballyPositioned { msgBounds = it.boundsInWindow() }
                                            .combinedClickable(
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
                                                if (!message.isDeleted) {
                                                    actionMessageBounds = msgBounds
                                                    actionMessage = message
                                                }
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
                                                        val vidUrl = message.fileId?.let(resolveFileUrl)
                                                        Column(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .background(Color.Black.copy(alpha = 0.28f))
                                                        ) {
                                                            if (vidUrl != null) {
                                                                VideoThumbnailPreview(
                                                                    videoUrl = vidUrl,
                                                                    showCenterPlay = true,
                                                                    showDurationBadge = true,
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .height(148.dp)
                                                                )
                                                            }
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                                            ) {
                                                                Icon(Icons.Rounded.PlayCircleFilled, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                                                Spacer(Modifier.width(6.dp))
                                                                Column(Modifier.weight(1f)) {
                                                                    Text(message.fileName ?: "Video", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                                                    Text("Chạm để phát ngay", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                                                                }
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
                                                if (mine && (message.status == "QUEUED" || message.status == "FAILED")) {
                                                    val isFailed = message.status == "FAILED"
                                                    Text(
                                                        text = if (isFailed) "• gửi lỗi, thử lại" else "• chờ mạng",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (isFailed) MaterialTheme.colorScheme.error else textColor.copy(alpha = 0.75f),
                                                        modifier = if (isFailed) Modifier.clickable { onRetryMessage(message.id) } else Modifier
                                                    )
                                                }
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
                val otherReaders = readReceipts.filter { it.userId != currentUserId }
                if (otherReaders.isNotEmpty()) {
                    item(key = "group_read_receipts") {
                        Text(
                            text = "Đã xem: " + otherReaders.take(5).joinToString(", ") { it.displayName } +
                                if (otherReaders.size > 5) " +${otherReaders.size - 5}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        )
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



    forwardTarget?.let { target ->
        ForwardMessageDialog(
            friends = friends,
            groups = allGroups,
            onConfirm = { targets -> onForwardMessage(target, targets) },
            onDismiss = { forwardTarget = null }
        )
    }

    if (showStickerDialog) {
        StickerPickerDialog(
            stickers = stickers,
            resolveFileUrl = resolveFileUrl,
            onPickBuiltin = { txt -> onSendText(txt, replyingTo?.id); replyingTo = null },
            onPickCustom = { stk -> onSendSticker(stk) },
            onAddSticker = onAddSticker,
            onDeleteSticker = onDeleteSticker,
            onDismiss = { showStickerDialog = false }
        )
    }

    if (showScheduleDialog) {
        ScheduleMessageDialog(
            pending = scheduledMessages.filter { it.targetKind == "group" && it.targetId == group.id },
            onCreate = { content, mins -> onScheduleMessage(content, mins) },
            onCancelItem = onCancelScheduled,
            onDismiss = { showScheduleDialog = false }
        )
    }

    if (showPollsDialog) {
        GroupPollsDialog(
            currentUserId = currentUserId,
            polls = polls,
            onVote = onVotePoll,
            onCreatePoll = onCreatePoll,
            onDismiss = { showPollsDialog = false }
        )
    }

    // Long-press message actions
    val selectedMsg = actionMessage
    if (selectedMsg != null) {
        val copyText = selectedMsg.content.ifBlank { selectedMsg.fileName ?: "" }.trim()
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
            onForward = { forwardTarget = selectedMsg },
            onCopy = if (copyText.isNotBlank()) {
                {
                    clipboardManager.setText(AnnotatedString(copyText))
                    Toast.makeText(context, "Đã sao chép", Toast.LENGTH_SHORT).show()
                }
            } else null,
            anchorBounds = actionMessageBounds,
            bubbleColor = if (selectedMsg.fromUserId == currentUserId) bubbleAccent else MaterialTheme.colorScheme.surfaceVariant,
            imagePreviewUrl = if (selectedMsg.type == MessageType.IMAGE && !selectedMsg.isDeleted) selectedMsg.fileId?.let(resolveFileUrl) else null,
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
            onDismiss = {
                actionMessage = null
                actionMessageBounds = null
            }
        )
    }

    val editing = editingMessage
    if (editing != null) {
        SoftGlassDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Sửa tin nhắn") },
            text = {
                OutlinedTextField(shape = SoftGlassFieldShape, 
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
        val imageGallery = remember(messages) {
            messages.filter { it.type == MessageType.IMAGE && !it.isDeleted && !it.fileId.isNullOrBlank() }
                .map {
                    ViewerGalleryImage(
                        url = resolveFileUrl(it.fileId!!),
                        fileName = it.fileName ?: "image.jpg",
                        mimeType = it.mimeType ?: "image/jpeg"
                    )
                }
        }
        val startIdx = remember(imageGallery, imgView.first) {
            imageGallery.indexOfFirst { it.url == imgView.first }.coerceAtLeast(0)
        }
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
            onDismiss = { viewerImage = null },
            gallery = imageGallery,
            initialIndex = startIdx,
            onDownloadItem = { item ->
                scope.launch {
                    FileUtils.saveUrlToDownloads(context, item.url, item.fileName, item.mimeType)
                        .onSuccess { Toast.makeText(context, "Đã lưu ảnh vào Tải xuống", Toast.LENGTH_SHORT).show() }
                        .onFailure { Toast.makeText(context, it.message ?: "Không tải được ảnh", Toast.LENGTH_SHORT).show() }
                }
            }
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
        SoftGlassDialog(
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

        SoftGlassDialog(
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
                            OutlinedTextField(shape = SoftGlassFieldShape, 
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
                        OutlinedTextField(shape = SoftGlassFieldShape, 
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
        SoftGlassDialog(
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
        SoftGlassDialog(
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

    if (showActivityPicker) {
        ActivityPickerDialog(
            activeIds = actRooms.keys,
            onPick = { actId ->
                showActivityPicker = false
                selectedActivity = actId
                activityMinimized = false
                if (!actRooms.containsKey(actId)) {
                    if (actId == "watch") {
                        com.zager.app.util.ActivitySessionStore.ensureLocalWatchSlot(actRoomKey, group.id)
                    } else {
                        val extras = if (actId == "trivia") org.json.JSONObject().put("category", "Tất cả").put("totalQuestions", 5) else org.json.JSONObject()
                        onActivityAction(actId, "start", extras)
                    }
                }
            },
            onOpenLeaderboard = {
                showActivityPicker = false
                showActivityLeaderboard = true
                actLbLoading = true
                scope.launch {
                    onLoadActivityLeaderboard().onSuccess { actLbData = it }
                    actLbLoading = false
                }
            },
            onDismiss = { showActivityPicker = false }
        )
    }
    if (showActivityLeaderboard) {
        ActivityLeaderboardDialog(
            loading = actLbLoading,
            data = actLbData,
            onDismiss = { showActivityLeaderboard = false }
        )
    }
    if (showListenPicker) {
        val roomMatches = listenTogetherState != null && listenTogetherState.groupId == group.id
        MultiSourceMusicPickerDialog(
            title = "🎧 Nghe nhạc chung nhóm (Full bài)",
            onSearchYoutube = onSearchYoutube,
            onSearchQuick30s = onSearchMusic,
            onUploadAudioFile = onUploadListenAudio,
            hasActiveRoom = roomMatches,
            onPlayNow = { track ->
                showListenPicker = false
                val canPlay = !roomMatches || !listenTogetherState!!.hostOnly || listenTogetherState.hostUserId == currentUserId
                onListenTogetherAction(if (canPlay) "play" else "queue_add", track, 0L, null)
            },
            onAddToQueue = { track ->
                showListenPicker = false
                onListenTogetherAction("queue_add", track, 0L, null)
            },
            onDismiss = { showListenPicker = false },
            onLoadPlaylists = onLoadPlaylists,
            onLoadPlaylistIntoRoom = { tracks, replace ->
                showListenPicker = false
                onLoadPlaylistIntoRoom(tracks, replace)
            },
            onDeletePlaylist = onDeletePlaylist,
            onUpdatePlaylistTracks = onUpdatePlaylistTracks
        )
    }
    if (showListenQueue && listenTogetherState != null && listenTogetherState.groupId == group.id) {
        val canCtl = !listenTogetherState.hostOnly || listenTogetherState.hostUserId == currentUserId
        ListenQueueDialog(
            queue = listenTogetherState.queue,
            canControl = canCtl,
            onAddSong = { showListenPicker = true },
            onRemove = { tid -> onListenTogetherAction("queue_remove", null, 0L, tid) },
            onDismiss = { showListenQueue = false },
            currentUserId = currentUserId,
            onVote = { tid -> onListenTogetherAction("vote_track", null, 0L, tid) },
            onMove = { tid, dir -> onListenTogetherAction("move_track", null, 0L, "$tid|$dir") },
            onSaveTrack = { t -> savePlaylistTrack = t }
        )
    }
    if (showLyrics && listenTogetherState != null && listenTogetherState.groupId == group.id) {
        val canSeek = !listenTogetherState.hostOnly || listenTogetherState.hostUserId == currentUserId
        KaraokeLyricsDialog(
            track = listenTogetherState.currentTrack,
            positionMs = listenPositionMs,
            canSeek = canSeek,
            onFetchLyrics = onFetchLyrics,
            onSeek = { targetMs -> onListenTogetherAction("seek", null, targetMs, null) },
            onDismiss = { showLyrics = false }
        )
    }
    if (savePlaylistTrack != null) {
        SaveToPlaylistDialog(
            track = savePlaylistTrack!!,
            onLoadPlaylists = onLoadPlaylists,
            onCreatePlaylist = onCreatePlaylist,
            onAddToPlaylist = onAddToPlaylist,
            onDone = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() },
            onDismiss = { savePlaylistTrack = null }
        )
    }
    if (showSleepTimer) {
        SleepTimerDialog(
            currentLabel = sleepTimerLabel,
            onSelectMinutes = onSetSleepTimerMinutes,
            onAfterTrack = onSetSleepAfterTrack,
            onDismiss = { showSleepTimer = false }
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
