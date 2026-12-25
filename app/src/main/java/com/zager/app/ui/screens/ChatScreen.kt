package com.zager.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import java.io.File
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.rounded.Delete
import kotlinx.coroutines.delay
import androidx.compose.ui.input.pointer.pointerInput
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
    onPickWallpaperImage: (Uri) -> Unit = {},
    onBlockUser: () -> Unit = {},
    onClearMessages: () -> Unit = {},
    onGalleryOpen: (String) -> Unit = {},
    friendIsTyping: Boolean = false,
    friendTypingMode: String = "typing",
    connectionActive: Boolean = true,
    onTypingChanged: (Boolean) -> Unit = {},
    onRecordingChanged: (Boolean) -> Unit = {},
    onSendMedia: (type: MessageType, uri: Uri) -> Unit,
    onSendP2PFile: (uri: Uri) -> Unit,
    onStartCall: (isVideo: Boolean) -> Unit,
    chatFontSize: String = "medium",
    allFriends: List<Friend> = emptyList(),
    allGroups: List<com.zager.app.data.GroupInfo> = emptyList(),
    stickers: List<com.zager.app.data.PersonalSticker> = emptyList(),
    scheduledMessages: List<com.zager.app.data.ScheduledMessageItem> = emptyList(),
    onForwardMessage: (ChatMessage, List<Pair<String, String>>) -> Unit = { _, _ -> },
    onSendSticker: (com.zager.app.data.PersonalSticker) -> Unit = {},
    onAddSticker: (Uri) -> Unit = {},
    onDeleteSticker: (com.zager.app.data.PersonalSticker) -> Unit = {},
    onScheduleMessage: (String, Int) -> Unit = { _, _ -> },
    onCancelScheduled: (String) -> Unit = {},
    onOpenFriendProfile: () -> Unit = {},
    onUnfriend: () -> Unit = {},
    listenTogetherState: com.zager.app.data.ListenTogetherState? = null,
    listenPositionMs: Long = 0L,
    listenDurationMs: Long = 0L,
    listenVolume: Float = 0.85f,
    listenReactions: List<Pair<Long, String>> = emptyList(),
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
    onExportWhiteboardUri: (Uri) -> Unit = {}
) {
    val actRoomKey = remember(currentUserId, friend.id) { com.zager.app.util.ActivitySessionStore.dmRoomKey(currentUserId, friend.id) }
    val allActRooms by com.zager.app.util.ActivitySessionStore.roomsByKey.collectAsState()
    val actRooms = allActRooms[actRoomKey].orEmpty()
    val actWatchReacts by com.zager.app.util.ActivitySessionStore.watchReactions.collectAsState()
    val actPresets by com.zager.app.util.ActivitySessionStore.presets.collectAsState()
    val actTriviaCats by com.zager.app.util.ActivitySessionStore.triviaCategories.collectAsState()
    var showActivityPicker by remember { mutableStateOf(false) }
    var selectedActivity by remember(friend.id) { mutableStateOf("") }
    var activityMinimized by remember(friend.id) { mutableStateOf(false) }
    var showActivityLeaderboard by remember { mutableStateOf(false) }
    var actLbLoading by remember { mutableStateOf(false) }
    var actLbData by remember { mutableStateOf<com.zager.app.data.ActivityLeaderboardResult?>(null) }
    LaunchedEffect(actRoomKey) { onLoadActivityState() }
    val context = LocalContext.current
    val textFontSize = chatFontSp(chatFontSize)
    var inputText by remember(friend.id) { mutableStateOf(initialDraft) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showListenPicker by remember { mutableStateOf(false) }
    var showListenQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var savePlaylistTrack by remember { mutableStateOf<com.zager.app.data.MusicTrack?>(null) }
    var recordingLocked by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var waveformBars by remember { mutableStateOf(List(22) { 0.14f }) }
    var micDragX by remember { mutableStateOf(0f) }
    var micDragY by remember { mutableStateOf(0f) }
    var showStickerDialog by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var forwardMessageTarget by remember { mutableStateOf<ChatMessage?>(null) }
    var selectedMessageBounds by remember { mutableStateOf<Rect?>(null) }
    val clipboardManager = LocalClipboardManager.current
    var showProfileSheet by remember { mutableStateOf(false) }
    var pinnedIdx by remember { mutableIntStateOf(0) }
    var searchMatchIdx by remember { mutableIntStateOf(0) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var showGallery by remember { mutableStateOf(false) }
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
    var previewVoiceFile by remember(friend.id) { mutableStateOf<File?>(null) }
    var previewDurationMs by remember(friend.id) { mutableIntStateOf(0) }
    var previewPosMs by remember(friend.id) { mutableIntStateOf(0) }
    var previewPlaying by remember(friend.id) { mutableStateOf(false) }
    var previewWaveform by remember(friend.id) { mutableStateOf<List<Float>>(List(24) { 0.35f }) }
    var previewPlayer by remember(friend.id) { mutableStateOf<MediaPlayer?>(null) }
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
    DisposableEffect(friend.id) {
        onDispose {
            runCatching { audioRecorder?.stop() }
            runCatching { audioRecorder?.release() }
            audioRecorder = null
            recording = false
            runCatching { previewPlayer?.stop(); previewPlayer?.release() }
            previewPlayer = null
            previewVoiceFile?.let { runCatching { it.delete() } }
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
        if (success && uri != null) onSendMedia(MessageType.IMAGE, uri)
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

    val pickMediaLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        uris.forEach { uri ->
            val mime = context.contentResolver.getType(uri).orEmpty()
            if (mime.startsWith("video/")) onSendMedia(MessageType.VIDEO, uri)
            else onSendMedia(MessageType.IMAGE, uri)
        }
    }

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
            onRecordingChanged(true)
        }.onFailure { Toast.makeText(context, "Không thể bắt đầu ghi âm", Toast.LENGTH_SHORT).show() }
    }
    val audioPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startAudioRecording() else Toast.makeText(context, "Cần quyền Micro để ghi âm", Toast.LENGTH_SHORT).show()
    }
    val ringtonePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val selected = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)?.toString() ?: "default"
        val next = editablePreferences.copy(notificationSound = selected)
        editablePreferences = next
        onChatPreferencesChange(next)
    }
    val wallpaperImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPickWallpaperImage(uri)
    }

    fun discardVoicePreview() {
        runCatching { previewPlayer?.stop(); previewPlayer?.release() }
        previewPlayer = null
        previewPlaying = false
        previewPosMs = 0
        previewDurationMs = 0
        previewVoiceFile?.let { runCatching { it.delete() } }
        previewVoiceFile = null
    }

    fun stopRecordingForPreview() {
        val recorder = audioRecorder ?: return
        runCatching { recorder.stop() }
        runCatching { recorder.release() }
        audioRecorder = null
        recording = false
        recordingLocked = false
        micDragX = 0f
        micDragY = 0f
        onRecordingChanged(false)
        val file = recordingFile
        recordingFile = null
        if (file == null || !file.exists() || file.length() < 512L) {
            file?.let { runCatching { it.delete() } }
            Toast.makeText(context, "Bản ghi quá ngắn", Toast.LENGTH_SHORT).show()
            return
        }
        discardVoicePreview()
        previewWaveform = waveformBars
        previewVoiceFile = file
        previewDurationMs = runCatching {
            val mp = MediaPlayer().apply { setDataSource(file.absolutePath); prepare() }
            val d = mp.duration.coerceAtLeast(1000)
            mp.release()
            d
        }.getOrDefault((recordingSeconds * 1000).coerceAtLeast(1000))
        previewPosMs = 0
    }

    fun toggleVoicePreviewPlay() {
        val file = previewVoiceFile ?: return
        val existing = previewPlayer
        if (existing != null && previewPlaying) {
            runCatching { existing.pause() }
            previewPlaying = false
            return
        }
        if (existing != null) {
            runCatching { existing.start(); previewPlaying = true }
            return
        }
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

    fun sendVoicePreview() {
        val file = previewVoiceFile ?: return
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

    LaunchedEffect(previewPlaying) {
        while (previewPlaying) {
            val mp = previewPlayer ?: break
            runCatching { previewPosMs = mp.currentPosition.coerceIn(0, previewDurationMs.coerceAtLeast(1)) }
            delay(80L)
        }
    }

    fun cancelVoiceRecording() {
        val recorder = audioRecorder
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        audioRecorder = null
        recordingFile?.let { runCatching { it.delete() } }
        recordingFile = null
        recording = false
        recordingLocked = false
        micDragX = 0f
        micDragY = 0f
        onRecordingChanged(false)
        Toast.makeText(context, "Đã hủy ghi âm", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(recording) {
        if (!recording) {
            recordingSeconds = 0
            waveformBars = List(22) { 0.14f }
            return@LaunchedEffect
        }
        var ticks = 0
        while (recording) {
            val amp = runCatching { audioRecorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            val norm = (amp / 18_000f).coerceIn(0.12f, 1f)
            waveformBars = waveformBars.drop(1) + norm
            ticks++
            if (ticks % 16 == 0) recordingSeconds += 1
            delay(60L)
        }
    }

    val zc = com.zager.app.ui.theme.LocalZagerColors.current
    var showChatMoreMenu by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = chatBackground ?: MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = zc.glassSurfaceStrong,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onOpenFriendProfile() }
                    ) {
                        AvatarBadge(
                            name = friend.displayName,
                            color = Color(friend.avatarColor),
                            sizeDp = 38,
                            avatarUrl = friend.avatarFileId?.let(resolveFileUrl)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f, fill = false)) {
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
                                    friendIsTyping && friendTypingMode == "recording" -> "🎙️ Đang ghi âm…"
                                    friendIsTyping -> "Đang nhập…"
                                    friend.isOnline -> "Đang trực tuyến"
                                    else -> formatLastSeenVi(friend.lastSeenAt)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (!connectionActive) zc.danger else if (friendIsTyping) zc.accentText else if (friend.isOnline) zc.online else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { onStartCall(false) }) {
                        Icon(imageVector = Icons.Rounded.Call, contentDescription = "Gọi thoại", tint = zc.accentText)
                    }
                    IconButton(onClick = { onStartCall(true) }) {
                        Icon(imageVector = Icons.Rounded.Videocam, contentDescription = "Gọi video", tint = zc.accentText)
                    }
                    Box {
                        IconButton(onClick = { showChatMoreMenu = true }) {
                            Icon(imageVector = Icons.Rounded.MoreVert, contentDescription = "Thêm tùy chọn")
                        }
                        DropdownMenu(
                            expanded = showChatMoreMenu,
                            onDismissRequest = { showChatMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Nghe chung") },
                                leadingIcon = { Text("🎧", fontSize = 16.sp) },
                                onClick = { showChatMoreMenu = false; showListenPicker = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Trò chơi & Xem chung") },
                                leadingIcon = { Text("🎮", fontSize = 16.sp) },
                                onClick = { showChatMoreMenu = false; showActivityPicker = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Tìm tin nhắn") },
                                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                onClick = { showChatMoreMenu = false; searchQuery = if (searchQuery.isBlank()) " " else "" }
                            )
                            DropdownMenuItem(
                                text = { Text("Kho ảnh & tệp") },
                                leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null) },
                                onClick = { showChatMoreMenu = false; showGallery = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Cài đặt đoạn chat") },
                                leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                                onClick = { showChatMoreMenu = false; editablePreferences = chatPreferences; showChatSettings = true }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = zc.glassSurfaceStrong,
                border = BorderStroke(1.dp, zc.glassBorder),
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

                    if (recording) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(onClick = { cancelVoiceRecording() }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Hủy ghi âm", tint = MaterialTheme.colorScheme.error)
                            }
                            Text(
                                text = "%d:%02d".format(recordingSeconds / 60, recordingSeconds % 60),
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelLarge
                            )
                            Row(
                                modifier = Modifier.weight(1f).height(26.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                waveformBars.forEach { bar ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height((4 + bar * 20f).dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(MaterialTheme.colorScheme.error)
                                    )
                                }
                            }
                            if (recordingLocked) {
                                Text("🔒", fontSize = 14.sp)
                            } else {
                                Text(
                                    if (micDragX < -50f) "← Hủy" else "← Hủy · ↑ Khóa",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable { stopRecordingForPreview() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Dừng & nghe thử",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    } else if (previewVoiceFile != null) {
                        val progress = if (previewDurationMs > 0) (previewPosMs.toFloat() / previewDurationMs.toFloat()).coerceIn(0f, 1f) else 0f
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconButton(onClick = { discardVoicePreview() }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Xóa bản ghi", tint = MaterialTheme.colorScheme.error)
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                                    .clickable { toggleVoicePreviewPlay() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (previewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (previewPlaying) "Tạm dừng" else "Nghe thử",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(28.dp)
                                    .pointerInput(previewDurationMs) {
                                        detectTapGestures { offset ->
                                            val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val seekMs = (frac * previewDurationMs).toInt()
                                            previewPosMs = seekMs
                                            runCatching { previewPlayer?.seekTo(seekMs) }
                                        }
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                val bars = previewWaveform.ifEmpty { List(22) { 0.35f } }
                                bars.forEachIndexed { idx, amp ->
                                    val filled = idx.toFloat() / bars.size.coerceAtLeast(1) <= progress
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height((5 + amp * 19f).dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(
                                                if (filled) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f)
                                            )
                                    )
                                }
                            }
                            Text(
                                text = "%d:%02d".format(
                                    ((if (previewPlaying || previewPosMs > 0) previewPosMs else previewDurationMs) / 1000) / 60,
                                    ((if (previewPlaying || previewPosMs > 0) previewPosMs else previewDurationMs) / 1000) % 60
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .clickable { sendVoicePreview() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = "Gửi ghi âm",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else Row(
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
                        IconButton(onClick = { showActivityPicker = true }, modifier = Modifier.size(36.dp)) {
                            Text("🎮", fontSize = 18.sp)
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it; onDraftChange(it); onTypingChanged(it.isNotBlank()) },
                            placeholder = { Text("Nhắn tin...") },
                            maxLines = 4,
                            shape = RoundedCornerShape(999.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = zc.glassSurfaceAlt,
                                focusedContainerColor = zc.glassSurfaceAlt,
                                unfocusedBorderColor = zc.glassBorder,
                                focusedBorderColor = zc.accentText.copy(alpha = 0.65f)
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        if (inputText.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(zc.accentBrush)
                                    .clickable {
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
                                    tint = zc.onAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .pointerInput(Unit) {
                                        detectDragGestures(
                                            onDragStart = {
                                                micDragX = 0f
                                                micDragY = 0f
                                                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                                    startAudioRecording()
                                                } else {
                                                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                                }
                                            },
                                            onDragEnd = {
                                                if (recording && !recordingLocked) {
                                                    if (micDragX < -110f) cancelVoiceRecording()
                                                    else stopRecordingForPreview()
                                                }
                                                micDragX = 0f
                                                micDragY = 0f
                                            },
                                            onDragCancel = {
                                                if (recording && !recordingLocked) cancelVoiceRecording()
                                                micDragX = 0f
                                                micDragY = 0f
                                            }
                                        ) { change, amt ->
                                            change.consume()
                                            micDragX += amt.x
                                            micDragY += amt.y
                                            if (micDragY < -80f && recording) {
                                                recordingLocked = true
                                            } else if (micDragX < -120f && recording) {
                                                cancelVoiceRecording()
                                            }
                                        }
                                    }
                                    .clickable {
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                            recordingLocked = true
                                            startAudioRecording()
                                        } else {
                                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mic,
                                    contentDescription = "Ghi âm (chạm hoặc giữ kéo trái hủy / kéo lên khóa)",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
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
            // Listen Together 2.0 synced player / late-join banner
            if (listenTogetherState != null && listenTogetherState.groupId == null && listenTogetherState.friendId == friend.id) {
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
            androidx.compose.animation.AnimatedVisibility(visible = !connectionActive) {
                Surface(
                    color = Color(0xFFF59E0B).copy(alpha = 0.22f),
                    contentColor = if (MaterialTheme.colorScheme.surface.red < 0.5f) Color(0xFFFEF3C7) else Color(0xFF92400E),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "⏳ Đang kết nối lại máy chủ…",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
            }
            val messageMap = remember(messages) { messages.associateBy { it.id } }
            val dayLabels = remember(messages) { messages.map { formatDaySeparatorVi(it.timestamp) } }
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (chatPreferences.wallpaper.startsWith("file:")) {
                val wpFileId = chatPreferences.wallpaper.removePrefix("file:").trim()
                if (wpFileId.isNotBlank()) {
                    AsyncImage(
                        model = resolveFileUrl(wpFileId),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)))
                }
            }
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
                                resolveFileUrl = resolveFileUrl,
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
                                onLongPress = { bounds ->
                                    selectedMessageBounds = bounds
                                    selectedMessage = message
                                },
                                onDoubleTap = {
                                    if (!message.isDeleted) {
                                        val already = message.reactions.any { it.userId == currentUserId && it.emoji == "❤️" }
                                        onMessageAction(message, if (already) "unreact" else "react", "❤️")
                                    }
                                }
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
        val copyText = message.content.ifBlank { message.fileName ?: "" }.trim()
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
            onForward = { forwardMessageTarget = message },
            onCopy = if (copyText.isNotBlank()) {
                {
                    clipboardManager.setText(AnnotatedString(copyText))
                    Toast.makeText(context, "Đã sao chép", Toast.LENGTH_SHORT).show()
                }
            } else null,
            anchorBounds = selectedMessageBounds,
            bubbleColor = if (message.fromUserId == currentUserId) {
                chatPreferences.accentColor?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
            } else MaterialTheme.colorScheme.surfaceVariant,
            imagePreviewUrl = if (message.type == MessageType.IMAGE && !message.isDeleted) message.fileId?.let(resolveFileUrl) else null,
            onTogglePin = { onMessageAction(message, if (message.isPinned) "unpin" else "pin", null) },
            onEdit = { editText = message.content; editMessage = message },
            onRecall = { onMessageAction(message, "delete", null) },
            onDismiss = {
                selectedMessage = null
                selectedMessageBounds = null
            }
        )
    }
    editMessage?.let { message ->
        SoftGlassDialog(
            onDismissRequest = { editMessage = null },
            title = { Text("Sửa tin nhắn") },
            text = { OutlinedTextField(shape = SoftGlassFieldShape, value = editText, onValueChange = { editText = it }, label = { Text("Nội dung") }) },
            confirmButton = { TextButton(onClick = { onMessageAction(message, "edit", editText); editMessage = null }) { Text("Lưu") } },
            dismissButton = { TextButton(onClick = { editMessage = null }) { Text("Hủy") } }
        )
    }
    if (showChatSettings) {
        ModalBottomSheet(
            onDismissRequest = { showChatSettings = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "⚙️ Tùy chọn với ${friend.displayName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                OutlinedTextField(
                    shape = SoftGlassFieldShape,
                    value = editablePreferences.nickname,
                    onValueChange = { editablePreferences = editablePreferences.copy(nickname = it) },
                    label = { Text("Biệt danh của ${friend.displayName}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    shape = SoftGlassFieldShape,
                    value = editablePreferences.myNickname,
                    onValueChange = { editablePreferences = editablePreferences.copy(myNickname = it) },
                    label = { Text("Biệt danh của bạn") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    androidx.compose.material3.Button(
                        shape = SoftGlassFieldShape,
                        onClick = {
                            onChatPreferencesChange(editablePreferences)
                            Toast.makeText(context, "Đã cập nhật biệt danh", Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("✓ Xác nhận biệt danh") }
                }

                Text("Hình nền cuộc trò chuyện", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("", "#18222F", "#1B2E26", "#2B1D2E", "#F1F5F9", "#FDF2F8").forEach { hex ->
                        val swatchColor = if (hex.isEmpty()) MaterialTheme.colorScheme.background else runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(MaterialTheme.colorScheme.background)
                        val selected = editablePreferences.wallpaper.equals(hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                                .clickable {
                                    val next = editablePreferences.copy(wallpaper = hex)
                                    editablePreferences = next
                                    onChatPreferencesChange(next)
                                }
                        )
                    }
                }
                androidx.compose.material3.OutlinedButton(
                    onClick = { wallpaperImagePicker.launch(arrayOf("image/*")) },
                    shape = SoftGlassFieldShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("🖼️ Chọn ảnh nền từ máy (cắt & phóng to)")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        shape = SoftGlassFieldShape,
                        value = editablePreferences.wallpaper,
                        onValueChange = { editablePreferences = editablePreferences.copy(wallpaper = it) },
                        label = { Text("Mã màu nền") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        shape = SoftGlassFieldShape,
                        value = accentHex,
                        onValueChange = { raw ->
                            accentHex = raw
                            val parsed = runCatching { android.graphics.Color.parseColor(raw).toLong() }.getOrNull()
                            editablePreferences = editablePreferences.copy(accentColor = parsed)
                        },
                        label = { Text("Màu bong bóng") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    androidx.compose.material3.Button(
                        shape = SoftGlassFieldShape,
                        onClick = {
                            onChatPreferencesChange(editablePreferences)
                            Toast.makeText(context, "Đã áp dụng màu nền & bong bóng", Toast.LENGTH_SHORT).show()
                        }
                    ) { Text("✓ Xác nhận nền & màu") }
                }

                TextButton(onClick = {
                    val intent = android.content.Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Âm báo Zager")
                        putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, editablePreferences.notificationSound.takeIf { it != "default" }?.let(Uri::parse))
                    }
                    ringtonePickerLauncher.launch(intent)
                }) { Text(if (editablePreferences.notificationSound == "default") "🔔 Chọn âm báo" else "🔔 Đã chọn âm báo • Chạm để đổi") }

                SettingSwitchRow("Tắt thông báo", "Im lặng cuộc trò chuyện này", editablePreferences.muted) {
                    val next = editablePreferences.copy(muted = it)
                    editablePreferences = next
                    onChatPreferencesChange(next)
                }
                SettingSwitchRow("Ẩn nội dung khóa màn hình", "Chỉ hiện có tin nhắn mới", editablePreferences.hidePreview) {
                    val next = editablePreferences.copy(hidePreview = it)
                    editablePreferences = next
                    onChatPreferencesChange(next)
                }
                SettingSwitchRow("Ghim cuộc trò chuyện", "Đưa lên đầu danh sách", editablePreferences.pinned) {
                    val next = editablePreferences.copy(pinned = it)
                    editablePreferences = next
                    onChatPreferencesChange(next)
                }
                SettingSwitchRow("Đánh dấu chưa đọc", "Hiện nhắc chưa đọc trong danh sách chat", editablePreferences.unread) {
                    val next = editablePreferences.copy(unread = it)
                    editablePreferences = next
                    onChatPreferencesChange(next)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showChatSettings = false; onOpenFriendProfile() }) { Text("🏠 Trang cá nhân") }
                    TextButton(onClick = { showChatSettings = false; searchQuery = " " }) { Text("🔍 Tìm tin nhắn") }
                    TextButton(onClick = { showChatSettings = false; showGallery = true }) { Text("🖼️ Ảnh & Tệp") }
                }
                var showConfirmUnfriend by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { showChatSettings = false; confirmClear = true }) {
                        Text("Xóa tin nhắn", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    TextButton(onClick = { showConfirmUnfriend = true }) {
                        Text("Hủy kết bạn", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    TextButton(onClick = onBlockUser) {
                        Text("Chặn", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
                if (showConfirmUnfriend) {
                    SoftGlassConfirmDialog(
                        title = "Hủy kết bạn với ${friend.displayName}?",
                        message = "Hai bạn sẽ không còn trong danh sách bạn bè. Lịch sử tin nhắn vẫn được giữ nguyên.",
                        confirmText = "Hủy kết bạn",
                        destructive = true,
                        onDismiss = { showConfirmUnfriend = false },
                        onConfirm = {
                            showConfirmUnfriend = false
                            showChatSettings = false
                            onUnfriend()
                        }
                    )
                }
            }
        }
    }
    if (confirmClear) {
        SoftGlassDialog(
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
                        label = "Ảnh & Video",
                        onClick = { showAttachSheet = false; pickMediaLauncher.launch(arrayOf("image/*", "video/*")) }
                    )
                    AttachOption(
                        icon = Icons.Rounded.FolderOpen,
                        label = "Tệp Server",
                        onClick = { showAttachSheet = false; pickServerFileLauncher.launch(arrayOf("*/*")) }
                    )
                    AttachOption(
                        icon = Icons.Rounded.EmojiEmotions,
                        label = "Sticker",
                        onClick = { showAttachSheet = false; showStickerDialog = true }
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    AttachOption(
                        icon = Icons.Rounded.Mic,
                        label = if (recording) "Dừng & nghe thử" else "Tin thoại",
                        onClick = {
                            if (recording) {
                                stopRecordingForPreview()
                                showAttachSheet = false
                            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                startAudioRecording()
                            } else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    )
                    AttachOption(
                        icon = Icons.Rounded.Settings,
                        label = "Hẹn giờ",
                        onClick = { showAttachSheet = false; showScheduleDialog = true }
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
        SoftGlassDialog(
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
    forwardMessageTarget?.let { target ->
        ForwardMessageDialog(
            friends = allFriends,
            groups = allGroups,
            onConfirm = { targets -> onForwardMessage(target, targets) },
            onDismiss = { forwardMessageTarget = null }
        )
    }
    if (showStickerDialog) {
        StickerPickerDialog(
            stickers = stickers,
            resolveFileUrl = resolveFileUrl,
            onPickBuiltin = { txt -> onSendText(txt, replyMessage?.id); replyMessage = null },
            onPickCustom = { stk -> onSendSticker(stk) },
            onAddSticker = onAddSticker,
            onDeleteSticker = onDeleteSticker,
            onDismiss = { showStickerDialog = false }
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
                        com.zager.app.util.ActivitySessionStore.ensureLocalWatchSlot(actRoomKey, null)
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
        val roomMatches = listenTogetherState != null && listenTogetherState.groupId == null && listenTogetherState.friendId == friend.id
        MultiSourceMusicPickerDialog(
            title = "🎧 Nghe nhạc chung (Full bài)",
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
    if (showListenQueue && listenTogetherState != null && listenTogetherState.groupId == null && listenTogetherState.friendId == friend.id) {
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
    if (showLyrics && listenTogetherState != null && listenTogetherState.groupId == null && listenTogetherState.friendId == friend.id) {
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

    if (showScheduleDialog) {
        ScheduleMessageDialog(
            pending = scheduledMessages.filter { it.targetKind == "dm" && it.targetId == friend.id },
            onCreate = { content, mins -> onScheduleMessage(content, mins) },
            onCancelItem = onCancelScheduled,
            onDismiss = { showScheduleDialog = false }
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
    resolveFileUrl: (String) -> String = { "" },
    onOpenImage: (String) -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onJumpToReply: () -> Unit,
    onLongPress: (Rect?) -> Unit,
    onDoubleTap: () -> Unit = {}
) {
    val zc = com.zager.app.ui.theme.LocalZagerColors.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val bubbleColor = if (isMe) myBubbleColor else zc.bubbleOther
    val isLightBubble = if (isMe) {
        (0.299f * myBubbleColor.red + 0.587f * myBubbleColor.green + 0.114f * myBubbleColor.blue) > 0.55f
    } else false
    val textColor = if (isMe) (if (isLightBubble) Color(0xFF061318) else Color.White) else MaterialTheme.colorScheme.onSurface
    var bubbleBounds by remember { mutableStateOf<Rect?>(null) }
    var showHeartBurst by remember { mutableStateOf(false) }
    val heartScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (showHeartBurst) 1.35f else 0f,
        animationSpec = androidx.compose.animation.core.spring(
            dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            stiffness = androidx.compose.animation.core.Spring.StiffnessLow
        ),
        label = "heart_burst"
    )
    LaunchedEffect(showHeartBurst) {
        if (showHeartBurst) {
            kotlinx.coroutines.delay(520)
            showHeartBurst = false
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isMe) Arrangement.End else Arrangement.Start
    ) {
        Box(contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .widthIn(max = 285.dp)
                .onGloballyPositioned { bubbleBounds = it.boundsInWindow() }
                .clip(
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isMe) 18.dp else 4.dp,
                        bottomEnd = if (isMe) 4.dp else 18.dp
                    )
                )
                .background(bubbleColor)
                .combinedClickable(
                    onClick = {},
                    onDoubleClick = {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        showHeartBurst = true
                        onDoubleTap()
                    },
                    onLongClick = {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        onLongPress(bubbleBounds)
                    }
                )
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
                MessageType.TEXT, MessageType.SYSTEM, MessageType.GAME_RESULT -> {
                    if (message.isDeleted) {
                        Text(
                            text = "Tin nhắn đã thu hồi",
                            color = textColor.copy(alpha = 0.72f),
                            fontSize = fontSize,
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                        )
                    } else {
                        val isNoteReply = message.type == MessageType.TEXT && message.content.startsWith("💭 Trả lời ghi chú:")
                        if (isNoteReply && message.content.contains("\n")) {
                            val parts = message.content.split("\n", limit = 2)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = textColor.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                            ) {
                                Text(
                                    text = parts[0],
                                    color = textColor.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                            RichChatText(
                                text = parts[1],
                                textColor = textColor,
                                fontSize = fontSize,
                                onOpenUrl = onOpenUrl
                            )
                        } else {
                            RichChatText(
                                text = message.content,
                                textColor = textColor,
                                fontSize = fontSize,
                                onOpenUrl = onOpenUrl
                            )
                        }
                        if (message.type == MessageType.TEXT) {
                            val firstUrl = remember(message.content) {
                                Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE).find(message.content)?.value
                            }
                            if (firstUrl != null) {
                                LinkPreviewCard(
                                    targetUrl = firstUrl,
                                    resolveFileUrl = resolveFileUrl,
                                    textColor = textColor,
                                    onOpenUrl = onOpenUrl
                                )
                            }
                        }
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
                                .combinedClickable(onClick = { onOpenImage(fileUrl) }, onLongClick = { onLongPress(bubbleBounds) })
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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.28f))
                                .combinedClickable(
                                    enabled = fileUrl != null,
                                    onClick = { fileUrl?.let(onOpenVideo) },
                                    onLongClick = { onLongPress(bubbleBounds) }
                                )
                        ) {
                            if (fileUrl != null) {
                                val thumbUrl = message.thumbFileId?.let(resolveFileUrl)
                                if (!thumbUrl.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().height(148.dp).background(Color.Black),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = thumbUrl,
                                            contentDescription = message.fileName ?: "Video",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                                        }
                                    }
                                } else {
                                    VideoThumbnailPreview(
                                        videoUrl = fileUrl,
                                        showCenterPlay = true,
                                        showDurationBadge = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(148.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Phát",
                                    tint = textColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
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
                                onLongClick = { onLongPress(bubbleBounds) }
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
                    if (message.isDeleted || fileUrl == null) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.16f)).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Tin thoại", tint = textColor)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (message.isDeleted) "Tin nhắn đã thu hồi" else "Tin thoại không khả dụng",
                                color = textColor,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        InlineVoicePlayer(
                            audioUrl = fileUrl,
                            sizeBytes = message.fileSizeBytes,
                            tint = textColor,
                            onLongPress = { onLongPress(bubbleBounds) }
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
        if (heartScale > 0.05f) {
            Text(
                text = "❤️",
                fontSize = 36.sp,
                modifier = Modifier.graphicsLayer {
                    scaleX = heartScale
                    scaleY = heartScale
                    alpha = (heartScale / 1.35f).coerceIn(0f, 1f)
                }
            )
        }
        }
    }
}

private data class ChatLinkPreview(
    val url: String,
    val domain: String,
    val title: String,
    val description: String,
    val imageUrl: String
)

private val chatLinkPreviewCache = java.util.concurrent.ConcurrentHashMap<String, ChatLinkPreview>()
private val chatLinkPreviewMisses = java.util.Collections.synchronizedSet(mutableSetOf<String>())

@Composable
private fun LinkPreviewCard(
    targetUrl: String,
    resolveFileUrl: (String) -> String,
    textColor: Color,
    onOpenUrl: (String) -> Unit
) {
    var preview by remember(targetUrl) { mutableStateOf(chatLinkPreviewCache[targetUrl]) }

    LaunchedEffect(targetUrl) {
        if (preview != null || chatLinkPreviewMisses.contains(targetUrl)) return@LaunchedEffect
        val probe = resolveFileUrl("probe")
        if (!probe.contains("/api/files/")) return@LaunchedEffect
        val baseUrl = probe.substringBefore("/api/files/")
        val token = probe.substringAfter("token=", "").substringBefore("&")
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val enc = java.net.URLEncoder.encode(targetUrl, "UTF-8")
                val conn = (java.net.URL("$baseUrl/api/link-preview?url=$enc").openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 4_000
                    readTimeout = 4_000
                    if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val obj = org.json.JSONObject(body).optJSONObject("preview") ?: return@runCatching null
                    ChatLinkPreview(
                        url = obj.optString("url", targetUrl),
                        domain = obj.optString("domain", ""),
                        title = obj.optString("title", ""),
                        description = obj.optString("description", ""),
                        imageUrl = obj.optString("image", "")
                    )
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
        if (loaded != null) {
            chatLinkPreviewCache[targetUrl] = loaded
            preview = loaded
        } else {
            chatLinkPreviewMisses.add(targetUrl)
        }
    }

    val p = preview ?: return
    Spacer(modifier = Modifier.height(6.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.22f))
            .clickable { onOpenUrl(p.url) }
    ) {
        if (p.imageUrl.isNotBlank()) {
            AsyncImage(
                model = p.imageUrl,
                contentDescription = p.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
            )
        }
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            if (p.domain.isNotBlank()) {
                Text(
                    text = "🔗 ${p.domain}",
                    color = textColor.copy(alpha = 0.75f),
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (p.title.isNotBlank()) {
                Text(
                    text = p.title,
                    color = textColor,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (p.description.isNotBlank()) {
                Text(
                    text = p.description,
                    color = textColor.copy(alpha = 0.8f),
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InlineVoicePlayer(
    audioUrl: String,
    sizeBytes: Long,
    tint: Color,
    onLongPress: () -> Unit
) {
    var player by remember(audioUrl) { mutableStateOf<android.media.MediaPlayer?>(null) }
    var isPlaying by remember(audioUrl) { mutableStateOf(false) }
    var isPreparing by remember(audioUrl) { mutableStateOf(false) }
    var durationMs by remember(audioUrl) { mutableIntStateOf(0) }
    var positionMs by remember(audioUrl) { mutableIntStateOf(0) }
    var speed by remember(audioUrl) { mutableStateOf(1f) }
    var dragging by remember(audioUrl) { mutableStateOf(false) }

    LaunchedEffect(player, isPlaying, dragging) {
        while (isPlaying && player != null && !dragging) {
            runCatching {
                positionMs = player?.currentPosition ?: 0
                if ((player?.duration ?: 0) > 0) durationMs = player?.duration ?: durationMs
            }
            kotlinx.coroutines.delay(180)
        }
    }

    DisposableEffect(audioUrl) {
        onDispose {
            runCatching { player?.release() }
            player = null
        }
    }

    val togglePlay: () -> Unit = {
        val cur = player
        if (cur != null) {
            runCatching {
                if (cur.isPlaying) {
                    cur.pause()
                    isPlaying = false
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        cur.playbackParams = cur.playbackParams.setSpeed(speed)
                    }
                    cur.start()
                    isPlaying = true
                }
            }
        } else if (!isPreparing) {
            isPreparing = true
            runCatching {
                val mp = android.media.MediaPlayer().apply {
                    setDataSource(audioUrl)
                    setOnPreparedListener { ready ->
                        isPreparing = false
                        durationMs = ready.duration.coerceAtLeast(0)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && speed != 1f) {
                            runCatching { ready.playbackParams = ready.playbackParams.setSpeed(speed) }
                        }
                        ready.start()
                        isPlaying = true
                    }
                    setOnCompletionListener {
                        isPlaying = false
                        positionMs = 0
                    }
                    setOnErrorListener { _, _, _ ->
                        isPreparing = false
                        isPlaying = false
                        true
                    }
                    prepareAsync()
                }
                player = mp
            }.onFailure { isPreparing = false }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.18f))
            .combinedClickable(onClick = togglePlay, onLongClick = onLongPress)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = togglePlay, modifier = Modifier.size(34.dp)) {
            if (isPreparing) {
                androidx.compose.material3.CircularProgressIndicator(strokeWidth = 2.dp, color = tint, modifier = Modifier.size(18.dp))
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                    tint = tint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val progressFrac = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            val bars = remember(audioUrl) {
                val seed = audioUrl.hashCode()
                List(22) { i ->
                    val h = kotlin.math.abs(((seed * 31 + i * 17) xor (i * 13)) % 100)
                    (0.22f + (h / 100f) * 0.78f)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .pointerInput(durationMs) {
                        detectTapGestures { offset ->
                            if (durationMs > 0 && size.width > 0) {
                                val target = ((offset.x / size.width.toFloat()).coerceIn(0f, 1f) * durationMs).toInt()
                                positionMs = target
                                runCatching { player?.seekTo(target) }
                            } else {
                                togglePlay()
                            }
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                bars.forEachIndexed { idx, amp ->
                    val filled = (idx.toFloat() / bars.size.toFloat()) <= progressFrac
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((5 + amp * 19f).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (filled) tint else tint.copy(alpha = 0.30f))
                    )
                }
            }
            val fmtMs: (Int) -> String = { ms ->
                val sec = (ms / 1000).coerceAtLeast(0)
                "%d:%02d".format(sec / 60, sec % 60)
            }
            Text(
                text = if (durationMs > 0) "${fmtMs(positionMs)} / ${fmtMs(durationMs)}" else "Tin thoại • ${FileUtils.formatFileSize(sizeBytes)}",
                color = tint.copy(alpha = 0.8f),
                fontSize = 10.sp
            )
        }
        TextButton(
            onClick = {
                val next = when (speed) {
                    1f -> 1.5f
                    1.5f -> 2f
                    else -> 1f
                }
                speed = next
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    runCatching { player?.let { mp -> mp.playbackParams = mp.playbackParams.setSpeed(next) } }
                }
            },
            modifier = Modifier.padding(start = 2.dp)
        ) {
            Text(if (speed == 1.5f) "1.5x" else "${speed.toInt()}x", color = tint, fontSize = 11.sp)
        }
    }
}

