package com.zager.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zager.app.data.ChatMessage
import com.zager.app.data.CallHistoryItem
import com.zager.app.data.Friend
import com.zager.app.data.GroupInfo
import com.zager.app.data.GroupChatMessage
import com.zager.app.data.IncomingCallOffer
import com.zager.app.data.IncomingP2PFileOffer
import com.zager.app.data.MessageReaction
import com.zager.app.data.MessageType
import com.zager.app.data.OutboxItem
import com.zager.app.data.RealtimeEvent
import com.zager.app.data.ServerAppConfig
import com.zager.app.data.SystemBroadcast
import com.zager.app.data.UserAccount
import com.zager.app.data.ZagerApiClient
import com.zager.app.data.ZagerPreferences
import com.zager.app.ui.screens.AuthScreen
import com.zager.app.ui.screens.AppLockScreen
import com.zager.app.ui.screens.CallScreen
import com.zager.app.ui.screens.CallHistoryScreen
import com.zager.app.ui.screens.ChatScreen
import com.zager.app.ui.screens.FriendsScreen
import com.zager.app.ui.screens.GroupsScreen
import com.zager.app.ui.screens.GroupChatScreen
import com.zager.app.ui.screens.RemindersScreen
import com.zager.app.ui.screens.ProfileWallScreen
import com.zager.app.ui.screens.ChatLockPinDialog
import com.zager.app.ui.screens.SettingsScreen
import com.zager.app.ui.theme.ZagerTheme
import com.zager.app.util.CallActionReceiver
import com.zager.app.util.CallAudioHelper
import com.zager.app.util.FileUtils
import com.zager.app.util.NotificationHelper
import com.zager.app.util.P2PFileTransferHost
import com.zager.app.util.P2PTransferSession
import com.zager.app.util.ZagerBackgroundService
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

private sealed interface ZagerRoute {
    data object Friends : ZagerRoute
    data class Chat(val friendId: String) : ZagerRoute
    data class Call(
        val peerId: String,
        val peerName: String,
        val callId: String,
        val isVideo: Boolean,
        val isCaller: Boolean,
        val startedAt: Long
    ) : ZagerRoute
    data object Reminders : ZagerRoute
    data object Settings : ZagerRoute
    data object Groups : ZagerRoute
    data class GroupChat(val groupId: String) : ZagerRoute
    data object CallHistory : ZagerRoute
    data class Profile(val userId: String) : ZagerRoute
    data object Feed : ZagerRoute
}

class MainActivity : androidx.fragment.app.FragmentActivity() {
    companion object {
        @Volatile var isInCallRoute: Boolean = false
        val isInPipModeFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInCallRoute) {
            runCatching {
                val params = android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(android.util.Rational(9, 16))
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeFlow.value = isInPictureInPictureMode
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        handleIncomingIntent(intent)

        setContent {
            val isInPip by isInPipModeFlow.collectAsState()
            val inBubble = remember {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isLaunchedFromBubble
            }
            if (inBubble) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ZagerOnlineApp(prefs = ZagerApp.prefs, api = ZagerApp.api, isInPip = isInPip, isInBubble = true)
                    androidx.compose.material3.Surface(
                        onClick = {
                            val fid = ZagerApp.activeChatFriendId
                                ?: intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_FRIEND_ID)
                            NotificationHelper.clearMessageNotifications(this@MainActivity)
                            val openFullIntent = Intent(this@MainActivity, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                if (!fid.isNullOrBlank()) {
                                    putExtra(NotificationHelper.EXTRA_OPEN_FRIEND_ID, fid)
                                }
                            }
                            startActivity(openFullIntent)
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                        color = androidx.compose.ui.graphics.Color(0xE60F172A),
                        contentColor = androidx.compose.ui.graphics.Color(0xFF22D3EE),
                        shadowElevation = androidx.compose.ui.unit.Dp(6f),
                        border = androidx.compose.foundation.BorderStroke(
                            androidx.compose.ui.unit.Dp(1f),
                            androidx.compose.ui.graphics.Color(0x4422D3EE)
                        ),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(
                                top = androidx.compose.ui.unit.Dp(10f),
                                end = androidx.compose.ui.unit.Dp(10f)
                            )
                    ) {
                        Text(
                            text = "↗ Mở app",
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(
                                horizontal = androidx.compose.ui.unit.Dp(10f),
                                vertical = androidx.compose.ui.unit.Dp(5f)
                            )
                        )
                    }
                }
            } else {
                ZagerOnlineApp(prefs = ZagerApp.prefs, api = ZagerApp.api, isInPip = isInPip)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val inBubble = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isLaunchedFromBubble
        if (!inBubble) {
            NotificationHelper.clearMessageNotifications(this)
        }
        com.zager.app.util.ListenTogetherService.onActivityResumed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val callId = intent?.getStringExtra(CallActionReceiver.EXTRA_CALL_ID)
        if (!callId.isNullOrBlank()) {
            val callerId = intent.getStringExtra(CallActionReceiver.EXTRA_CALLER_ID).orEmpty()
            val callerName = intent.getStringExtra(CallActionReceiver.EXTRA_CALLER_NAME) ?: "Bạn bè"
            val isVideo = intent.getBooleanExtra(CallActionReceiver.EXTRA_CALL_IS_VIDEO, false)
            val autoAnswer = intent.getBooleanExtra(CallActionReceiver.EXTRA_CALL_AUTO_ANSWER, false)
            intent.removeExtra(CallActionReceiver.EXTRA_CALL_ID)
            if (callerId.isNotBlank()) {
                ZagerApp.pendingIncomingCall.value = IncomingCallOffer(
                    callId = callId,
                    fromUserId = callerId,
                    fromDisplayName = callerName,
                    isVideo = isVideo
                )
                if (autoAnswer) {
                    ZagerApp.pendingAutoAnswerCallId.value = callId
                }
            }
            return
        }
        val gid = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_GROUP_ID)
            ?: intent?.getStringExtra("groupId")?.takeIf { it.isNotBlank() && it != "null" }
        if (!gid.isNullOrBlank()) {
            intent?.removeExtra(NotificationHelper.EXTRA_OPEN_GROUP_ID)
            intent?.removeExtra("groupId")
            ZagerApp.pendingOpenGroupId.value = gid
            return
        }
        val kindExtra = intent?.getStringExtra("kind")
        val fid = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_FRIEND_ID)
            ?: if (kindExtra != "test" && kindExtra != "activity") {
                intent?.getStringExtra("friendId")?.takeIf { it.isNotBlank() && it != "null" }
            } else null
        if (!fid.isNullOrBlank()) {
            intent?.removeExtra(NotificationHelper.EXTRA_OPEN_FRIEND_ID)
            intent?.removeExtra("friendId")
            ZagerApp.pendingOpenFriendId.value = fid
        } else if (intent?.data?.scheme == "zager" && intent.data?.host == "user") {
            intent.data?.lastPathSegment?.removePrefix("@")?.takeIf { it.isNotBlank() }?.let { ZagerApp.pendingAddUsername.value = it }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
private fun ZagerOnlineApp(
    prefs: ZagerPreferences,
    api: ZagerApiClient,
    isInPip: Boolean = false,
    isInBubble: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by prefs.settings.collectAsState()
    val wsConnected by api.wsConnected.collectAsState()
    val pendingOpenFriend by ZagerApp.pendingOpenFriendId.collectAsState()
    val listenTogetherState by com.zager.app.util.ListenTogetherService.roomState.collectAsState()
    val listenPosMs by com.zager.app.util.ListenTogetherService.positionMs.collectAsState()
    val listenDurMs by com.zager.app.util.ListenTogetherService.durationMs.collectAsState()
    val listenVolume by com.zager.app.util.ListenTogetherService.volume.collectAsState()
    val listenReactions by com.zager.app.util.ListenTogetherService.reactions.collectAsState()
    val listenWebView by com.zager.app.util.ListenTogetherService.liveWebView.collectAsState()
    val listenSleepLabel by com.zager.app.util.ListenTogetherService.sleepTimerLabel.collectAsState()

    fun sendListenAction(
        friendId: String?,
        groupId: String?,
        action: String,
        track: com.zager.app.data.MusicTrack?,
        posMs: Long,
        extra: String?
    ) {
        com.zager.app.util.ListenTogetherService.sendAction(context, friendId, groupId, action, track, posMs, extra)
    }

    fun updateListenVolume(v: Float) {
        com.zager.app.util.ListenTogetherService.setVolume(context, v)
    }
    val pendingAddUsername by ZagerApp.pendingAddUsername.collectAsState()

    var restoringSession by remember { mutableStateOf(true) }
    var pinLocked by remember { mutableStateOf(prefs.isAppLockEnabled()) }
    var authToken by remember { mutableStateOf<String?>(null) }
    var currentUser by remember { mutableStateOf<UserAccount?>(null) }
    var friends by remember { mutableStateOf<List<Friend>>(emptyList()) }
    var groups by remember { mutableStateOf<List<GroupInfo>>(emptyList()) }
    var groupMessages by remember { mutableStateOf<List<GroupChatMessage>>(emptyList()) }
    var chatPreferencesByFriend by remember { mutableStateOf<Map<String, com.zager.app.data.ChatPreferences>>(emptyMap()) }
    var notes by remember { mutableStateOf<List<com.zager.app.data.UserNote>>(emptyList()) }
    var feedPosts by remember { mutableStateOf<List<com.zager.app.data.FeedPost>>(emptyList()) }
    var feedLoading by remember { mutableStateOf(false) }
    var pendingCropEdit by remember { mutableStateOf<Triple<Uri, com.zager.app.ui.screens.CropMode, (Uri) -> Unit>?>(null) }
    var pendingImageEdit by remember { mutableStateOf<Pair<Uri, (Uri) -> Unit>?>(null) }
    var pendingVideoEdit by remember { mutableStateOf<Pair<Uri, (Uri, java.io.File?, String) -> Unit>?>(null) }
    var stickers by remember { mutableStateOf<List<com.zager.app.data.PersonalSticker>>(emptyList()) }
    var folders by remember { mutableStateOf<List<com.zager.app.data.ChatFolder>>(emptyList()) }
    var scheduledMessages by remember { mutableStateOf<List<com.zager.app.data.ScheduledMessageItem>>(emptyList()) }
    var activeProfileWall by remember { mutableStateOf<com.zager.app.data.UserProfileWall?>(null) }
    var profileLoading by remember { mutableStateOf(false) }
    var profileParentRoute by remember { mutableStateOf<ZagerRoute>(ZagerRoute.Friends) }
    var groupPolls by remember { mutableStateOf<List<com.zager.app.data.GroupPoll>>(emptyList()) }
    var groupReadReceipts by remember { mutableStateOf<List<com.zager.app.data.GroupReadReceipt>>(emptyList()) }
    var lockedChatKeys by remember { mutableStateOf(prefs.getLockedChatKeys()) }
    val outboxWakeFlow = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    var pendingUnlockTarget by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var settingNewChatPinFor by remember { mutableStateOf<String?>(null) }
    var privacySettings by remember { mutableStateOf(com.zager.app.data.PrivacySettings()) }
    var chatMessages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var typingUsers by remember { mutableStateOf<Set<String>>(emptySet()) }
    var typingModes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var notifications by remember { mutableStateOf<List<com.zager.app.data.NotificationItem>>(emptyList()) }
    var unreadNotifCount by remember { mutableIntStateOf(0) }
    var incomingFriendRequests by remember { mutableStateOf<List<com.zager.app.data.FriendRequestItem>>(emptyList()) }
    var outgoingFriendRequests by remember { mutableStateOf<List<com.zager.app.data.FriendRequestItem>>(emptyList()) }
    var callHistory by remember { mutableStateOf<List<CallHistoryItem>>(emptyList()) }
    var storedFiles by remember { mutableStateOf<List<com.zager.app.data.StoredFileItem>>(emptyList()) }
    var deviceSessions by remember { mutableStateOf<List<com.zager.app.data.DeviceSession>>(emptyList()) }
    var blockedUsers by remember { mutableStateOf<List<com.zager.app.data.BlockedUser>>(emptyList()) }
    var uploadProgress by remember { mutableStateOf<Float?>(null) }
    var transferStatusText by remember { mutableStateOf<String?>(null) }
    var serverConfig by remember { mutableStateOf<ServerAppConfig?>(null) }
    var activeBroadcast by remember { mutableStateOf<SystemBroadcast?>(null) }
    var dismissedUpdateVersion by remember { mutableIntStateOf(prefs.getDismissedUpdateVersion()) }
    var forceShowUpdateDialog by remember { mutableStateOf(false) }
    var lastConfigCheckAt by remember { mutableLongStateOf(0L) }
    var dismissedMaintenance by remember { mutableStateOf(false) }
    val currentPackageInfo = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    val currentVersionCode = remember(currentPackageInfo) {
        currentPackageInfo?.let { info ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt()
            else @Suppress("DEPRECATION") info.versionCode
        } ?: 8
    }
    val currentVersionName = remember(currentPackageInfo) {
        currentPackageInfo?.versionName.orEmpty()
    }

    suspend fun refreshServerConfig(manual: Boolean) {
        val now = System.currentTimeMillis()
        if (!manual && now - lastConfigCheckAt < 5 * 60_000L) return
        lastConfigCheckAt = now
        api.getAppConfig(ZagerPreferences.DEFAULT_SERVER_URL)
            .onSuccess { (cfg, latestBc) ->
                serverConfig = cfg
                val targetVer = maxOf(cfg.minVersionCode, cfg.latestVersionCode)
                if (currentVersionCode >= targetVer) {
                    FileUtils.clearCachedUpdateApk(context)
                }
                val sp = context.getSharedPreferences("zager_server_cfg", android.content.Context.MODE_PRIVATE)
                val seenBcId = sp.getString("last_bc_id", null)
                if (latestBc != null && latestBc.id.isNotBlank() && latestBc.id != seenBcId) {
                    activeBroadcast = latestBc
                    sp.edit().putString("last_bc_id", latestBc.id).apply()
                }
                if (manual) {
                    if (targetVer > currentVersionCode) {
                        forceShowUpdateDialog = true
                    } else {
                        val verText = if (currentVersionName.isNotBlank()) "v$currentVersionName" else "build $currentVersionCode"
                        Toast.makeText(context, "Bạn đang dùng phiên bản mới nhất ($verText)", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .onFailure { err ->
                if (manual) {
                    Toast.makeText(context, "Không thể kiểm tra cập nhật: ${err.message ?: "lỗi kết nối"}", Toast.LENGTH_SHORT).show()
                }
            }
    }

    var route by remember { mutableStateOf<ZagerRoute>(ZagerRoute.Friends) }

    suspend fun uploadListenAudioFile(uri: Uri, customTitle: String): Result<com.zager.app.data.MusicTrack> {
        val tk = authToken ?: return Result.failure(Exception("Chưa đăng nhập"))
        val me = currentUser ?: return Result.failure(Exception("Chưa đăng nhập"))
        return api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, tk, uri) { }
            .map { res ->
                val cleanTitle = customTitle.ifBlank { res.fileName.substringBeforeLast('.') }.ifBlank { "File nhạc" }
                com.zager.app.data.MusicTrack(
                    id = "file_${res.fileId}",
                    title = cleanTitle.take(90),
                    artist = me.displayName,
                    sourceType = "file",
                    fileId = res.fileId
                )
            }
    }

    // Discover active rooms on app open so late joiners see the Join banner immediately
    LaunchedEffect(authToken, currentUser?.id) {
        val tk = authToken ?: return@LaunchedEffect
        val me = currentUser ?: return@LaunchedEffect
        if (listenTogetherState != null) return@LaunchedEffect
        api.getActiveListenRooms(ZagerPreferences.DEFAULT_SERVER_URL, tk, me.id)
            .onSuccess { rooms ->
                val activeChatFriend = (route as? ZagerRoute.Chat)?.friendId
                val activeChatGroup = (route as? ZagerRoute.GroupChat)?.groupId
                val preferred = rooms.firstOrNull {
                    (activeChatGroup != null && it.groupId == activeChatGroup) ||
                        (activeChatFriend != null && it.friendId == activeChatFriend)
                } ?: rooms.firstOrNull()
                if (preferred != null) com.zager.app.util.ListenTogetherService.onDiscoveredRoom(preferred)
            }
    }

    LaunchedEffect(route, authToken, currentUser?.id) {
        val tk = authToken ?: return@LaunchedEffect
        val me = currentUser ?: return@LaunchedEffect
        val chatFriendId = (route as? ZagerRoute.Chat)?.friendId
        val chatGroupId = (route as? ZagerRoute.GroupChat)?.groupId
        if (chatFriendId == null && chatGroupId == null) return@LaunchedEffect
        val expectedKey = if (chatGroupId != null) "g:$chatGroupId" else "dm:${listOf(me.id, chatFriendId!!).sorted().joinToString(":")}"
        if (listenTogetherState?.roomKey == expectedKey) return@LaunchedEffect
        api.getActiveListenRoom(ZagerPreferences.DEFAULT_SERVER_URL, tk, chatFriendId, chatGroupId)
            .onSuccess { room ->
                if (room != null) com.zager.app.util.ListenTogetherService.onDiscoveredRoom(room)
            }
    }
    var incomingCall by remember { mutableStateOf<IncomingCallOffer?>(null) }
    var callConnected by remember { mutableStateOf(false) }
    val remoteSignals = remember { MutableSharedFlow<Pair<String, String>>(replay = 64, extraBufferCapacity = 64) }

    // P2P Unlimited File Transfer State
    var incomingP2POffer by remember { mutableStateOf<IncomingP2PFileOffer?>(null) }
    var activeP2PSession by remember { mutableStateOf<P2PTransferSession?>(null) }
    var p2pAccepted by remember { mutableStateOf(false) }
    val p2pSignals = remember { MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 64) }
    var lastFcmSyncAt by remember { mutableStateOf(0L) }
    var lastFcmSyncFailed by remember { mutableStateOf(false) }

    fun syncFcmToken(tok: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && !lastFcmSyncFailed && now - lastFcmSyncAt < 300_000L) return
        val deviceId = prefs.getOrCreateDevicePushId()
        if (!prefs.settings.value.notificationsEnabled) {
            val savedPush = prefs.getPushToken().orEmpty()
            scope.launch { api.unregisterPushToken(ZagerPreferences.DEFAULT_SERVER_URL, tok, savedPush, deviceId) }
            return
        }
        lastFcmSyncAt = now
        lastFcmSyncFailed = false
        prefs.getPushToken()?.let { savedPush ->
            scope.launch {
                api.registerPushToken(ZagerPreferences.DEFAULT_SERVER_URL, tok, savedPush, deviceId)
                    .onFailure { lastFcmSyncFailed = true }
            }
        }
        runCatching {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { freshToken ->
                    prefs.savePushToken(freshToken)
                    scope.launch {
                        api.registerPushToken(ZagerPreferences.DEFAULT_SERVER_URL, tok, freshToken, deviceId)
                            .onFailure { lastFcmSyncFailed = true }
                    }
                }
                .addOnFailureListener {
                    lastFcmSyncFailed = true
                }
        }.onFailure { lastFcmSyncFailed = true }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            NotificationHelper.ensureChannels(context)
            authToken?.let { syncFcmToken(it, force = true) }
        }
    }

    val latestAuthToken by rememberUpdatedState(authToken)
    val latestKeepBg by rememberUpdatedState(settings.keepBackgroundService)
    val latestRoute by rememberUpdatedState(route)
    val latestRestoring by rememberUpdatedState(restoringSession)
    val latestCurrentUserId by rememberUpdatedState(currentUser?.id)
    var wasStopped by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    ZagerApp.isAppInForeground = true
                    if (wasStopped) {
                        wasStopped = false
                        val tok = latestAuthToken
                        if (tok != null) {
                            api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, tok)
                            if (!latestRestoring) {
                                scope.launch { refreshServerConfig(manual = false) }
                                scope.launch {
                                    api.getFriends(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { loaded ->
                                        loaded.forEach { prefs.saveFriendAvatarFileId(it.id, it.avatarFileId) }
                                        val openPeer = (latestRoute as? ZagerRoute.Chat)?.friendId
                                        friends = if (openPeer != null) loaded.map { if (it.id == openPeer) it.copy(unreadCount = 0) else it } else loaded
                                    }
                                    api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { loaded ->
                                        groups = loaded
                                        latestCurrentUserId?.let { uid ->
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                ZagerApp.localDb.saveGroups(uid, loaded)
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (!latestRestoring) {
                            scope.launch { refreshServerConfig(manual = false) }
                        }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> ZagerApp.isAppInForeground = false
                Lifecycle.Event.ON_STOP -> {
                    wasStopped = true
                    if (prefs.isAppLockEnabled() && latestAuthToken != null) pinLocked = true
                    if (!latestKeepBg &&
                        latestRoute !is ZagerRoute.Call &&
                        !com.zager.app.util.ListenTogetherService.isRunning
                    ) {
                        api.disconnectWebSocket()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            ZagerApp.isAppInForeground = false
        }
    }

    LaunchedEffect(route) {
        ZagerApp.activeChatFriendId = (route as? ZagerRoute.Chat)?.friendId
        ZagerApp.activeGroupId = (route as? ZagerRoute.GroupChat)?.groupId
    }

    val pendingIncomingCall by ZagerApp.pendingIncomingCall.collectAsState()
    val pendingAutoAnswerCallId by ZagerApp.pendingAutoAnswerCallId.collectAsState()
    val pendingIncomingCallDismiss by ZagerApp.pendingIncomingCallDismiss.collectAsState()

    LaunchedEffect(pendingIncomingCall, pendingAutoAnswerCallId, authToken) {
        val offer = pendingIncomingCall ?: return@LaunchedEffect
        val tok = authToken ?: return@LaunchedEffect
        ZagerApp.pendingIncomingCall.value = null
        if (pendingAutoAnswerCallId == offer.callId) {
            ZagerApp.pendingAutoAnswerCallId.value = null
            CallAudioHelper.stopAll()
            NotificationHelper.cancelIncomingCallNotification(context, offer.callId)
            incomingCall = null
            remoteSignals.resetReplayCache()
            callConnected = true
            api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, tok)
            scope.launch {
                repeat(15) {
                    if (api.wsConnected.value) return@repeat
                    delay(200L)
                }
                api.sendWsPayload(
                    JSONObject().apply {
                        put("type", "call_accept")
                        put("toUserId", offer.fromUserId)
                        put("callId", offer.callId)
                    }
                )
            }
            route = ZagerRoute.Call(
                peerId = offer.fromUserId,
                peerName = offer.fromDisplayName,
                callId = offer.callId,
                isVideo = offer.isVideo,
                isCaller = false,
                startedAt = System.currentTimeMillis()
            )
        } else {
            incomingCall = offer
        }
    }

    LaunchedEffect(pendingIncomingCallDismiss) {
        val dismissId = pendingIncomingCallDismiss ?: return@LaunchedEffect
        ZagerApp.pendingIncomingCallDismiss.value = null
        CallAudioHelper.stopAll()
        NotificationHelper.cancelIncomingCallNotification(context, dismissId)
        if (incomingCall?.callId == dismissId) incomingCall = null
        val activeCall = route as? ZagerRoute.Call
        if (activeCall != null && activeCall.callId == dismissId) {
            callConnected = false
            route = ZagerRoute.Chat(activeCall.peerId)
        }
    }

    LaunchedEffect(incomingCall) {
        val offerNow = incomingCall
        if (offerNow != null) {
            if (!NotificationHelper.isCallNotificationActive(context, offerNow.callId)) {
                CallAudioHelper.startIncomingRing(context)
            }
        } else {
            val activeCall = route as? ZagerRoute.Call
            if (activeCall == null || !activeCall.isCaller || callConnected) {
                CallAudioHelper.stopAll()
            }
        }
    }

    LaunchedEffect(route, callConnected) {
        val activeCall = route as? ZagerRoute.Call
        if (activeCall != null && activeCall.isCaller && !callConnected) {
            CallAudioHelper.startOutgoingRingback()
        } else if (incomingCall == null) {
            CallAudioHelper.stopAll()
        }
    }

    DisposableEffect(Unit) {
        onDispose { CallAudioHelper.stopAll() }
    }

    fun refreshFriendsList() {
        val tok = authToken ?: return
        scope.launch {
            api.getFriends(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { loaded ->
                loaded.forEach { prefs.saveFriendAvatarFileId(it.id, it.avatarFileId) }
                val openPeer = (route as? ZagerRoute.Chat)?.friendId
                friends = if (openPeer != null) {
                    loaded.map { if (it.id == openPeer) it.copy(unreadCount = 0) else it }
                } else {
                    loaded
                }
                currentUser?.id?.let { uid ->
                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        ZagerApp.localDb.saveFriends(uid, loaded)
                    }
                }
            }
            api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { groups = it }
            api.getNotes(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { notes = it }
            api.getStickers(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { stickers = it }
            api.getFolders(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { folders = it }
            api.getScheduledMessages(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { scheduledMessages = it }
            api.getNotifications(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { (items, unread) ->
                notifications = items
                unreadNotifCount = unread
            }
            api.getFriendRequests(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { (inc, out) ->
                incomingFriendRequests = inc
                outgoingFriendRequests = out
            }
        }
    }

    fun refreshNotificationsAndRequests() {
        val tok = authToken ?: return
        scope.launch {
            api.getNotifications(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { (items, unread) ->
                notifications = items
                unreadNotifCount = unread
            }
            api.getFriendRequests(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { (inc, out) ->
                incomingFriendRequests = inc
                outgoingFriendRequests = out
            }
        }
    }

    fun performUnfriend(friendId: String, navigateBackToFriends: Boolean = false) {
        val tok = authToken ?: return
        scope.launch {
            api.unfriend(ZagerPreferences.DEFAULT_SERVER_URL, tok, friendId)
                .onSuccess {
                    friends = friends.filterNot { it.id == friendId }
                    if (activeProfileWall?.userId == friendId) {
                        activeProfileWall = activeProfileWall?.copy(isFriend = false)
                    }
                    Toast.makeText(context, "Đã hủy kết bạn", Toast.LENGTH_SHORT).show()
                    if (navigateBackToFriends) route = ZagerRoute.Friends
                }
                .onFailure {
                    Toast.makeText(context, it.message ?: "Không thể hủy kết bạn", Toast.LENGTH_SHORT).show()
                }
        }
    }

    fun refreshGroupsList() {
        val tok = authToken ?: return
        val uid = currentUser?.id
        scope.launch {
            api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { loaded ->
                groups = loaded
                if (uid != null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        ZagerApp.localDb.saveGroups(uid, loaded)
                    }
                }
            }
        }
    }

    var groupParentRoute by remember { mutableStateOf<ZagerRoute>(ZagerRoute.Friends) }

    fun openUserProfile(targetUserId: String, fromRoute: ZagerRoute) {
        val tok = authToken ?: return
        profileParentRoute = fromRoute
        route = ZagerRoute.Profile(targetUserId)
        activeProfileWall = null
        profileLoading = true
        scope.launch {
            api.getUserProfile(ZagerPreferences.DEFAULT_SERVER_URL, tok, targetUserId)
                .onSuccess { activeProfileWall = it }
                .onFailure { Toast.makeText(context, it.message ?: "Không tải được trang cá nhân", Toast.LENGTH_SHORT).show() }
            profileLoading = false
        }
    }

    fun openWithLockCheck(chatKey: String, label: String, action: () -> Unit) {
        if (chatKey in lockedChatKeys && prefs.hasChatLockPin()) {
            pendingUnlockTarget = label to action
        } else {
            action()
        }
    }

    fun toggleChatLock(chatKey: String) {
        if (chatKey !in lockedChatKeys && !prefs.hasChatLockPin()) {
            settingNewChatPinFor = chatKey
        } else if (chatKey in lockedChatKeys && prefs.hasChatLockPin()) {
            pendingUnlockTarget = "gỡ khóa đoạn chat" to {
                prefs.toggleChatLocked(chatKey)
                lockedChatKeys = prefs.getLockedChatKeys()
                authToken?.let { tok ->
                    scope.launch { api.syncChatLockedFlag(ZagerPreferences.DEFAULT_SERVER_URL, tok, chatKey, false) }
                }
                Toast.makeText(context, "Đã mở khóa đoạn chat", Toast.LENGTH_SHORT).show()
            }
        } else {
            val nowLocked = prefs.toggleChatLocked(chatKey)
            lockedChatKeys = prefs.getLockedChatKeys()
            authToken?.let { tok ->
                scope.launch { api.syncChatLockedFlag(ZagerPreferences.DEFAULT_SERVER_URL, tok, chatKey, nowLocked) }
            }
            Toast.makeText(context, if (nowLocked) "Đã khóa đoạn chat" else "Đã mở khóa đoạn chat", Toast.LENGTH_SHORT).show()
        }
    }

    fun openGroupChat(group: GroupInfo, fromRoute: ZagerRoute) {
        val tok = authToken ?: return
        val uid = currentUser?.id ?: return
        groupParentRoute = fromRoute
        route = ZagerRoute.GroupChat(group.id)
        groupMessages = emptyList()
        groupPolls = emptyList()
        groupReadReceipts = emptyList()
        scope.launch {
            val cachedPack = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val cached = ZagerApp.localDb.loadGroupChat(uid, group.id)
                val pending = ZagerApp.localDb.loadOutbox(uid).filter { it.scope == "group" && it.targetId == group.id }
                cached to pending
            }
            val pendingMsgs = cachedPack.second.map { item ->
                GroupChatMessage(
                    id = item.id,
                    groupId = group.id,
                    fromUserId = uid,
                    senderName = currentUser?.displayName ?: "Tôi",
                    type = runCatching { MessageType.valueOf(item.msgType) }.getOrDefault(MessageType.TEXT),
                    content = item.body,
                    fileName = item.fileName,
                    fileSizeBytes = item.sizeBytes,
                    mimeType = item.mimeType,
                    timestamp = item.createdAt,
                    replyToMessageId = item.replyToId,
                    status = if (item.status == "FAILED") "FAILED" else "QUEUED"
                )
            }
            if (cachedPack.first.isNotEmpty() || pendingMsgs.isNotEmpty()) {
                val seen = cachedPack.first.map { it.id }.toSet()
                groupMessages = cachedPack.first + pendingMsgs.filterNot { it.id in seen }
            }
            api.getGroupMessages(ZagerPreferences.DEFAULT_SERVER_URL, tok, group.id).onSuccess { loaded ->
                val names = group.members.associate { it.id to it.displayName }
                val normalized = loaded.map { m ->
                    if (m.senderName.isNotBlank()) m else m.copy(senderName = names[m.fromUserId] ?: "Thành viên")
                }
                val stillPending = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ZagerApp.localDb.loadOutbox(uid).filter { it.scope == "group" && it.targetId == group.id }
                }.map { item ->
                    GroupChatMessage(
                        id = item.id,
                        groupId = group.id,
                        fromUserId = uid,
                        senderName = currentUser?.displayName ?: "Tôi",
                        type = runCatching { MessageType.valueOf(item.msgType) }.getOrDefault(MessageType.TEXT),
                        content = item.body,
                        fileName = item.fileName,
                        fileSizeBytes = item.sizeBytes,
                        mimeType = item.mimeType,
                        timestamp = item.createdAt,
                        replyToMessageId = item.replyToId,
                        status = if (item.status == "FAILED") "FAILED" else "QUEUED"
                    )
                }
                val loadedIds = normalized.map { it.id }.toSet()
                val merged = normalized + stillPending.filterNot { it.id in loadedIds }
                if ((route as? ZagerRoute.GroupChat)?.groupId == group.id) {
                    groupMessages = merged
                }
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ZagerApp.localDb.saveGroupChat(uid, group.id, merged)
                }
            }
            api.getGroupPolls(ZagerPreferences.DEFAULT_SERVER_URL, tok, group.id).onSuccess { groupPolls = it }
            api.markGroupRead(ZagerPreferences.DEFAULT_SERVER_URL, tok, group.id).onSuccess { groupReadReceipts = it }
        }
    }

    fun clearDmMessages(friend: Friend) {
        val tok = authToken ?: return
        val meId = currentUser?.id ?: return
        scope.launch {
            api.clearChatHistory(ZagerPreferences.DEFAULT_SERVER_URL, tok, "dm", friend.id).onSuccess {
                prefs.clearCachedMessages(meId, friend.id)
                if ((route as? ZagerRoute.Chat)?.friendId == friend.id) chatMessages = emptyList()
                refreshFriendsList()
                Toast.makeText(context, "Đã xóa tin nhắn phía bạn", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(context, it.message ?: "Không thể xóa tin nhắn", Toast.LENGTH_SHORT).show() }
        }
    }

    fun toggleFriendPref(friend: Friend, pinned: Boolean? = null, muted: Boolean? = null) {
        val tok = authToken ?: return
        scope.launch {
            val base = api.getChatPreferences(ZagerPreferences.DEFAULT_SERVER_URL, tok, friend.id)
                .getOrElse { chatPreferencesByFriend[friend.id] ?: com.zager.app.data.ChatPreferences() }
            val next = base.copy(
                pinned = pinned ?: base.pinned,
                muted = muted ?: base.muted
            )
            chatPreferencesByFriend = chatPreferencesByFriend + (friend.id to next)
            api.updateChatPreferences(ZagerPreferences.DEFAULT_SERVER_URL, tok, friend.id, next)
                .onSuccess { refreshFriendsList() }
                .onFailure { Toast.makeText(context, it.message ?: "Không thể cập nhật", Toast.LENGTH_SHORT).show() }
        }
    }

    fun clearGroupMessages(group: GroupInfo) {
        val tok = authToken ?: return
        scope.launch {
            api.clearChatHistory(ZagerPreferences.DEFAULT_SERVER_URL, tok, "group", group.id).onSuccess {
                if ((route as? ZagerRoute.GroupChat)?.groupId == group.id) groupMessages = emptyList()
                refreshGroupsList()
                Toast.makeText(context, "Đã xóa tin nhắn nhóm phía bạn", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(context, it.message ?: "Không thể xóa tin nhắn", Toast.LENGTH_SHORT).show() }
        }
    }

    fun leaveGroupNow(group: GroupInfo) {
        val tok = authToken ?: return
        scope.launch {
            api.leaveGroup(ZagerPreferences.DEFAULT_SERVER_URL, tok, group.id).onSuccess {
                groups = groups.filterNot { it.id == group.id }
                if ((route as? ZagerRoute.GroupChat)?.groupId == group.id) {
                    groupMessages = emptyList()
                    route = groupParentRoute
                }
                Toast.makeText(context, "Đã rời nhóm ${group.name}", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(context, it.message ?: "Không thể rời nhóm", Toast.LENGTH_SHORT).show() }
        }
    }

    fun renameGroupNow(group: GroupInfo, newName: String) {
        val tok = authToken ?: return
        scope.launch {
            api.updateGroupSettings(ZagerPreferences.DEFAULT_SERVER_URL, tok, group.id, name = newName).onSuccess { updated ->
                groups = groups.map { if (it.id == updated.id) updated else it }
                Toast.makeText(context, "Đã đổi tên nhóm", Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(context, it.message ?: "Không thể đổi tên nhóm", Toast.LENGTH_SHORT).show() }
        }
    }

    fun updateGroupPrefs(groupId: String, muted: Boolean?, pinned: Boolean?, wallpaper: String?, accentColor: Long?, updateAccent: Boolean) {
        val tok = authToken ?: return
        scope.launch {
            api.updateGroupPreferences(ZagerPreferences.DEFAULT_SERVER_URL, tok, groupId, muted, pinned, wallpaper, accentColor, updateAccent)
                .onSuccess { refreshGroupsList() }
                .onFailure { Toast.makeText(context, it.message ?: "Không thể lưu tùy chọn nhóm", Toast.LENGTH_SHORT).show() }
        }
    }

    fun openChat(friendId: String) {
        val tok = authToken ?: return
        val samePeer = (route as? ZagerRoute.Chat)?.friendId == friendId
        route = ZagerRoute.Chat(friendId)
        friends = friends.map { if (it.id == friendId) it.copy(unreadCount = 0) else it }
        val userId = currentUser?.id ?: return
        if (!samePeer) chatMessages = emptyList()
        scope.launch {
            if (!samePeer) {
                val cached = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val sqlCached = ZagerApp.localDb.loadChat(userId, friendId)
                    val base = if (sqlCached.isNotEmpty()) sqlCached else prefs.loadCachedMessages(userId, friendId)
                    val pending = ZagerApp.localDb.loadOutbox(userId).filter { it.scope == "dm" && it.targetId == friendId }
                    val pendingMsgs = pending.map { item ->
                        ChatMessage(
                            id = item.id,
                            fromUserId = userId,
                            toUserId = friendId,
                            type = runCatching { MessageType.valueOf(item.msgType) }.getOrDefault(MessageType.TEXT),
                            content = item.body,
                            fileName = item.fileName,
                            fileSizeBytes = item.sizeBytes,
                            mimeType = item.mimeType,
                            timestamp = item.createdAt,
                            status = if (item.status == "FAILED") "FAILED" else "QUEUED",
                            replyToMessageId = item.replyToId
                        )
                    }
                    val baseIds = base.map { it.id }.toSet()
                    base + pendingMsgs.filterNot { it.id in baseIds }
                }
                if (cached.isNotEmpty() && chatMessages.isEmpty()) {
                    chatMessages = cached
                }
            }
            api.getChatPreferences(ZagerPreferences.DEFAULT_SERVER_URL, tok, friendId).onSuccess { loadedPrefs ->
                val cleared = loadedPrefs.copy(unread = false)
                chatPreferencesByFriend = chatPreferencesByFriend + (friendId to cleared)
                prefs.saveChatNotificationPreferences(userId, friendId, cleared.muted, cleared.hidePreview, cleared.notificationSound)
                if (loadedPrefs.unread) api.updateChatPreferences(ZagerPreferences.DEFAULT_SERVER_URL, tok, friendId, cleared)
            }
            api.getMessages(ZagerPreferences.DEFAULT_SERVER_URL, tok, friendId).onSuccess { messages ->
                val incoming = messages.filter { it.toUserId == userId && it.status != "READ" }
                incoming.forEach { api.mutateMessage(ZagerPreferences.DEFAULT_SERVER_URL, tok, it.id, "read") }
                val normalized = messages.map { if (it.toUserId == userId) it.copy(status = "READ") else it }
                val stillPending = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ZagerApp.localDb.loadOutbox(userId).filter { it.scope == "dm" && it.targetId == friendId }
                }.map { item ->
                    ChatMessage(
                        id = item.id,
                        fromUserId = userId,
                        toUserId = friendId,
                        type = runCatching { MessageType.valueOf(item.msgType) }.getOrDefault(MessageType.TEXT),
                        content = item.body,
                        fileName = item.fileName,
                        fileSizeBytes = item.sizeBytes,
                        mimeType = item.mimeType,
                        timestamp = item.createdAt,
                        status = if (item.status == "FAILED") "FAILED" else "QUEUED",
                        replyToMessageId = item.replyToId
                    )
                }
                val loadedIds = normalized.map { it.id }.toSet()
                chatMessages = normalized + stillPending.filterNot { it.id in loadedIds }
                prefs.saveCachedMessages(userId, friendId, chatMessages)
                friends = friends.map { if (it.id == friendId) it.copy(unreadCount = 0) else it }
                refreshFriendsList()
            }
        }
    }

    fun enqueueOfflineMedia(peerId: String, type: MessageType, uri: Uri, isGroup: Boolean = false) {
        val user = currentUser ?: return
        val meta = runCatching { FileUtils.inspectUri(context, uri) }.getOrNull() ?: return
        val localId = "queued-${UUID.randomUUID()}"
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val item = OutboxItem(
            id = localId,
            ownerId = user.id,
            scope = if (isGroup) "group" else "dm",
            targetId = peerId,
            kind = "MEDIA",
            msgType = type.name,
            body = meta.displayName,
            uri = uri.toString(),
            fileName = meta.displayName,
            mimeType = meta.mimeType,
            sizeBytes = meta.sizeBytes,
            createdAt = System.currentTimeMillis()
        )
        scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ZagerApp.localDb.enqueueOutbox(item)
            }
            outboxWakeFlow.tryEmit(Unit)
        }
        if (isGroup) {
            val queued = GroupChatMessage(
                id = localId, groupId = peerId, fromUserId = user.id,
                senderName = user.displayName, type = type, content = meta.displayName,
                fileName = meta.displayName, fileSizeBytes = meta.sizeBytes, mimeType = meta.mimeType,
                timestamp = item.createdAt, status = "QUEUED"
            )
            if ((route as? ZagerRoute.GroupChat)?.groupId == peerId) {
                groupMessages = groupMessages + queued
            }
        } else {
            val queued = ChatMessage(localId, user.id, peerId, type, meta.displayName, fileName = meta.displayName, fileSizeBytes = meta.sizeBytes, mimeType = meta.mimeType, timestamp = item.createdAt, status = "QUEUED")
            if ((route as? ZagerRoute.Chat)?.friendId == peerId) {
                chatMessages = chatMessages + queued
                prefs.saveCachedMessages(user.id, peerId, chatMessages)
            }
        }
        Toast.makeText(context, "Đã xếp tệp vào hàng đợi; sẽ tự gửi khi có mạng", Toast.LENGTH_SHORT).show()
    }

    fun retryOutboxMessage(localId: String) {
        scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ZagerApp.localDb.resetOutboxForRetry(localId)
            }
            chatMessages = chatMessages.map { if (it.id == localId) it.copy(status = "QUEUED") else it }
            groupMessages = groupMessages.map { if (it.id == localId) it.copy(status = "QUEUED") else it }
            outboxWakeFlow.tryEmit(Unit)
        }
    }

    fun onAuthenticated(tok: String, acc: UserAccount) {
        prefs.saveAuthToken(tok)
        prefs.saveUserIdentity(acc.id, acc.displayName)
        runCatching {
            androidx.core.content.pm.ShortcutManagerCompat.removeDynamicShortcuts(context, listOf("chat_${acc.id}"))
        }
        authToken = tok
        currentUser = acc
        pinLocked = prefs.isAppLockEnabled()
        api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, tok)
        if (settings.notificationsEnabled && settings.keepBackgroundService) {
            ZagerBackgroundService.start(context)
        } else {
            ZagerBackgroundService.stop(context)
        }
        syncFcmToken(tok, force = true)
        if (!prefs.hasSyncedLockedChatsV145()) {
            val lockedNow = prefs.getLockedChatKeys()
            scope.launch {
                for (key in lockedNow) {
                    api.syncChatLockedFlag(ZagerPreferences.DEFAULT_SERVER_URL, tok, key, true)
                }
                prefs.markSyncedLockedChatsV145()
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        com.zager.app.util.ActivitySessionStore.errors.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        refreshServerConfig(manual = false)
        val savedToken = prefs.getAuthToken()
        if (!savedToken.isNullOrBlank()) {
            api.getMe(ZagerPreferences.DEFAULT_SERVER_URL, savedToken)
                .onSuccess { user ->
                    onAuthenticated(savedToken, user)
                    api.getFriends(ZagerPreferences.DEFAULT_SERVER_URL, savedToken).onSuccess { friends = it }
                    api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, savedToken).onSuccess { loadedGroups ->
                        groups = loadedGroups
                        ZagerApp.localDb.saveGroups(user.id, loadedGroups)
                    }
                }
                .onFailure { prefs.clearAuthToken() }
        }
        restoringSession = false
    }

    // Open friend chat when tapped from a Notification or Android Chat Bubble
    LaunchedEffect(pendingOpenFriend, friends, authToken) {
        val targetId = pendingOpenFriend
        val targetFriend = if (!targetId.isNullOrBlank()) friends.firstOrNull { it.id == targetId } else null
        if (targetFriend != null && authToken != null) {
            ZagerApp.pendingOpenFriendId.value = null
            openWithLockCheck("dm:${targetFriend.id}", targetFriend.displayName) { openChat(targetFriend.id) }
        }
    }

    val pendingOpenGroup by ZagerApp.pendingOpenGroupId.collectAsState()
    LaunchedEffect(pendingOpenGroup, groups, authToken) {
        val gid = pendingOpenGroup
        val target = if (!gid.isNullOrBlank()) groups.firstOrNull { it.id == gid } else null
        if (target != null && authToken != null) {
            ZagerApp.pendingOpenGroupId.value = null
            openWithLockCheck("group:${target.id}", target.name) { openGroupChat(target, ZagerRoute.Friends) }
        }
    }

    LaunchedEffect(api) {
        api.events.collect { event ->
            when (event) {
                is RealtimeEvent.NewMessage -> {
                    val msg = event.message
                    val activeChat = route as? ZagerRoute.Chat
                    val meId = currentUser?.id
                    val peerId = if (msg.fromUserId == meId) msg.toUserId else msg.fromUserId

                    if (activeChat != null && activeChat.friendId == peerId) {
                        val normalized = if (msg.toUserId == meId) msg.copy(status = "READ") else msg
                        if (chatMessages.none { it.id == msg.id }) {
                            chatMessages = chatMessages + normalized
                            meId?.let { prefs.saveCachedMessages(it, peerId, chatMessages) }
                        }
                        if (msg.toUserId == meId) {
                            friends = friends.map { if (it.id == peerId) it.copy(unreadCount = 0) else it }
                            val tok = authToken
                            if (tok != null) {
                                scope.launch {
                                    api.mutateMessage(ZagerPreferences.DEFAULT_SERVER_URL, tok, msg.id, "read")
                                    refreshFriendsList()
                                }
                            } else {
                                refreshFriendsList()
                            }
                        } else {
                            refreshFriendsList()
                        }
                    } else {
                        refreshFriendsList()
                    }
                }

                is RealtimeEvent.FriendAdded -> {
                    if (friends.none { it.id == event.friend.id }) {
                        friends = listOf(event.friend) + friends
                    }
                    refreshNotificationsAndRequests()
                }

                is RealtimeEvent.FriendRemoved -> {
                    friends = friends.filterNot { it.id == event.friendId }
                    if (activeProfileWall?.userId == event.friendId) {
                        activeProfileWall = activeProfileWall?.copy(isFriend = false)
                    }
                }

                is RealtimeEvent.FriendRequestReceived -> {
                    Toast.makeText(context, "${event.fromName} đã gửi lời mời kết bạn", Toast.LENGTH_SHORT).show()
                    refreshNotificationsAndRequests()
                }

                is RealtimeEvent.NotificationNew -> {
                    if (notifications.none { it.id == event.notification.id }) {
                        notifications = listOf(event.notification) + notifications
                        if (!event.notification.isRead) unreadNotifCount += 1
                    }
                }

                is RealtimeEvent.ActivityEvent -> {
                    com.zager.app.util.ActivitySessionStore.handleWsEvent(event)
                }

                is RealtimeEvent.ListenTogether -> {
                    if (!com.zager.app.util.ListenTogetherService.isRunning) {
                        val openFriendId = (route as? ZagerRoute.Chat)?.friendId
                        val openGroupId = (route as? ZagerRoute.GroupChat)?.groupId
                        com.zager.app.util.ListenTogetherService.handleWsEvent(
                            context = context,
                            event = event,
                            openFriendId = openFriendId,
                            openGroupId = openGroupId,
                            notifyInvite = { msg -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                        )
                    }
                }

                is RealtimeEvent.Presence -> {
                    friends = friends.map {
                        if (it.id == event.userId) it.copy(isOnline = event.isOnline, lastSeenAt = event.lastSeenAt ?: it.lastSeenAt) else it
                    }
                }

                is RealtimeEvent.Typing -> {
                    typingUsers = if (event.isTyping) typingUsers + event.userId else typingUsers - event.userId
                    typingModes = if (event.isTyping) typingModes + (event.userId to event.mode) else typingModes - event.userId
                }

                is RealtimeEvent.PostActivity -> {
                    Toast.makeText(context, "${event.fromName} ${event.preview}", Toast.LENGTH_SHORT).show()
                    if (!ZagerApp.isAppInForeground && settings.notificationsEnabled) {
                        NotificationHelper.showActivityNotification(
                            context = context,
                            title = event.fromName,
                            body = event.preview,
                            friendId = "post_${event.postId}",
                            avatarFileId = event.fromAvatarFileId
                        )
                    }
                    val tokNow = authToken
                    if (tokNow != null && route is ZagerRoute.Feed) {
                        scope.launch { api.getFeed(ZagerPreferences.DEFAULT_SERVER_URL, tokNow).onSuccess { feedPosts = it } }
                    }
                }

                is RealtimeEvent.FeedUpdated -> {
                    val tokNow = authToken
                    if (tokNow != null && route is ZagerRoute.Feed) {
                        scope.launch { api.getFeed(ZagerPreferences.DEFAULT_SERVER_URL, tokNow).onSuccess { feedPosts = it } }
                    }
                }

                is RealtimeEvent.MessageStatus -> {
                    chatMessages = chatMessages.map { if (it.id == event.messageId) it.copy(status = event.status) else it }
                    val peer = (route as? ZagerRoute.Chat)?.friendId
                    val me = currentUser?.id
                    if (peer != null && me != null) prefs.saveCachedMessages(me, peer, chatMessages)
                }

                is RealtimeEvent.MessageMutation -> {
                    chatMessages = chatMessages.map { message ->
                        if (message.id != event.messageId) message else message.copy(
                            content = event.content,
                            editedAt = if (event.event == "message_edited") System.currentTimeMillis() else message.editedAt,
                            isDeleted = event.event == "message_deleted"
                        )
                    }
                    val peer = (route as? ZagerRoute.Chat)?.friendId
                    val me = currentUser?.id
                    if (peer != null && me != null) prefs.saveCachedMessages(me, peer, chatMessages)
                }

                is RealtimeEvent.MessageReactionEvent -> {
                    chatMessages = chatMessages.map { message ->
                        if (message.id != event.messageId) message
                        else {
                            val filtered = message.reactions.filterNot { it.userId == event.userId }
                            val updated = if (event.emoji.isBlank()) {
                                filtered
                            } else {
                                filtered + MessageReaction(event.userId, event.emoji)
                            }
                            message.copy(reactions = updated)
                        }
                    }
                    val peer = (route as? ZagerRoute.Chat)?.friendId
                    val me = currentUser?.id
                    if (peer != null && me != null) prefs.saveCachedMessages(me, peer, chatMessages)
                }

                is RealtimeEvent.MessagePinChanged -> {
                    chatMessages = chatMessages.map { message ->
                        if (message.id != event.messageId) message else message.copy(isPinned = event.pinned)
                    }
                    val peer = (route as? ZagerRoute.Chat)?.friendId
                    val me = currentUser?.id
                    if (peer != null && me != null) prefs.saveCachedMessages(me, peer, chatMessages)
                }

                is RealtimeEvent.GroupMessage -> {
                    val active = route as? ZagerRoute.GroupChat
                    if (active?.groupId == event.message.groupId && groupMessages.none { it.id == event.message.id }) {
                        groupMessages = groupMessages + event.message.copy(senderName = event.senderName)
                    }
                    refreshGroupsList()
                }

                is RealtimeEvent.GroupMessageMutation -> {
                    val active = route as? ZagerRoute.GroupChat
                    if (active?.groupId == event.groupId) {
                        groupMessages = groupMessages.map { message ->
                            if (message.id != event.messageId) message else message.copy(
                                content = event.content,
                                editedAt = if (event.action == "group_message_edited") System.currentTimeMillis() else message.editedAt,
                                isDeleted = event.action == "group_message_deleted"
                            )
                        }
                    }
                    refreshGroupsList()
                }

                is RealtimeEvent.GroupMessageReactionEvent -> {
                    val active = route as? ZagerRoute.GroupChat
                    if (active?.groupId == event.groupId) {
                        groupMessages = groupMessages.map { message ->
                            if (message.id != event.messageId) message
                            else {
                                val filtered = message.reactions.filterNot { it.userId == event.userId }
                                val updated = if (event.emoji.isBlank()) {
                                    filtered
                                } else {
                                    filtered + MessageReaction(event.userId, event.emoji)
                                }
                                message.copy(reactions = updated)
                            }
                        }
                    }
                }

                is RealtimeEvent.GroupMessagePinChanged -> {
                    val active = route as? ZagerRoute.GroupChat
                    if (active?.groupId == event.groupId) {
                        groupMessages = groupMessages.map { message ->
                            if (message.id != event.messageId) message else message.copy(isPinned = event.pinned)
                        }
                    }
                }

                is RealtimeEvent.ChatNicknameUpdated -> {
                    refreshFriendsList()
                    val activePeer = (route as? ZagerRoute.Chat)?.friendId
                    val tokNow = authToken
                    if (activePeer == event.friendId && tokNow != null) {
                        scope.launch {
                            api.getChatPreferences(ZagerPreferences.DEFAULT_SERVER_URL, tokNow, event.friendId).onSuccess { loaded ->
                                chatPreferencesByFriend = chatPreferencesByFriend + (event.friendId to loaded)
                            }
                            api.getMessages(ZagerPreferences.DEFAULT_SERVER_URL, tokNow, event.friendId).onSuccess { loaded ->
                                chatMessages = loaded
                                currentUser?.id?.let { prefs.saveCachedMessages(it, event.friendId, loaded) }
                            }
                        }
                    }
                }

                is RealtimeEvent.UserUpdated -> {
                    if (event.user.id == currentUser?.id) {
                        currentUser = event.user
                    }
                    refreshFriendsList()
                }

                RealtimeEvent.GroupsChanged -> refreshGroupsList()

                is RealtimeEvent.NoteUpdated -> {
                    val tokNow = authToken
                    if (tokNow != null) {
                        scope.launch { api.getNotes(ZagerPreferences.DEFAULT_SERVER_URL, tokNow).onSuccess { notes = it } }
                    }
                }

                is RealtimeEvent.GroupPollUpdated -> {
                    val active = route as? ZagerRoute.GroupChat
                    val tokNow = authToken
                    if (active?.groupId == event.groupId && tokNow != null) {
                        scope.launch { api.getGroupPolls(ZagerPreferences.DEFAULT_SERVER_URL, tokNow, event.groupId).onSuccess { groupPolls = it } }
                    }
                }

                is RealtimeEvent.GroupReadUpdated -> {
                    val active = route as? ZagerRoute.GroupChat
                    val tokNow = authToken
                    if (active?.groupId == event.groupId && tokNow != null) {
                        scope.launch { api.markGroupRead(ZagerPreferences.DEFAULT_SERVER_URL, tokNow, event.groupId).onSuccess { groupReadReceipts = it } }
                    }
                }

                is RealtimeEvent.CallInvite -> {
                    incomingCall = event.offer
                }

                is RealtimeEvent.CallAccept -> {
                    CallAudioHelper.stopAll()
                    NotificationHelper.cancelIncomingCallNotification(context, event.callId)
                    val activeCall = route as? ZagerRoute.Call
                    if (activeCall != null && activeCall.callId == event.callId) callConnected = true
                }

                is RealtimeEvent.CallReject -> {
                    CallAudioHelper.stopAll()
                    NotificationHelper.cancelIncomingCallNotification(context, event.callId)
                    val activeCall = route as? ZagerRoute.Call
                    if (activeCall != null && activeCall.callId == event.callId) {
                        scope.launch { api.saveCallHistory(ZagerPreferences.DEFAULT_SERVER_URL, authToken.orEmpty(), activeCall.callId, activeCall.peerId, activeCall.isVideo, if (activeCall.isCaller) "OUTGOING" else "INCOMING", "REJECTED", 0, activeCall.startedAt) }
                        Toast.makeText(context, "Đối phương đã từ chối cuộc gọi", Toast.LENGTH_SHORT).show()
                        callConnected = false
                        route = ZagerRoute.Chat(activeCall.peerId)
                    }
                }

                is RealtimeEvent.CallEnd -> {
                    CallAudioHelper.stopAll()
                    NotificationHelper.cancelIncomingCallNotification(context, event.callId)
                    val activeCall = route as? ZagerRoute.Call
                    if (activeCall != null && activeCall.callId == event.callId) {
                        scope.launch { api.saveCallHistory(ZagerPreferences.DEFAULT_SERVER_URL, authToken.orEmpty(), activeCall.callId, activeCall.peerId, activeCall.isVideo, if (activeCall.isCaller) "OUTGOING" else "INCOMING", "COMPLETED", ((System.currentTimeMillis() - activeCall.startedAt) / 1000).coerceAtLeast(0), activeCall.startedAt) }
                        Toast.makeText(context, "Cuộc gọi đã kết thúc", Toast.LENGTH_SHORT).show()
                        callConnected = false
                        route = ZagerRoute.Chat(activeCall.peerId)
                    }
                    if (incomingCall?.callId == event.callId) incomingCall = null
                }

                is RealtimeEvent.WebRtcSignal -> remoteSignals.tryEmit(event.callId to event.signalJson)

                is RealtimeEvent.P2PFileOffer -> {
                    incomingP2POffer = event.offer
                    if (settings.notificationsEnabled && !ZagerApp.isAppInForeground) {
                        NotificationHelper.showActivityNotification(
                            context = context,
                            title = event.offer.fromDisplayName,
                            body = "Muốn gửi tệp P2P: ${event.offer.fileName}",
                            friendId = event.offer.fromUserId
                        )
                    }
                }

                is RealtimeEvent.P2PFileAccept -> {
                    if (activeP2PSession?.transferId == event.transferId) {
                        p2pAccepted = true
                        uploadProgress = 0.02f
                        transferStatusText = "Đang kết nối P2P trực tiếp..."
                    }
                }

                is RealtimeEvent.P2PFileReject -> {
                    if (activeP2PSession?.transferId == event.transferId) {
                        Toast.makeText(context, "Đối phương đã từ chối nhận tệp P2P", Toast.LENGTH_SHORT).show()
                        activeP2PSession = null
                        p2pAccepted = false
                        uploadProgress = null
                        transferStatusText = null
                    }
                }

                is RealtimeEvent.P2PFileSignal -> {
                    p2pSignals.tryEmit(event.transferId to event.signalJson)
                }

                is RealtimeEvent.ServerConfigUpdated -> {
                    serverConfig = event.config
                    if (event.config.maintenanceEnabled) dismissedMaintenance = false
                }

                is RealtimeEvent.SystemBroadcastEvent -> {
                    activeBroadcast = event.broadcast
                    context.getSharedPreferences("zager_server_cfg", android.content.Context.MODE_PRIVATE)
                        .edit().putString("last_bc_id", event.broadcast.id).apply()
                }

                is RealtimeEvent.SystemBroadcastCleared -> {
                    activeBroadcast = null
                    context.getSharedPreferences("zager_server_cfg", android.content.Context.MODE_PRIVATE)
                        .edit().remove("last_bc_id").apply()
                }
            }
        }
    }

    DisposableEffect(authToken, currentUser?.id) {
        val uid = currentUser?.id
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                if (uid != null) {
                    ZagerApp.localDb.resetAllPendingBackoff(uid)
                    outboxWakeFlow.tryEmit(Unit)
                    val tok = latestAuthToken
                    if (tok != null && prefs.settings.value.notificationsEnabled) {
                        scope.launch(kotlinx.coroutines.Dispatchers.Main) {
                            syncFcmToken(tok, force = false)
                        }
                    }
                }
            }
        }
        val registered = if (uid != null && cm != null) {
            runCatching {
                val req = android.net.NetworkRequest.Builder().build()
                cm.registerNetworkCallback(req, callback)
                true
            }.getOrDefault(false)
        } else false
        onDispose {
            if (registered && cm != null) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }

    LaunchedEffect(authToken, currentUser?.id) {
        val tokenNow = authToken ?: return@LaunchedEffect
        val userIdNow = currentUser?.id ?: return@LaunchedEffect
        // One-time migration from legacy SharedPreferences offline queue to SQLite outbox
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val legacyQueue = prefs.queuedMessages(userIdNow)
            for (legacy in legacyQueue) {
                val localId = legacy.optString("localId")
                val peer = legacy.optString("friendId")
                if (localId.isBlank() || peer.isBlank()) {
                    if (localId.isNotBlank()) prefs.removeQueuedTextMessage(userIdNow, localId)
                    continue
                }
                val isMedia = legacy.optString("kind") == "MEDIA"
                ZagerApp.localDb.enqueueOutbox(
                    OutboxItem(
                        id = localId,
                        ownerId = userIdNow,
                        scope = "dm",
                        targetId = peer,
                        kind = if (isMedia) "MEDIA" else "TEXT",
                        msgType = if (isMedia) legacy.optString("type", MessageType.FILE.name) else MessageType.TEXT.name,
                        body = if (isMedia) legacy.optString("fileName") else legacy.optString("text"),
                        replyToId = legacy.optString("replyToId").takeIf { it.isNotBlank() },
                        uri = if (isMedia) legacy.optString("uri").takeIf { it.isNotBlank() } else null,
                        fileName = if (isMedia) legacy.optString("fileName").takeIf { it.isNotBlank() } else null,
                        sizeBytes = if (isMedia) legacy.optLong("sizeBytes", 0L) else 0L,
                        createdAt = System.currentTimeMillis()
                    )
                )
                prefs.removeQueuedTextMessage(userIdNow, localId)
            }
        }
        while (true) {
            api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, tokenNow)
            val now = System.currentTimeMillis()
            val pendingItems = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ZagerApp.localDb.loadOutbox(userIdNow).filter { it.status == "PENDING" }
            }
            var earliestNextTry = now + 8_000L
            for (item in pendingItems) {
                if (item.nextTryAt > now) {
                    if (item.nextTryAt < earliestNextTry) earliestNextTry = item.nextTryAt
                    continue
                }
                val msgType = runCatching { MessageType.valueOf(item.msgType) }.getOrDefault(MessageType.TEXT)
                if (item.scope == "group") {
                    val res: Result<GroupChatMessage> = if (item.kind == "MEDIA") {
                        val uri = item.uri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                        if (uri == null) {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ZagerApp.localDb.deleteOutboxItem(item.id) }
                            continue
                        }
                        val uploaded = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, tokenNow, uri) { }
                        if (uploaded.isFailure) Result.failure(uploaded.exceptionOrNull() ?: Exception("Upload failed"))
                        else {
                            val f = uploaded.getOrThrow()
                            api.sendGroupMessage(
                                baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                token = tokenNow,
                                groupId = item.targetId,
                                content = f.fileName,
                                type = msgType,
                                fileId = f.fileId,
                                fileName = f.fileName,
                                fileSizeBytes = f.sizeBytes,
                                mimeType = f.mimeType
                            )
                        }
                    } else {
                        api.sendGroupMessage(
                            baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                            token = tokenNow,
                            groupId = item.targetId,
                            content = item.body,
                            type = MessageType.TEXT,
                            replyToId = item.replyToId
                        )
                    }
                    res.onSuccess { sent ->
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ZagerApp.localDb.deleteOutboxItem(item.id)
                        }
                        if ((route as? ZagerRoute.GroupChat)?.groupId == item.targetId) {
                            val nextList = groupMessages.map { if (it.id == item.id) sent else it }
                                .let { list -> if (list.any { it.id == sent.id }) list else list + sent }
                            groupMessages = nextList
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                ZagerApp.localDb.saveGroupChat(userIdNow, item.targetId, nextList)
                            }
                        }
                        refreshGroupsList()
                    }.onFailure { err ->
                        val nextAttempts = item.attempts + 1
                        val failedHard = nextAttempts >= 6
                        val backoffMs = minOf(60_000L, 1_000L shl minOf(nextAttempts, 6))
                        val nextAt = System.currentTimeMillis() + backoffMs
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ZagerApp.localDb.markOutboxAttemptFailed(
                                item.id, nextAttempts, nextAt,
                                if (failedHard) "FAILED" else "PENDING",
                                err.message
                            )
                        }
                        if (failedHard && (route as? ZagerRoute.GroupChat)?.groupId == item.targetId) {
                            groupMessages = groupMessages.map { if (it.id == item.id) it.copy(status = "FAILED") else it }
                        } else if (!failedHard && nextAt < earliestNextTry) {
                            earliestNextTry = nextAt
                        }
                    }
                } else {
                    val res: Result<ChatMessage> = if (item.kind == "MEDIA") {
                        val uri = item.uri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                        if (uri == null) {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ZagerApp.localDb.deleteOutboxItem(item.id) }
                            continue
                        }
                        val uploaded = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, tokenNow, uri) { }
                        if (uploaded.isFailure) Result.failure(uploaded.exceptionOrNull() ?: Exception("Upload failed"))
                        else {
                            val f = uploaded.getOrThrow()
                            api.sendMessage(
                                ZagerPreferences.DEFAULT_SERVER_URL, tokenNow, item.targetId,
                                msgType, f.fileName, f.fileId, f.fileName, f.sizeBytes, f.mimeType
                            )
                        }
                    } else {
                        api.sendMessage(
                            ZagerPreferences.DEFAULT_SERVER_URL, tokenNow, item.targetId,
                            MessageType.TEXT, item.body, replyToMessageId = item.replyToId
                        )
                    }
                    res.onSuccess { sent ->
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ZagerApp.localDb.deleteOutboxItem(item.id)
                        }
                        if ((route as? ZagerRoute.Chat)?.friendId == item.targetId) {
                            val nextList = chatMessages.map { if (it.id == item.id) sent else it }
                                .let { list -> if (list.any { it.id == sent.id }) list else list + sent }
                            chatMessages = nextList
                            prefs.saveCachedMessages(userIdNow, item.targetId, nextList)
                        }
                        refreshFriendsList()
                    }.onFailure { err ->
                        val nextAttempts = item.attempts + 1
                        val failedHard = nextAttempts >= 6
                        val backoffMs = minOf(60_000L, 1_000L shl minOf(nextAttempts, 6))
                        val nextAt = System.currentTimeMillis() + backoffMs
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            ZagerApp.localDb.markOutboxAttemptFailed(
                                item.id, nextAttempts, nextAt,
                                if (failedHard) "FAILED" else "PENDING",
                                err.message
                            )
                        }
                        if (failedHard && (route as? ZagerRoute.Chat)?.friendId == item.targetId) {
                            chatMessages = chatMessages.map { if (it.id == item.id) it.copy(status = "FAILED") else it }
                            prefs.saveCachedMessages(userIdNow, item.targetId, chatMessages)
                        } else if (!failedHard && nextAt < earliestNextTry) {
                            earliestNextTry = nextAt
                        }
                    }
                }
            }
            val sleepMs = (earliestNextTry - System.currentTimeMillis()).coerceIn(1_000L, 8_000L)
            kotlinx.coroutines.withTimeoutOrNull(sleepMs) { outboxWakeFlow.first() }
        }
    }

    val view = LocalView.current
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val isDark = settings.themeMode.isDark
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }

    ZagerTheme(
        darkTheme = settings.darkMode,
        accentPreset = settings.accentPreset,
        themeMode = settings.themeMode
    ) {
        if (restoringSession) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@ZagerTheme
        }

        val user = currentUser
        val token = authToken
        LaunchedEffect(route) {
            MainActivity.isInCallRoute = route is ZagerRoute.Call
        }
        LaunchedEffect(user?.id) {
            val uid = user?.id ?: return@LaunchedEffect
            if (friends.isEmpty()) {
                val cachedFriends = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ZagerApp.localDb.loadFriends(uid)
                }
                if (cachedFriends.isNotEmpty() && friends.isEmpty()) {
                    friends = cachedFriends
                }
            }
            if (groups.isEmpty()) {
                val cachedGroups = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ZagerApp.localDb.loadGroups(uid)
                }
                if (cachedGroups.isNotEmpty() && groups.isEmpty()) {
                    groups = cachedGroups
                }
            }
        }
        LaunchedEffect(chatMessages, route) {
            val uid = user?.id ?: return@LaunchedEffect
            val peerId = (route as? ZagerRoute.Chat)?.friendId ?: return@LaunchedEffect
            if (chatMessages.isNotEmpty()) {
                val snapshot = chatMessages
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ZagerApp.localDb.saveChat(uid, peerId, snapshot)
                }
            }
        }
        LaunchedEffect(groupMessages, route) {
            val uid = user?.id ?: return@LaunchedEffect
            val gid = (route as? ZagerRoute.GroupChat)?.groupId ?: return@LaunchedEffect
            if (groupMessages.isNotEmpty()) {
                val snapshot = groupMessages
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    ZagerApp.localDb.saveGroupChat(uid, gid, snapshot)
                }
            }
        }
        if (user != null && token != null && pinLocked && prefs.isAppLockEnabled()) {
            AppLockScreen(
                onUnlock = { candidate ->
                    if (prefs.verifyAppPin(candidate)) pinLocked = false
                    else Toast.makeText(context, "Mã PIN không đúng", Toast.LENGTH_SHORT).show()
                },
                onBiometricUnlock = { pinLocked = false }
            )
            return@ZagerTheme
        }
        if (user == null || token == null) {
            AuthScreen(
                selectedAccent = settings.accentPreset,
                onSelectAccent = { prefs.setAccentPreset(it) },
                onRegister = { username, displayName, password, bio, avatarColor ->
                    val res = api.register(
                        ZagerPreferences.DEFAULT_SERVER_URL,
                        username,
                        displayName,
                        password,
                        bio,
                        avatarColor
                    )
                    res.fold(
                        onSuccess = { (tok, acc) ->
                            onAuthenticated(tok, acc)
                            route = ZagerRoute.Friends
                            api.getFriends(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { friends = it }
                            api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { groups = it }
                            null
                        },
                        onFailure = { it.message ?: "Không thể kết nối máy chủ Zager" }
                    )
                },
                onLogin = { username, password ->
                    val res = api.login(ZagerPreferences.DEFAULT_SERVER_URL, username, password)
                    res.fold(
                        onSuccess = { (tok, acc) ->
                            onAuthenticated(tok, acc)
                            route = ZagerRoute.Friends
                            api.getFriends(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { friends = it }
                            api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { groups = it }
                            null
                        },
                        onFailure = { it.message ?: "Không thể đăng nhập" }
                    )
                }
            )
            ServerStatusDialogs(
                serverConfig = serverConfig,
                activeBroadcast = activeBroadcast,
                currentVersionCode = currentVersionCode,
                currentVersionName = currentVersionName,
                dismissedUpdateVersion = dismissedUpdateVersion,
                forceShowUpdate = forceShowUpdateDialog,
                dismissedMaintenance = dismissedMaintenance,
                onDismissBroadcast = { activeBroadcast = null },
                onDismissUpdate = { ver ->
                    dismissedUpdateVersion = ver
                    prefs.setDismissedUpdateVersion(ver)
                    forceShowUpdateDialog = false
                },
                onCloseForcedUpdateDialog = { forceShowUpdateDialog = false },
                onDismissMaintenance = { dismissedMaintenance = true },
                onOpenUpdateUrl = { url -> FileUtils.openExternalUrl(context, url) }
            )
            return@ZagerTheme
        }

        BackHandler(enabled = route !is ZagerRoute.Friends) {
            route = when (val r = route) {
                is ZagerRoute.Call -> {
                    val wasConnected = callConnected
                    val seconds = if (wasConnected) ((System.currentTimeMillis() - r.startedAt) / 1000).coerceAtLeast(0).toInt() else 0
                    api.sendWsPayload(
                        JSONObject().apply {
                            put("type", "call_end")
                            put("toUserId", r.peerId)
                            put("callId", r.callId)
                        }
                    )
                    callConnected = false
                    val kind = if (r.isVideo) "Cuộc gọi video" else "Cuộc gọi thoại"
                    val summary = "$kind • ${String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)}"
                    scope.launch {
                        api.saveCallHistory(
                            ZagerPreferences.DEFAULT_SERVER_URL,
                            token,
                            r.callId,
                            r.peerId,
                            r.isVideo,
                            if (r.isCaller) "OUTGOING" else "INCOMING",
                            if (seconds > 0) "COMPLETED" else "CANCELLED",
                            seconds.toLong(),
                            r.startedAt
                        )
                        api.sendMessage(
                            baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                            token = token,
                            toUserId = r.peerId,
                            type = MessageType.CALL,
                            content = summary
                        )
                    }
                    ZagerRoute.Chat(r.peerId)
                }
                is ZagerRoute.Chat -> {
                    friends = friends.map { if (it.id == r.friendId) it.copy(unreadCount = 0) else it }
                    refreshFriendsList()
                    ZagerRoute.Friends
                }
                else -> ZagerRoute.Friends
            }
        }

        // Hidden P2P WebRTC DataChannel Host
        val p2pSession = activeP2PSession
        if (p2pSession != null) {
            P2PFileTransferHost(
                context = context,
                session = p2pSession,
                peerAccepted = p2pAccepted,
                remoteSignals = p2pSignals,
                onSendSignal = { tid, peerId, sigJson ->
                    api.sendWsPayload(
                        JSONObject().apply {
                            put("type", "p2p_file_signal")
                            put("toUserId", peerId)
                            put("transferId", tid)
                            put("signal", JSONObject(sigJson))
                        }
                    )
                },
                onProgress = { p, label ->
                    uploadProgress = p
                    transferStatusText = label
                },
                onCompleted = { success, msg ->
                    scope.launch {
                        if (success && p2pSession.isSender) {
                            api.sendMessage(
                                baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                token = token,
                                toUserId = p2pSession.peerId,
                                type = MessageType.FILE,
                                content = p2pSession.fileName,
                                fileName = p2pSession.fileName,
                                fileSizeBytes = p2pSession.fileSizeBytes,
                                mimeType = p2pSession.mimeType
                            )
                        }
                        activeP2PSession = null
                        p2pAccepted = false
                        uploadProgress = null
                        transferStatusText = null
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            )
        }

        val density = LocalDensity.current
        val imeOpen = WindowInsets.ime.getBottom(density) > 0
        val currentHomeTab = when (route) {
            is ZagerRoute.Friends -> com.zager.app.ui.screens.ZagerHomeTab.INBOX
            is ZagerRoute.Feed -> com.zager.app.ui.screens.ZagerHomeTab.FEED
            is ZagerRoute.CallHistory -> com.zager.app.ui.screens.ZagerHomeTab.CALLS
            is ZagerRoute.Settings -> com.zager.app.ui.screens.ZagerHomeTab.PROFILE
            else -> null
        }

        Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = route,
            label = "route_transition",
            contentKey = { r ->
                when (r) {
                    is ZagerRoute.Chat -> "chat_${r.friendId}"
                    is ZagerRoute.GroupChat -> "group_${r.groupId}"
                    is ZagerRoute.Call -> "call_${r.callId}"
                    is ZagerRoute.Profile -> "profile_${r.userId}"
                    else -> r::class.java.name
                }
            },
            transitionSpec = {
                fun depth(r: ZagerRoute): Int = when (r) {
                    is ZagerRoute.Friends -> 0
                    is ZagerRoute.Feed -> 1
                    is ZagerRoute.Groups, is ZagerRoute.Reminders, is ZagerRoute.Settings, is ZagerRoute.CallHistory -> 1
                    is ZagerRoute.Chat, is ZagerRoute.GroupChat, is ZagerRoute.Profile -> 2
                    is ZagerRoute.Call -> 3
                }
                val forward = depth(targetState) >= depth(initialState)
                if (forward) {
                    (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { it / 3 } + fadeIn(tween(200)))
                        .togetherWith(slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -it / 6 } + fadeOut(tween(160)))
                } else {
                    (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 6 } + fadeIn(tween(200)))
                        .togetherWith(slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 3 } + fadeOut(tween(160)))
                }
            }
        ) { activeRoute ->
        when (activeRoute) {
            is ZagerRoute.Friends -> {
                FriendsScreen(
                    currentUser = user,
                    friends = friends,
                    groups = groups,
                    typingUsers = typingUsers,
                    resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                    wsConnected = wsConnected,
                    onRefresh = {
                        api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, token)
                        refreshFriendsList()
                    },
                    onSelectFriend = { friend ->
                        openWithLockCheck("dm:${friend.id}", friend.displayName) { openChat(friend.id) }
                    },
                    onSelectGroup = { group ->
                        openWithLockCheck("group:${group.id}", group.name) { openGroupChat(group, ZagerRoute.Friends) }
                    },
                    onClearDmMessages = { friend -> clearDmMessages(friend) },
                    onTogglePinFriend = { friend -> toggleFriendPref(friend, pinned = !friend.pinned) },
                    onToggleMuteFriend = { friend -> toggleFriendPref(friend, muted = !friend.muted) },
                    onClearGroupMessages = { group -> clearGroupMessages(group) },
                    onLeaveGroup = { group -> leaveGroupNow(group) },
                    onRenameGroup = { group, newName -> renameGroupNow(group, newName) },
                    onTogglePinGroup = { group -> updateGroupPrefs(group.id, null, !group.pinned, null, null, false) },
                    onToggleMuteGroup = { group -> updateGroupPrefs(group.id, !group.muted, null, null, null, false) },
                    onSearchUsers = { q -> api.searchUsers(ZagerPreferences.DEFAULT_SERVER_URL, token, q) },
                    onAddFriendByUsername = { uname ->
                        val res = api.addFriend(ZagerPreferences.DEFAULT_SERVER_URL, token, uname)
                        res.onSuccess { r ->
                            if (r.status == "FRIENDS") refreshFriendsList()
                            else refreshNotificationsAndRequests()
                        }
                        res
                    },
                    unreadNotifCount = unreadNotifCount,
                    onUnfriend = { friend -> performUnfriend(friend.id) },
                    onOpenReminders = {
                        refreshNotificationsAndRequests()
                        route = ZagerRoute.Reminders
                    },
                    onOpenSettings = {
                        route = ZagerRoute.Settings
                        scope.launch { api.getPrivacy(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { privacySettings = it } }
                    },
                    onOpenGroups = { refreshGroupsList(); route = ZagerRoute.Groups },
                    onSearchMessages = { query -> api.searchMessages(ZagerPreferences.DEFAULT_SERVER_URL, token, query) },
                    onOpenCallHistory = {
                        route = ZagerRoute.CallHistory
                        scope.launch { api.getCallHistory(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { callHistory = it } }
                    },
                    pendingAddUsername = pendingAddUsername,
                    onConsumeScannedUsername = { ZagerApp.pendingAddUsername.value = null },
                    notes = notes,
                    typingModes = typingModes,
                    onUpdateMyNote = { noteText, musicTitle, musicArtist, previewUrl, artworkUrl ->
                        scope.launch {
                            api.setNote(ZagerPreferences.DEFAULT_SERVER_URL, token, noteText, musicTitle, musicArtist, previewUrl, artworkUrl)
                                .onSuccess { api.getNotes(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { notes = it } }
                                .onFailure { Toast.makeText(context, it.message ?: "Không cập nhật được ghi chú", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onSearchMusic = { q -> api.searchMusic(ZagerPreferences.DEFAULT_SERVER_URL, token, q) },
                    onReplyToNote = { friendId, noteText, replyText ->
                        scope.launch {
                            val content = "💭 Trả lời ghi chú: \"$noteText\"\n$replyText"
                            api.sendMessage(
                                baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                token = token,
                                toUserId = friendId,
                                type = MessageType.TEXT,
                                content = content
                            ).onSuccess {
                                Toast.makeText(context, "Đã gửi trả lời ghi chú!", Toast.LENGTH_SHORT).show()
                                refreshFriendsList()
                            }.onFailure {
                                Toast.makeText(context, it.message ?: "Không gửi được trả lời", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onReactToNote = { ownerId, emoji ->
                        scope.launch {
                            api.reactToNote(ZagerPreferences.DEFAULT_SERVER_URL, token, ownerId, emoji)
                                .onSuccess { (myR, list) ->
                                    notes = notes.map { n ->
                                        if (n.userId == ownerId) n.copy(myReaction = myR, reactions = if (ownerId == user.id) list else n.reactions) else n
                                    }
                                    Toast.makeText(
                                        context,
                                        if (myR != null) "Đã thả $myR" else "Đã gỡ cảm xúc",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                .onFailure { Toast.makeText(context, it.message ?: "Không thể thả cảm xúc", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onOpenFeed = {
                        route = ZagerRoute.Feed
                        feedLoading = true
                        scope.launch {
                            api.getFeed(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { feedPosts = it }
                            feedLoading = false
                        }
                    },
                    folders = folders,
                    onCreateFolder = { name, targets ->
                        scope.launch {
                            api.saveFolder(ZagerPreferences.DEFAULT_SERVER_URL, token, name, targets)
                                .onSuccess { api.getFolders(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { folders = it } }
                                .onFailure { Toast.makeText(context, it.message ?: "Không tạo được thư mục", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onDeleteFolder = { id ->
                        scope.launch {
                            api.deleteFolder(ZagerPreferences.DEFAULT_SERVER_URL, token, id)
                                .onSuccess { folders = folders.filterNot { it.id == id } }
                        }
                    },
                    lockedChatKeys = lockedChatKeys,
                    onToggleLockChat = { key -> toggleChatLock(key) },
                    onOpenMyProfile = { openUserProfile(user.id, ZagerRoute.Friends) },
                    onOpenUserProfile = { uid -> openUserProfile(uid, ZagerRoute.Friends) }
                )
            }

            is ZagerRoute.CallHistory -> {
                CallHistoryScreen(
                    history = callHistory,
                    friends = friends,
                    onBack = { route = ZagerRoute.Friends },
                    onCall = { friend, isVideo ->
                        val callId = UUID.randomUUID().toString()
                        remoteSignals.resetReplayCache()
                        callConnected = false
                        api.sendWsPayload(JSONObject().put("type", "call_invite").put("toUserId", friend.id).put("callId", callId).put("isVideo", isVideo))
                        route = ZagerRoute.Call(friend.id, friend.displayName, callId, isVideo, true, System.currentTimeMillis())
                    }
                )
            }

            is ZagerRoute.Groups -> {
                GroupsScreen(
                    currentUserId = user.id,
                    groups = groups,
                    friends = friends,
                    resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                    onBack = { route = ZagerRoute.Friends },
                    onCreateGroup = { name, memberIds ->
                        scope.launch {
                            api.createGroup(ZagerPreferences.DEFAULT_SERVER_URL, token, name, memberIds)
                                .onSuccess { groups = listOf(it) + groups }
                                .onFailure { Toast.makeText(context, it.message ?: "Không thể tạo nhóm", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onSelectGroup = { group -> openWithLockCheck("group:${group.id}", group.name) { openGroupChat(group, ZagerRoute.Groups) } },
                    onClearGroupMessages = { group -> clearGroupMessages(group) },
                    onLeaveGroup = { group -> leaveGroupNow(group) },
                    onRenameGroup = { group, newName -> renameGroupNow(group, newName) },
                    onTogglePinGroup = { group -> updateGroupPrefs(group.id, null, !group.pinned, null, null, false) },
                    onToggleMuteGroup = { group -> updateGroupPrefs(group.id, !group.muted, null, null, null, false) },
                    lockedChatKeys = lockedChatKeys,
                    onToggleLockGroup = { chatKey -> toggleChatLock(chatKey) }
                )
            }

            is ZagerRoute.GroupChat -> {
                val group = groups.firstOrNull { it.id == activeRoute.groupId }
                if (group == null) {
                    route = groupParentRoute
                } else {
                    GroupChatScreen(
                        group = group,
                        currentUserId = user.id,
                        friends = friends,
                        messages = groupMessages,
                        chatFontSize = settings.chatFontSize,
                        uploadProgress = uploadProgress,
                        transferStatusText = transferStatusText,
                        resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                        onBack = { route = groupParentRoute },
                        onSendText = { text, replyToId ->
                            scope.launch {
                                api.sendGroupMessage(
                                    baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                    token = token,
                                    groupId = group.id,
                                    content = text,
                                    type = MessageType.TEXT,
                                    replyToId = replyToId
                                ).onSuccess { sent ->
                                    if (groupMessages.none { it.id == sent.id }) {
                                        groupMessages = groupMessages + sent
                                    }
                                    refreshGroupsList()
                                }.onFailure {
                                    val localId = "queued-${UUID.randomUUID()}"
                                    val item = OutboxItem(
                                        id = localId,
                                        ownerId = user.id,
                                        scope = "group",
                                        targetId = group.id,
                                        kind = "TEXT",
                                        msgType = MessageType.TEXT.name,
                                        body = text,
                                        replyToId = replyToId,
                                        createdAt = System.currentTimeMillis()
                                    )
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        ZagerApp.localDb.enqueueOutbox(item)
                                    }
                                    val queued = GroupChatMessage(
                                        id = localId,
                                        groupId = group.id,
                                        fromUserId = user.id,
                                        senderName = user.displayName,
                                        type = MessageType.TEXT,
                                        content = text,
                                        timestamp = item.createdAt,
                                        replyToMessageId = replyToId,
                                        status = "QUEUED"
                                    )
                                    groupMessages = groupMessages + queued
                                    outboxWakeFlow.tryEmit(Unit)
                                    Toast.makeText(context, "Đã xếp tin nhóm vào hàng đợi; sẽ tự gửi khi có mạng", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onSendMedia = { type, uri ->
                            val doGroupUpload: (Uri) -> Unit = { finalUri ->
                                scope.launch {
                                    uploadProgress = 0.01f
                                    transferStatusText = "Đang tải lên..."
                                    val uploaded = api.uploadFileChunked(
                                        context = context,
                                        baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                        token = token,
                                        uri = finalUri,
                                        onProgress = { p ->
                                            uploadProgress = p
                                            transferStatusText = "Đang tải lên (${(p * 100).toInt()}%)..."
                                        }
                                    )
                                    uploadProgress = null
                                    transferStatusText = null
                                    uploaded.onSuccess { fileRes ->
                                        api.sendGroupMessage(
                                            baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                            token = token,
                                            groupId = group.id,
                                            content = fileRes.fileName,
                                            type = type,
                                            fileId = fileRes.fileId,
                                            fileName = fileRes.fileName,
                                            fileSizeBytes = fileRes.sizeBytes,
                                            mimeType = fileRes.mimeType
                                        ).onSuccess { sent ->
                                            if (groupMessages.none { it.id == sent.id }) {
                                                groupMessages = groupMessages + sent
                                            }
                                            refreshGroupsList()
                                        }.onFailure { enqueueOfflineMedia(group.id, type, finalUri, isGroup = true) }
                                    }.onFailure { enqueueOfflineMedia(group.id, type, finalUri, isGroup = true) }
                                }
                            }
                            when (type) {
                                MessageType.IMAGE -> pendingImageEdit = uri to doGroupUpload
                                MessageType.VIDEO -> pendingVideoEdit = uri to { editedUri, bakedThumb, _ ->
                                    bakedThumb?.delete()
                                    doGroupUpload(editedUri)
                                }
                                else -> doGroupUpload(uri)
                            }
                        },
                        onMessageAction = { message, action, value ->
                            scope.launch {
                                val payload = JSONObject()
                                if (action == "edit") payload.put("content", value.orEmpty())
                                if (action == "react" || action == "unreact") payload.put("emoji", value.orEmpty())
                                api.mutateGroupMessage(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id, message.id, action, payload)
                                    .onSuccess {
                                        groupMessages = groupMessages.map { current ->
                                            if (current.id != message.id) current else when (action) {
                                                "edit" -> current.copy(content = value.orEmpty(), editedAt = System.currentTimeMillis())
                                                "delete" -> current.copy(content = "Tin nhắn đã thu hồi", isDeleted = true)
                                                "react" -> current.copy(reactions = current.reactions.filterNot { it.userId == user.id } + MessageReaction(user.id, value.orEmpty()))
                                                "unreact" -> current.copy(reactions = current.reactions.filterNot { it.userId == user.id })
                                                "pin" -> current.copy(isPinned = true)
                                                "unpin" -> current.copy(isPinned = false)
                                                else -> current
                                            }
                                        }
                                        refreshGroupsList()
                                    }.onFailure { Toast.makeText(context, it.message ?: "Không thể cập nhật tin nhắn", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onAddMember = { memberId ->
                            scope.launch {
                                api.setGroupMember(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id, memberId, "add").onSuccess { refreshGroupsList() }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không thể thêm thành viên", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onRemoveMember = { memberId ->
                            scope.launch {
                                api.setGroupMember(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id, memberId, "remove").onSuccess { refreshGroupsList() }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không thể xóa thành viên", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onSetRole = { memberId, action ->
                            scope.launch {
                                api.setGroupMember(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id, memberId, action).onSuccess { refreshGroupsList() }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không thể cập nhật vai trò", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onRenameGroup = { newName -> renameGroupNow(group, newName) },
                        onChangeGroupAvatar = { uri ->
                            pendingCropEdit = Triple(uri, com.zager.app.ui.screens.CropMode.AVATAR) { croppedUri ->
                                scope.launch {
                                    api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, croppedUri) { }
                                        .onSuccess { uploaded ->
                                            api.updateGroupSettings(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id, avatarFileId = uploaded.fileId, updateAvatar = true)
                                                .onSuccess { updated ->
                                                    groups = groups.map { if (it.id == updated.id) updated else it }
                                                    Toast.makeText(context, "Đã cập nhật ảnh nhóm", Toast.LENGTH_SHORT).show()
                                                }
                                                .onFailure { Toast.makeText(context, it.message ?: "Không đổi được ảnh nhóm", Toast.LENGTH_SHORT).show() }
                                        }
                                        .onFailure { Toast.makeText(context, it.message ?: "Không tải ảnh lên được", Toast.LENGTH_SHORT).show() }
                                }
                            }
                        },
                        onRemoveGroupAvatar = {
                            scope.launch {
                                api.updateGroupSettings(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id, avatarFileId = null, updateAvatar = true)
                                    .onSuccess { updated ->
                                        groups = groups.map { if (it.id == updated.id) updated else it }
                                        Toast.makeText(context, "Đã gỡ ảnh nhóm", Toast.LENGTH_SHORT).show()
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không gỡ được ảnh nhóm", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onUpdateGroupPermissions = { allowAll, editorIds ->
                            scope.launch {
                                api.updateGroupSettings(
                                    baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                    token = token,
                                    groupId = group.id,
                                    allowMemberInfoEdit = allowAll,
                                    infoEditUserIds = editorIds
                                ).onSuccess { updated ->
                                    groups = groups.map { if (it.id == updated.id) updated else it }
                                    Toast.makeText(context, "Đã lưu quyền chỉnh sửa nhóm", Toast.LENGTH_SHORT).show()
                                }.onFailure { Toast.makeText(context, it.message ?: "Không lưu được quyền", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onUpdateGroupPreferences = { muted, pinned, wallpaper, accentColor, updateAccent ->
                            updateGroupPrefs(group.id, muted, pinned, wallpaper, accentColor, updateAccent)
                        },
                        onClearMessages = { clearGroupMessages(group) },
                        onLeaveGroup = { leaveGroupNow(group) },
                        onGalleryOpen = { url -> FileUtils.openExternalUrl(context, url) },
                        allGroups = groups,
                        stickers = stickers,
                        scheduledMessages = scheduledMessages,
                        polls = groupPolls,
                        readReceipts = groupReadReceipts,
                        onForwardMessage = { msg, targets ->
                            scope.launch {
                                api.forwardMessage(
                                    ZagerPreferences.DEFAULT_SERVER_URL, token, targets,
                                    msg.type, msg.content, msg.fileId, msg.fileName, msg.fileSizeBytes, msg.mimeType
                                ).onSuccess { cnt ->
                                    Toast.makeText(context, "Đã chuyển tiếp tới $cnt cuộc trò chuyện", Toast.LENGTH_SHORT).show()
                                    refreshFriendsList()
                                }.onFailure { Toast.makeText(context, it.message ?: "Không thể chuyển tiếp", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onSendSticker = { stk ->
                            scope.launch {
                                api.sendGroupMessage(
                                    ZagerPreferences.DEFAULT_SERVER_URL, token, group.id,
                                    type = MessageType.IMAGE, content = "[Sticker] ${stk.label}",
                                    fileId = stk.fileId, fileName = "sticker.png", fileSizeBytes = 0L, mimeType = "image/png"
                                ).onSuccess { sent ->
                                    if (groupMessages.none { it.id == sent.id }) groupMessages = groupMessages + sent
                                }.onFailure { Toast.makeText(context, it.message ?: "Không gửi được sticker", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onAddSticker = { uri ->
                            scope.launch {
                                api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, uri) { }
                                    .onSuccess { up ->
                                        api.addSticker(ZagerPreferences.DEFAULT_SERVER_URL, token, up.fileId, "Sticker")
                                            .onSuccess { api.getStickers(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { stickers = it } }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không tạo được sticker", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onDeleteSticker = { stk ->
                            scope.launch {
                                api.deleteSticker(ZagerPreferences.DEFAULT_SERVER_URL, token, stk.id)
                                    .onSuccess { stickers = stickers.filterNot { it.id == stk.id } }
                            }
                        },
                        onScheduleMessage = { content, delayMins ->
                            scope.launch {
                                val sendAt = System.currentTimeMillis() + delayMins * 60_000L
                                api.createScheduledMessage(ZagerPreferences.DEFAULT_SERVER_URL, token, "group", group.id, content, sendAt)
                                    .onSuccess {
                                        Toast.makeText(context, "Đã hẹn gửi sau $delayMins phút", Toast.LENGTH_SHORT).show()
                                        api.getScheduledMessages(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { scheduledMessages = it }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không hẹn giờ được", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onCancelScheduled = { id ->
                            scope.launch {
                                api.cancelScheduledMessage(ZagerPreferences.DEFAULT_SERVER_URL, token, id)
                                    .onSuccess { scheduledMessages = scheduledMessages.filterNot { it.id == id } }
                            }
                        },
                        onCreatePoll = { q, opts, multi ->
                            scope.launch {
                                api.createGroupPoll(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id, q, opts, multi)
                                    .onSuccess { groupPolls = it }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không tạo được bình chọn", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onVotePoll = { pollId, optIdx ->
                            scope.launch {
                                api.voteGroupPoll(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id, pollId, optIdx)
                                    .onSuccess { groupPolls = it }
                            }
                        },
                        onRefreshPolls = {
                            scope.launch { api.getGroupPolls(ZagerPreferences.DEFAULT_SERVER_URL, token, group.id).onSuccess { groupPolls = it } }
                        },
                        listenTogetherState = listenTogetherState,
                        listenPositionMs = listenPosMs,
                        listenDurationMs = listenDurMs,
                        listenVolume = listenVolume,
                        onSearchYoutube = { q -> api.searchYoutubeMusic(ZagerPreferences.DEFAULT_SERVER_URL, token, q) },
                        onSearchMusic = { q -> api.searchMusic(ZagerPreferences.DEFAULT_SERVER_URL, token, q) },
                        onUploadListenAudio = { uri, title -> uploadListenAudioFile(uri, title) },
                        onListenVolumeChange = { v -> updateListenVolume(v) },
                        onListenTogetherAction = { action, track, posMs, extra ->
                            sendListenAction(null, group.id, action, track, posMs, extra)
                        },
                        sleepTimerLabel = listenSleepLabel,
                        onFetchLyrics = { t -> api.fetchLyrics(ZagerPreferences.DEFAULT_SERVER_URL, token, t.title, t.artist, t.durationSec) },
                        onLoadPlaylists = { api.getPlaylists(ZagerPreferences.DEFAULT_SERVER_URL, token) },
                        onCreatePlaylist = { name, tracks -> api.createPlaylist(ZagerPreferences.DEFAULT_SERVER_URL, token, name, tracks) },
                        onAddToPlaylist = { pid, t -> api.addTrackToPlaylist(ZagerPreferences.DEFAULT_SERVER_URL, token, pid, t) },
                        onDeletePlaylist = { pid -> api.deletePlaylist(ZagerPreferences.DEFAULT_SERVER_URL, token, pid) },
                        onUpdatePlaylistTracks = { pid, name, tracks -> api.updatePlaylistTracks(ZagerPreferences.DEFAULT_SERVER_URL, token, pid, name, tracks) },
                        onLoadPlaylistIntoRoom = { tracks, replace -> com.zager.app.util.ListenTogetherService.sendLoadPlaylist(null, group.id, tracks, replace) },
                        onSetSleepTimerMinutes = { mins -> com.zager.app.util.ListenTogetherService.setSleepTimerMinutes(mins) },
                        onSetSleepAfterTrack = { com.zager.app.util.ListenTogetherService.setSleepAfterTrack() },
                        onActivityAction = { act, action, extras ->
                            com.zager.app.util.ActivitySessionStore.sendAction(
                                api = api,
                                roomKey = com.zager.app.util.ActivitySessionStore.groupRoomKey(group.id),
                                groupId = group.id,
                                friendId = null,
                                activity = act,
                                action = action,
                                extras = extras
                            )
                        },
                        onLoadActivityState = {
                            com.zager.app.util.ActivitySessionStore.ensureRoomLoaded(
                                api = api,
                                baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                token = token,
                                roomKey = com.zager.app.util.ActivitySessionStore.groupRoomKey(group.id)
                            )
                        },
                        onLoadActivityLeaderboard = {
                            api.getActivityLeaderboard(
                                ZagerPreferences.DEFAULT_SERVER_URL,
                                token,
                                com.zager.app.util.ActivitySessionStore.groupRoomKey(group.id)
                            )
                        },
                        onExportWhiteboardUri = { uri ->
                            scope.launch {
                                uploadProgress = 0.01f
                                transferStatusText = "Đang gửi tranh vẽ..."
                                val up = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, uri) { p -> uploadProgress = p }
                                uploadProgress = null
                                transferStatusText = null
                                up.onSuccess { fr ->
                                    api.sendGroupMessage(
                                        ZagerPreferences.DEFAULT_SERVER_URL, token, group.id,
                                        type = MessageType.IMAGE, content = "Tranh vẽ chung",
                                        fileId = fr.fileId, fileName = fr.fileName,
                                        fileSizeBytes = fr.sizeBytes, mimeType = fr.mimeType
                                    ).onSuccess { msg ->
                                        if (groupMessages.none { it.id == msg.id }) groupMessages = groupMessages + msg
                                        refreshGroupsList()
                                    }
                                }.onFailure { Toast.makeText(context, "Không gửi được tranh vẽ", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onRetryMessage = { localId -> retryOutboxMessage(localId) }
                    )
                }
            }

            is ZagerRoute.Chat -> {
                val friend = friends.firstOrNull { it.id == activeRoute.friendId }
                if (friend == null) {
                    route = ZagerRoute.Friends
                } else {
                    ChatScreen(
                        currentUserId = user.id,
                        friend = friend,
                        friendIsTyping = friend.id in typingUsers,
                        friendTypingMode = typingModes[friend.id] ?: "typing",
                        connectionActive = wsConnected,
                        onTypingChanged = { typing ->
                            api.sendWsPayload(JSONObject().put("type", "typing").put("toUserId", friend.id).put("isTyping", typing).put("mode", "typing"))
                        },
                        onRecordingChanged = { rec ->
                            api.sendWsPayload(JSONObject().put("type", "typing").put("toUserId", friend.id).put("isTyping", rec).put("mode", "recording"))
                        },
                        messages = chatMessages,
                        chatFontSize = settings.chatFontSize,
                        uploadProgress = uploadProgress,
                        transferStatusText = transferStatusText,
                        resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                        onGalleryOpen = { url -> FileUtils.openExternalUrl(context, url) },
                        onBack = {
                            friends = friends.map { if (it.id == friend.id) it.copy(unreadCount = 0) else it }
                            route = ZagerRoute.Friends
                            refreshFriendsList()
                        },
                        initialDraft = prefs.loadDraft(user.id, friend.id),
                        chatPreferences = chatPreferencesByFriend[friend.id] ?: com.zager.app.data.ChatPreferences(),
                        onChatPreferencesChange = { selectedPreferences ->
                            chatPreferencesByFriend = chatPreferencesByFriend + (friend.id to selectedPreferences)
                            prefs.saveChatNotificationPreferences(user.id, friend.id, selectedPreferences.muted, selectedPreferences.hidePreview, selectedPreferences.notificationSound)
                            scope.launch {
                                api.updateChatPreferences(ZagerPreferences.DEFAULT_SERVER_URL, token, friend.id, selectedPreferences)
                                    .onSuccess {
                                        refreshFriendsList()
                                        api.getMessages(ZagerPreferences.DEFAULT_SERVER_URL, token, friend.id).onSuccess { loaded ->
                                            chatMessages = loaded
                                            prefs.saveCachedMessages(user.id, friend.id, loaded)
                                        }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không lưu được tùy chọn", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onPickWallpaperImage = { uri ->
                            pendingCropEdit = Triple(uri, com.zager.app.ui.screens.CropMode.WALLPAPER) { croppedUri ->
                                scope.launch {
                                    api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, croppedUri) { }
                                        .onSuccess { up ->
                                            val cur = chatPreferencesByFriend[friend.id] ?: com.zager.app.data.ChatPreferences()
                                            val next = cur.copy(wallpaper = "file:${up.fileId}")
                                            chatPreferencesByFriend = chatPreferencesByFriend + (friend.id to next)
                                            api.updateChatPreferences(ZagerPreferences.DEFAULT_SERVER_URL, token, friend.id, next)
                                            Toast.makeText(context, "Đã cập nhật hình nền chat!", Toast.LENGTH_SHORT).show()
                                        }
                                        .onFailure { Toast.makeText(context, it.message ?: "Không tải ảnh nền lên được", Toast.LENGTH_SHORT).show() }
                                }
                            }
                        },
                        onClearMessages = { clearDmMessages(friend) },
                        onBlockUser = {
                            scope.launch {
                                api.setBlocked(ZagerPreferences.DEFAULT_SERVER_URL, token, friend.id, true)
                                    .onSuccess { Toast.makeText(context, "Đã chặn ${friend.displayName}", Toast.LENGTH_SHORT).show(); route = ZagerRoute.Friends }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không thể chặn", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onDraftChange = { prefs.saveDraft(user.id, friend.id, it) },
                        onLoadOlder = {
                            val cursor = chatMessages.firstOrNull()?.timestamp ?: Long.MAX_VALUE
                            scope.launch {
                                api.getMessages(ZagerPreferences.DEFAULT_SERVER_URL, token, friend.id, before = cursor)
                                    .onSuccess { older ->
                                        val known = chatMessages.mapTo(mutableSetOf()) { it.id }
                                        chatMessages = (older.filterNot { it.id in known } + chatMessages).sortedBy { it.timestamp }
                                        prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                    }
                            }
                        },
                        onMessageAction = { message, action, value ->
                            scope.launch {
                                val payload = JSONObject()
                                if (action == "edit") payload.put("content", value.orEmpty())
                                if (action == "react" || action == "unreact") payload.put("emoji", value.orEmpty())
                                api.mutateMessage(ZagerPreferences.DEFAULT_SERVER_URL, token, message.id, action, payload)
                                    .onSuccess {
                                        chatMessages = chatMessages.map { current ->
                                            if (current.id != message.id) current else when (action) {
                                                "edit" -> current.copy(content = value.orEmpty(), editedAt = System.currentTimeMillis())
                                                "delete" -> current.copy(content = "Tin nhắn đã thu hồi", isDeleted = true)
                                                "react" -> current.copy(reactions = current.reactions.filterNot { it.userId == user.id } + MessageReaction(user.id, value.orEmpty()))
                                                "unreact" -> current.copy(reactions = current.reactions.filterNot { it.userId == user.id })
                                                "pin" -> current.copy(isPinned = true)
                                                "unpin" -> current.copy(isPinned = false)
                                                else -> current
                                            }
                                        }
                                        prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                    }.onFailure { Toast.makeText(context, it.message ?: "Không thể cập nhật tin nhắn", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onSendText = { text, replyToMessageId ->
                            scope.launch {
                                api.sendMessage(
                                    baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                    token = token,
                                    toUserId = friend.id,
                                    type = MessageType.TEXT,
                                    content = text,
                                    replyToMessageId = replyToMessageId
                                ).onSuccess { msg ->
                                    if (chatMessages.none { it.id == msg.id }) {
                                        chatMessages = chatMessages + msg
                                        prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                    }
                                    refreshFriendsList()
                                }.onFailure {
                                    val localId = "queued-${UUID.randomUUID()}"
                                    val item = OutboxItem(
                                        id = localId,
                                        ownerId = user.id,
                                        scope = "dm",
                                        targetId = friend.id,
                                        kind = "TEXT",
                                        msgType = MessageType.TEXT.name,
                                        body = text,
                                        replyToId = replyToMessageId,
                                        createdAt = System.currentTimeMillis()
                                    )
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        ZagerApp.localDb.enqueueOutbox(item)
                                    }
                                    val queued = ChatMessage(
                                        id = localId, fromUserId = user.id, toUserId = friend.id,
                                        type = MessageType.TEXT, content = text, timestamp = item.createdAt, status = "QUEUED",
                                        replyToMessageId = replyToMessageId
                                    )
                                    chatMessages = chatMessages + queued
                                    prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                    outboxWakeFlow.tryEmit(Unit)
                                    Toast.makeText(context, "Đã xếp tin vào hàng đợi; sẽ tự gửi khi có mạng", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onSendMedia = { type, uri ->
                            val doUpload: (Uri, String?) -> Unit = { finalUri, preThumbFileId ->
                                scope.launch {
                                    uploadProgress = 0.01f
                                    transferStatusText = "Đang tải lên..."
                                    val thumbId = preThumbFileId ?: if (type == MessageType.VIDEO) {
                                        val tf = FileUtils.createLocalVideoThumbnailFile(context, finalUri)
                                        if (tf != null) {
                                            val tRes = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, Uri.fromFile(tf)) {}
                                            tf.delete()
                                            tRes.getOrNull()?.fileId
                                        } else null
                                    } else null
                                    val uploaded = api.uploadFileChunked(
                                        context = context,
                                        baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                        token = token,
                                        uri = finalUri,
                                        onProgress = { p ->
                                            uploadProgress = p
                                            transferStatusText = "Đang tải lên (${(p * 100).toInt()}%)..."
                                        }
                                    )
                                    uploadProgress = null
                                    transferStatusText = null
                                    uploaded.onSuccess { fileRes ->
                                        api.sendMessage(
                                            baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                            token = token,
                                            toUserId = friend.id,
                                            type = type,
                                            content = fileRes.fileName,
                                            fileId = fileRes.fileId,
                                            thumbFileId = thumbId,
                                            fileName = fileRes.fileName,
                                            fileSizeBytes = fileRes.sizeBytes,
                                            mimeType = fileRes.mimeType
                                        ).onSuccess { msg ->
                                            if (chatMessages.none { it.id == msg.id }) {
                                                chatMessages = chatMessages + msg
                                                prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                            }
                                            refreshFriendsList()
                                        }.onFailure { enqueueOfflineMedia(friend.id, type, finalUri) }
                                    }.onFailure {
                                        enqueueOfflineMedia(friend.id, type, finalUri)
                                    }
                                }
                            }
                            when (type) {
                                MessageType.IMAGE -> pendingImageEdit = uri to { editedUri -> doUpload(editedUri, null) }
                                MessageType.VIDEO -> pendingVideoEdit = uri to { editedUri, bakedThumb, _ ->
                                    scope.launch {
                                        val preThumbId = if (bakedThumb != null) {
                                            val tr = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, Uri.fromFile(bakedThumb)) {}
                                            bakedThumb.delete()
                                            tr.getOrNull()?.fileId
                                        } else null
                                        doUpload(editedUri, preThumbId)
                                    }
                                }
                                else -> doUpload(uri, null)
                            }
                        },
                        onSendP2PFile = { uri ->
                            val meta = FileUtils.inspectUri(context, uri)
                            val tid = UUID.randomUUID().toString()
                            p2pAccepted = false
                            activeP2PSession = P2PTransferSession(
                                transferId = tid,
                                peerId = friend.id,
                                isSender = true,
                                fileUri = uri,
                                fileName = meta.displayName,
                                fileSizeBytes = meta.sizeBytes,
                                mimeType = meta.mimeType
                            )
                            uploadProgress = 0.01f
                            transferStatusText = "Đang chờ ${friend.displayName} chấp nhận nhận tệp P2P..."
                            api.sendWsPayload(
                                JSONObject().apply {
                                    put("type", "p2p_file_offer")
                                    put("toUserId", friend.id)
                                    put("transferId", tid)
                                    put("fileName", meta.displayName)
                                    put("fileSizeBytes", meta.sizeBytes)
                                    put("mimeType", meta.mimeType)
                                }
                            )
                        },
                        onStartCall = { isVideo ->
                            val newCallId = UUID.randomUUID().toString()
                            remoteSignals.resetReplayCache()
                            callConnected = false
                            api.sendWsPayload(
                                JSONObject().apply {
                                    put("type", "call_invite")
                                    put("toUserId", friend.id)
                                    put("callId", newCallId)
                                    put("isVideo", isVideo)
                                }
                            )
                            route = ZagerRoute.Call(
                                peerId = friend.id,
                                peerName = friend.displayName,
                                callId = newCallId,
                                isVideo = isVideo,
                                isCaller = true,
                                startedAt = System.currentTimeMillis()
                            )
                        },
                        allFriends = friends,
                        allGroups = groups,
                        stickers = stickers,
                        scheduledMessages = scheduledMessages,
                        onForwardMessage = { msg, targets ->
                            scope.launch {
                                api.forwardMessage(
                                    ZagerPreferences.DEFAULT_SERVER_URL, token, targets,
                                    msg.type, msg.content, msg.fileId, msg.fileName, msg.fileSizeBytes, msg.mimeType
                                ).onSuccess { cnt ->
                                    Toast.makeText(context, "Đã chuyển tiếp tới $cnt cuộc trò chuyện", Toast.LENGTH_SHORT).show()
                                    refreshFriendsList()
                                }.onFailure { Toast.makeText(context, it.message ?: "Không thể chuyển tiếp", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onSendSticker = { stk ->
                            scope.launch {
                                api.sendMessage(
                                    ZagerPreferences.DEFAULT_SERVER_URL, token, friend.id,
                                    type = MessageType.IMAGE, content = "[Sticker] ${stk.label}",
                                    fileId = stk.fileId, fileName = "sticker.png", fileSizeBytes = 0L, mimeType = "image/png"
                                ).onSuccess { sent ->
                                    if (chatMessages.none { it.id == sent.id }) {
                                        chatMessages = chatMessages + sent
                                        prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                    }
                                    refreshFriendsList()
                                }.onFailure { Toast.makeText(context, it.message ?: "Không gửi được sticker", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onAddSticker = { uri ->
                            scope.launch {
                                api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, uri) { }
                                    .onSuccess { up ->
                                        api.addSticker(ZagerPreferences.DEFAULT_SERVER_URL, token, up.fileId, "Sticker")
                                            .onSuccess { api.getStickers(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { stickers = it } }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không tạo được sticker", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onDeleteSticker = { stk ->
                            scope.launch {
                                api.deleteSticker(ZagerPreferences.DEFAULT_SERVER_URL, token, stk.id)
                                    .onSuccess { stickers = stickers.filterNot { it.id == stk.id } }
                            }
                        },
                        onScheduleMessage = { content, delayMins ->
                            scope.launch {
                                val sendAt = System.currentTimeMillis() + delayMins * 60_000L
                                api.createScheduledMessage(ZagerPreferences.DEFAULT_SERVER_URL, token, "dm", friend.id, content, sendAt)
                                    .onSuccess {
                                        Toast.makeText(context, "Đã hẹn gửi sau $delayMins phút", Toast.LENGTH_SHORT).show()
                                        api.getScheduledMessages(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { scheduledMessages = it }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không hẹn giờ được", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onCancelScheduled = { id ->
                            scope.launch {
                                api.cancelScheduledMessage(ZagerPreferences.DEFAULT_SERVER_URL, token, id)
                                    .onSuccess { scheduledMessages = scheduledMessages.filterNot { it.id == id } }
                            }
                        },
                        onOpenFriendProfile = { openUserProfile(friend.id, ZagerRoute.Chat(friend.id)) },
                        onUnfriend = { performUnfriend(friend.id, navigateBackToFriends = true) },
                        listenTogetherState = listenTogetherState,
                        listenPositionMs = listenPosMs,
                        listenDurationMs = listenDurMs,
                        listenVolume = listenVolume,
                        listenReactions = listenReactions,
                        onSearchYoutube = { q -> api.searchYoutubeMusic(ZagerPreferences.DEFAULT_SERVER_URL, token, q) },
                        onSearchMusic = { q -> api.searchMusic(ZagerPreferences.DEFAULT_SERVER_URL, token, q) },
                        onUploadListenAudio = { uri, title -> uploadListenAudioFile(uri, title) },
                        onListenVolumeChange = { v -> updateListenVolume(v) },
                        onListenTogetherAction = { action, track, posMs, extra ->
                            sendListenAction(friend.id, null, action, track, posMs, extra)
                        },
                        sleepTimerLabel = listenSleepLabel,
                        onFetchLyrics = { t -> api.fetchLyrics(ZagerPreferences.DEFAULT_SERVER_URL, token, t.title, t.artist, t.durationSec) },
                        onLoadPlaylists = { api.getPlaylists(ZagerPreferences.DEFAULT_SERVER_URL, token) },
                        onCreatePlaylist = { name, tracks -> api.createPlaylist(ZagerPreferences.DEFAULT_SERVER_URL, token, name, tracks) },
                        onAddToPlaylist = { pid, t -> api.addTrackToPlaylist(ZagerPreferences.DEFAULT_SERVER_URL, token, pid, t) },
                        onDeletePlaylist = { pid -> api.deletePlaylist(ZagerPreferences.DEFAULT_SERVER_URL, token, pid) },
                        onUpdatePlaylistTracks = { pid, name, tracks -> api.updatePlaylistTracks(ZagerPreferences.DEFAULT_SERVER_URL, token, pid, name, tracks) },
                        onLoadPlaylistIntoRoom = { tracks, replace -> com.zager.app.util.ListenTogetherService.sendLoadPlaylist(friend.id, null, tracks, replace) },
                        onSetSleepTimerMinutes = { mins -> com.zager.app.util.ListenTogetherService.setSleepTimerMinutes(mins) },
                        onSetSleepAfterTrack = { com.zager.app.util.ListenTogetherService.setSleepAfterTrack() },
                        onActivityAction = { act, action, extras ->
                            com.zager.app.util.ActivitySessionStore.sendAction(
                                api = api,
                                roomKey = com.zager.app.util.ActivitySessionStore.dmRoomKey(user.id, friend.id),
                                groupId = null,
                                friendId = friend.id,
                                activity = act,
                                action = action,
                                extras = extras
                            )
                        },
                        onLoadActivityState = {
                            com.zager.app.util.ActivitySessionStore.ensureRoomLoaded(
                                api = api,
                                baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                token = token,
                                roomKey = com.zager.app.util.ActivitySessionStore.dmRoomKey(user.id, friend.id)
                            )
                        },
                        onLoadActivityLeaderboard = {
                            api.getActivityLeaderboard(
                                ZagerPreferences.DEFAULT_SERVER_URL,
                                token,
                                com.zager.app.util.ActivitySessionStore.dmRoomKey(user.id, friend.id)
                            )
                        },
                        onExportWhiteboardUri = { uri ->
                            scope.launch {
                                uploadProgress = 0.01f
                                transferStatusText = "Đang gửi tranh vẽ..."
                                val up = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, uri) { p -> uploadProgress = p }
                                uploadProgress = null
                                transferStatusText = null
                                up.onSuccess { fr ->
                                    api.sendMessage(
                                        ZagerPreferences.DEFAULT_SERVER_URL, token, friend.id,
                                        type = MessageType.IMAGE, content = "Tranh vẽ chung",
                                        fileId = fr.fileId, fileName = fr.fileName,
                                        fileSizeBytes = fr.sizeBytes, mimeType = fr.mimeType
                                    ).onSuccess { msg ->
                                        if (chatMessages.none { it.id == msg.id }) {
                                            chatMessages = chatMessages + msg
                                            prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                        }
                                        refreshFriendsList()
                                    }
                                }.onFailure { Toast.makeText(context, "Không gửi được tranh vẽ", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onRetryMessage = { localId -> retryOutboxMessage(localId) }
                    )
                }
            }

            is ZagerRoute.Call -> {
                val peerAvatarUrl = friends.firstOrNull { it.id == activeRoute.peerId }
                    ?.avatarFileId?.takeIf { it.isNotBlank() }
                    ?.let { api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, it, token) }
                CallScreen(
                    peerName = activeRoute.peerName,
                    peerAvatarUrl = peerAvatarUrl,
                    callId = activeRoute.callId,
                    isVideo = activeRoute.isVideo,
                    isCaller = activeRoute.isCaller,
                    callConnected = callConnected,
                    isInPip = isInPip,
                    remoteSignals = remoteSignals,
                    onSendSignal = { signalJson ->
                        api.sendWsPayload(
                            JSONObject().apply {
                                put("type", "webrtc_signal")
                                put("toUserId", activeRoute.peerId)
                                put("callId", activeRoute.callId)
                                put("signal", JSONObject(signalJson))
                            }
                        )
                    },
                    onEndCall = { seconds ->
                        CallAudioHelper.stopAll()
                        NotificationHelper.cancelIncomingCallNotification(context, activeRoute.callId)
                        api.sendWsPayload(
                            JSONObject().apply {
                                put("type", "call_end")
                                put("toUserId", activeRoute.peerId)
                                put("callId", activeRoute.callId)
                            }
                        )
                        callConnected = false
                        val kind = if (activeRoute.isVideo) "Cuộc gọi video" else "Cuộc gọi thoại"
                        val summary = "$kind • ${String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)}"
                        scope.launch {
                            api.saveCallHistory(ZagerPreferences.DEFAULT_SERVER_URL, token, activeRoute.callId, activeRoute.peerId, activeRoute.isVideo, if (activeRoute.isCaller) "OUTGOING" else "INCOMING", if (seconds > 0) "COMPLETED" else "CANCELLED", seconds.toLong(), activeRoute.startedAt)
                            api.sendMessage(
                                baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                token = token,
                                toUserId = activeRoute.peerId,
                                type = MessageType.CALL,
                                content = summary
                            )
                            openChat(activeRoute.peerId)
                        }
                    }
                )
            }

            is ZagerRoute.Reminders -> {
                RemindersScreen(
                    notifications = notifications,
                    incomingRequests = incomingFriendRequests,
                    outgoingRequests = outgoingFriendRequests,
                    resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                    onRefreshNotifications = { refreshNotificationsAndRequests() },
                    onMarkAllNotificationsRead = {
                        scope.launch {
                            api.markNotificationsRead(ZagerPreferences.DEFAULT_SERVER_URL, token)
                            notifications = notifications.map { it.copy(isRead = true) }
                            unreadNotifCount = 0
                        }
                    },
                    onDeleteNotification = { id ->
                        scope.launch {
                            api.deleteNotification(ZagerPreferences.DEFAULT_SERVER_URL, token, id)
                            notifications = notifications.filterNot { it.id == id }
                            unreadNotifCount = notifications.count { !it.isRead }
                        }
                    },
                    onNotificationClick = { n ->
                        if (!n.isRead) {
                            scope.launch {
                                api.markNotificationsRead(ZagerPreferences.DEFAULT_SERVER_URL, token, listOf(n.id))
                                notifications = notifications.map { if (it.id == n.id) it.copy(isRead = true) else it }
                                unreadNotifCount = notifications.count { !it.isRead }
                            }
                        }
                        when (n.type) {
                            "NEW_POST", "POST_LIKE", "POST_COMMENT" -> route = ZagerRoute.Feed
                            "NOTE_REACTION" -> route = ZagerRoute.Friends
                            "FRIEND_REQUEST", "FRIEND_ACCEPTED" -> openUserProfile(n.actorId, ZagerRoute.Reminders)
                        }
                    },
                    onRespondFriendRequest = { reqId, accept ->
                        scope.launch {
                            api.respondFriendRequest(ZagerPreferences.DEFAULT_SERVER_URL, token, reqId, accept)
                                .onSuccess { addedFriend ->
                                    incomingFriendRequests = incomingFriendRequests.filterNot { it.id == reqId }
                                    if (addedFriend != null && friends.none { it.id == addedFriend.id }) {
                                        friends = listOf(addedFriend) + friends
                                    }
                                    Toast.makeText(
                                        context,
                                        if (accept) "Đã đồng ý kết bạn!" else "Đã từ chối lời mời",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    refreshNotificationsAndRequests()
                                }
                                .onFailure { Toast.makeText(context, it.message ?: "Không xử lý được lời mời", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onCancelFriendRequest = { reqId ->
                        scope.launch {
                            api.cancelFriendRequest(ZagerPreferences.DEFAULT_SERVER_URL, token, reqId)
                                .onSuccess {
                                    outgoingFriendRequests = outgoingFriendRequests.filterNot { it.id == reqId }
                                    Toast.makeText(context, "Đã hủy lời mời kết bạn", Toast.LENGTH_SHORT).show()
                                }
                        }
                    },
                    onBack = { route = ZagerRoute.Friends }
                )
            }

            is ZagerRoute.Settings -> {
                SettingsScreen(
                    currentUser = user,
                    settings = settings,
                    resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                    onChangeAvatar = { uri ->
                        pendingCropEdit = Triple(uri, com.zager.app.ui.screens.CropMode.AVATAR) { croppedUri ->
                            scope.launch {
                                api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, croppedUri) { }
                                    .onSuccess { uploaded ->
                                        api.updateMyAvatar(ZagerPreferences.DEFAULT_SERVER_URL, token, uploaded.fileId)
                                            .onSuccess { updatedUser ->
                                                currentUser = updatedUser
                                                refreshFriendsList()
                                                Toast.makeText(context, "Đã cập nhật ảnh đại diện", Toast.LENGTH_SHORT).show()
                                            }
                                            .onFailure { Toast.makeText(context, it.message ?: "Không lưu được ảnh đại diện", Toast.LENGTH_SHORT).show() }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không tải ảnh lên được", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    },
                    onRemoveAvatar = {
                        scope.launch {
                            api.updateMyAvatar(ZagerPreferences.DEFAULT_SERVER_URL, token, null)
                                .onSuccess { updatedUser ->
                                    currentUser = updatedUser
                                    refreshFriendsList()
                                    Toast.makeText(context, "Đã gỡ ảnh đại diện", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure { Toast.makeText(context, it.message ?: "Không gỡ được ảnh đại diện", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onBack = { route = ZagerRoute.Friends },
                    onToggleDarkMode = { prefs.setDarkMode(it) },
                    onSelectThemeMode = { prefs.setThemeMode(it) },
                    onOpenMyProfile = { openUserProfile(user.id, ZagerRoute.Settings) },
                    onSelectAccent = { prefs.setAccentPreset(it) },
                    onSelectChatFontSize = { prefs.setChatFontSize(it) },
                    onToggleNotifications = { enabled ->
                        prefs.setNotificationsEnabled(enabled)
                        if (enabled) {
                            syncFcmToken(token, force = true)
                            if (settings.keepBackgroundService) ZagerBackgroundService.start(context)
                        } else {
                            ZagerBackgroundService.stop(context)
                            val pushTok = prefs.getPushToken().orEmpty()
                            val deviceId = prefs.getOrCreateDevicePushId()
                            scope.launch { api.unregisterPushToken(ZagerPreferences.DEFAULT_SERVER_URL, token, pushTok, deviceId) }
                        }
                    },
                    onToggleKeepBackgroundService = { enabled ->
                        prefs.setKeepBackgroundService(enabled)
                        if (enabled && settings.notificationsEnabled) ZagerBackgroundService.start(context)
                        else ZagerBackgroundService.stop(context)
                    },
                    onLoadPushStatus = {
                        api.getPushStatus(ZagerPreferences.DEFAULT_SERVER_URL, token)
                    },
                    onSendTestPush = { delaySec ->
                        api.sendTestPush(ZagerPreferences.DEFAULT_SERVER_URL, token, delaySec)
                    },
                    searchable = privacySettings.searchable,
                    allowFriendAdd = privacySettings.allowFriendAdd,
                    onPrivacyChange = { searchable, allowAdd ->
                        privacySettings = com.zager.app.data.PrivacySettings(searchable, allowAdd)
                        scope.launch {
                            api.updatePrivacy(ZagerPreferences.DEFAULT_SERVER_URL, token, searchable, allowAdd)
                                .onFailure { Toast.makeText(context, it.message ?: "Không thể lưu riêng tư", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    appLockEnabled = prefs.isAppLockEnabled(),
                    onSetAppPin = { newPin ->
                        prefs.setAppPin(newPin)
                        pinLocked = newPin.isNotBlank()
                        Toast.makeText(context, if (newPin.isBlank()) "Đã tắt khóa PIN" else "Đã bật khóa PIN", Toast.LENGTH_SHORT).show()
                    },
                    onVerifyAppPin = { candidate -> prefs.verifyAppPin(candidate) },
                    hasChatLockPin = prefs.hasChatLockPin(),
                    onVerifyChatLockPin = { candidate -> prefs.verifyChatLockPin(candidate) },
                    onChangeChatLockPin = { newPin ->
                        prefs.setChatLockPin(newPin)
                        Toast.makeText(context, "Đã đổi mã PIN khóa đoạn chat", Toast.LENGTH_SHORT).show()
                    },
                    onBackupExport = { uri ->
                        scope.launch {
                            api.exportBackup(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { json ->
                                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } ?: error("Không mở được tệp") }
                                    .onSuccess { Toast.makeText(context, "Đã lưu bản sao lưu", Toast.LENGTH_SHORT).show() }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không ghi được tệp", Toast.LENGTH_SHORT).show() }
                            }.onFailure { Toast.makeText(context, it.message ?: "Không thể tạo bản sao lưu", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onBackupImport = { uri ->
                        scope.launch {
                            val content = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Không đọc được tệp") }
                            content.onSuccess { json ->
                                api.importBackup(ZagerPreferences.DEFAULT_SERVER_URL, token, json).onSuccess { count ->
                                    refreshFriendsList()
                                    Toast.makeText(context, "Đã nhập $count tin nhắn", Toast.LENGTH_LONG).show()
                                }.onFailure { Toast.makeText(context, it.message ?: "Không thể khôi phục", Toast.LENGTH_SHORT).show() }
                            }.onFailure { Toast.makeText(context, it.message ?: "Không thể đọc bản sao lưu", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    storedFiles = storedFiles,
                    onRefreshStoredFiles = {
                        scope.launch { api.getStoredFiles(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { storedFiles = it } }
                    },
                    onDeleteStoredFile = { file ->
                        scope.launch {
                            api.deleteStoredFile(ZagerPreferences.DEFAULT_SERVER_URL, token, file.id).onSuccess {
                                storedFiles = storedFiles.filterNot { it.id == file.id }
                                Toast.makeText(context, "Đã xóa ${file.fileName}", Toast.LENGTH_SHORT).show()
                            }.onFailure { Toast.makeText(context, it.message ?: "Không xóa được tệp", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    devices = deviceSessions,
                    onRefreshDevices = {
                        scope.launch { api.getDevices(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { deviceSessions = it } }
                    },
                    onRevokeDevice = { device ->
                        scope.launch {
                            api.revokeDevice(ZagerPreferences.DEFAULT_SERVER_URL, token, device.id).onSuccess { current ->
                                if (current) {
                                    val prevTok = authToken
                                    val prevPush = prefs.getPushToken().orEmpty()
                                    val deviceId = prefs.getOrCreateDevicePushId()
                                    if (prevTok != null) {
                                        scope.launch { api.unregisterPushToken(ZagerPreferences.DEFAULT_SERVER_URL, prevTok, prevPush, deviceId) }
                                    }
                                    prefs.savePushToken("")
                                    runCatching { FirebaseMessaging.getInstance().deleteToken() }
                                    api.disconnectWebSocket()
                                    ZagerBackgroundService.stop(context)
                                    prefs.clearAuthToken()
                                    authToken = null
                                    currentUser = null
                                    friends = emptyList()
                                    groups = emptyList()
                                    route = ZagerRoute.Friends
                                } else deviceSessions = deviceSessions.filterNot { it.id == device.id }
                            }.onFailure { Toast.makeText(context, it.message ?: "Không thể gỡ thiết bị", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    blockedUsers = blockedUsers,
                    onRefreshBlockedUsers = {
                        scope.launch { api.getBlockedUsers(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { blockedUsers = it } }
                    },
                    onUnblockUser = { blocked ->
                        scope.launch {
                            api.setBlocked(ZagerPreferences.DEFAULT_SERVER_URL, token, blocked.id, false).onSuccess {
                                blockedUsers = blockedUsers.filterNot { it.id == blocked.id }
                            }.onFailure { Toast.makeText(context, it.message ?: "Không thể bỏ chặn", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onApproveQrLogin = { code ->
                        api.approveQrLogin(ZagerPreferences.DEFAULT_SERVER_URL, token, code)
                    },
                    currentVersionName = currentVersionName,
                    currentVersionCode = currentVersionCode,
                    serverConfig = serverConfig,
                    onCheckForUpdate = {
                        scope.launch { refreshServerConfig(manual = true) }
                    },
                    onOpenUpdateDialog = {
                        forceShowUpdateDialog = true
                    },
                    onLogout = {
                        val prevTok = authToken
                        val prevPush = prefs.getPushToken().orEmpty()
                        val deviceId = prefs.getOrCreateDevicePushId()
                        if (prevTok != null) {
                            scope.launch { api.unregisterPushToken(ZagerPreferences.DEFAULT_SERVER_URL, prevTok, prevPush, deviceId) }
                        }
                        prefs.savePushToken("")
                        runCatching { FirebaseMessaging.getInstance().deleteToken() }
                        ZagerBackgroundService.stop(context)
                        api.disconnectWebSocket()
                        prefs.clearAuthToken()
                        authToken = null
                        currentUser = null
                        friends = emptyList()
                        chatMessages = emptyList()
                        route = ZagerRoute.Friends
                    }
                )
            }

            is ZagerRoute.Profile -> {
                ProfileWallScreen(
                    currentUserId = user.id,
                    profile = activeProfileWall,
                    isLoading = profileLoading,
                    resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                    onBack = { route = profileParentRoute },
                    onChangeAvatar = { uri ->
                        pendingCropEdit = Triple(uri, com.zager.app.ui.screens.CropMode.AVATAR) { croppedUri ->
                            scope.launch {
                                api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, croppedUri) { }
                                    .onSuccess { up ->
                                        api.updateMyAvatar(ZagerPreferences.DEFAULT_SERVER_URL, token, up.fileId)
                                            .onSuccess { updatedUser ->
                                                currentUser = updatedUser
                                                api.getUserProfile(ZagerPreferences.DEFAULT_SERVER_URL, token, activeRoute.userId).onSuccess { activeProfileWall = it }
                                                refreshFriendsList()
                                                Toast.makeText(context, "Đã cập nhật ảnh đại diện", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không tải ảnh lên được", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    },
                    onChangeCover = { uri ->
                        pendingCropEdit = Triple(uri, com.zager.app.ui.screens.CropMode.COVER) { croppedUri ->
                            scope.launch {
                                api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, croppedUri) { }
                                    .onSuccess { up ->
                                        api.updateMyProfile(ZagerPreferences.DEFAULT_SERVER_URL, token, coverFileId = up.fileId)
                                            .onSuccess { activeProfileWall = it; Toast.makeText(context, "Đã cập nhật ảnh bìa", Toast.LENGTH_SHORT).show() }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không tải ảnh bìa lên được", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    },
                    onUpdateBio = { bio ->
                        scope.launch {
                            api.updateMyProfile(ZagerPreferences.DEFAULT_SERVER_URL, token, bio = bio)
                                .onSuccess { activeProfileWall = it; Toast.makeText(context, "Đã lưu tiểu sử", Toast.LENGTH_SHORT).show() }
                                .onFailure { Toast.makeText(context, it.message ?: "Không lưu được tiểu sử", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onCreatePost = { mediaType, uri, caption ->
                        val doPost: (Uri, String?, String) -> Unit = { finalUri, preThumb, finalCaption ->
                            scope.launch {
                                Toast.makeText(context, "Đang đăng lên Trang chủ...", Toast.LENGTH_SHORT).show()
                                val thumbId = preThumb ?: if (mediaType == "VIDEO") {
                                    val tf = FileUtils.createLocalVideoThumbnailFile(context, finalUri)
                                    if (tf != null) {
                                        val tRes = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, Uri.fromFile(tf)) {}
                                        tf.delete()
                                        tRes.getOrNull()?.fileId
                                    } else null
                                } else null
                                api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, finalUri) { }
                                    .onSuccess { up ->
                                        api.createProfilePost(ZagerPreferences.DEFAULT_SERVER_URL, token, mediaType, up.fileId, finalCaption, thumbFileId = thumbId)
                                            .onSuccess { activeProfileWall = it; Toast.makeText(context, "Đã đăng bài thành công!", Toast.LENGTH_SHORT).show() }
                                            .onFailure { Toast.makeText(context, it.message ?: "Không đăng được bài", Toast.LENGTH_SHORT).show() }
                                    }
                                    .onFailure { Toast.makeText(context, it.message ?: "Không tải tệp lên được", Toast.LENGTH_SHORT).show() }
                            }
                        }
                        if (mediaType == "IMAGE") {
                            pendingImageEdit = uri to { editedUri -> doPost(editedUri, null, caption) }
                        } else {
                            pendingVideoEdit = uri to { editedUri, bakedThumb, overlayText ->
                                scope.launch {
                                    val preThumbId = if (bakedThumb != null) {
                                        val tr = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, Uri.fromFile(bakedThumb)) {}
                                        bakedThumb.delete()
                                        tr.getOrNull()?.fileId
                                    } else null
                                    val finalCap = caption.ifBlank { overlayText }
                                    doPost(editedUri, preThumbId, finalCap)
                                }
                            }
                        }
                    },
                    onDeletePost = { postId ->
                        scope.launch {
                            api.deleteProfilePost(ZagerPreferences.DEFAULT_SERVER_URL, token, postId)
                                .onSuccess {
                                    activeProfileWall = activeProfileWall?.let { w ->
                                        val nextPosts = w.posts.filterNot { it.id == postId }
                                        w.copy(posts = nextPosts, postCount = nextPosts.size)
                                    }
                                    Toast.makeText(context, "Đã xóa bài đăng", Toast.LENGTH_SHORT).show()
                                }
                        }
                    },
                    onToggleLike = { postId ->
                        scope.launch {
                            api.toggleProfilePostLike(ZagerPreferences.DEFAULT_SERVER_URL, token, postId)
                                .onSuccess { (cnt, liked) ->
                                    activeProfileWall = activeProfileWall?.let { w ->
                                        w.copy(posts = w.posts.map { p -> if (p.id == postId) p.copy(likeCount = cnt, likedByMe = liked) else p })
                                    }
                                }
                        }
                    },
                    onAddComment = { postId, content ->
                        scope.launch {
                            api.addProfilePostComment(ZagerPreferences.DEFAULT_SERVER_URL, token, postId, content)
                                .onSuccess { cmt ->
                                    activeProfileWall = activeProfileWall?.let { w ->
                                        w.copy(posts = w.posts.map { p -> if (p.id == postId) p.copy(comments = p.comments + cmt) else p })
                                    }
                                }
                        }
                    },
                    onDeleteComment = { postId, commentId ->
                        scope.launch {
                            api.deleteProfilePostComment(ZagerPreferences.DEFAULT_SERVER_URL, token, postId, commentId)
                                .onSuccess {
                                    activeProfileWall = activeProfileWall?.let { w ->
                                        w.copy(posts = w.posts.map { p -> if (p.id == postId) p.copy(comments = p.comments.filterNot { it.id == commentId }) else p })
                                    }
                                    Toast.makeText(context, "Đã xóa bình luận", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure { Toast.makeText(context, it.message ?: "Không xóa được bình luận", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onOpenChat = { uid -> openChat(uid) },
                    onAddFriend = { uname ->
                        scope.launch {
                            api.addFriend(ZagerPreferences.DEFAULT_SERVER_URL, token, uname)
                                .onSuccess { r ->
                                    val msg = r.message.ifBlank {
                                        if (r.status == "PENDING") "Đã gửi lời mời kết bạn, đang chờ đồng ý!" else "Đã kết bạn!"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    if (r.status == "FRIENDS") refreshFriendsList() else refreshNotificationsAndRequests()
                                    api.getUserProfile(ZagerPreferences.DEFAULT_SERVER_URL, token, activeRoute.userId).onSuccess { activeProfileWall = it }
                                }
                                .onFailure { Toast.makeText(context, it.message ?: "Không thể kết bạn", Toast.LENGTH_SHORT).show() }
                        }
                    },
                    onUnfriend = { uid -> performUnfriend(uid) },
                    onRefresh = {
                        profileLoading = true
                        scope.launch {
                            api.getUserProfile(ZagerPreferences.DEFAULT_SERVER_URL, token, activeRoute.userId)
                                .onSuccess { activeProfileWall = it }
                            profileLoading = false
                        }
                    }
                )
            }

            is ZagerRoute.Feed -> {
                com.zager.app.ui.screens.FeedScreen(
                    currentUserId = user.id,
                    posts = feedPosts,
                    isLoading = feedLoading,
                    resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                    onBack = { route = ZagerRoute.Friends },
                    onRefresh = {
                        feedLoading = true
                        scope.launch {
                            api.getFeed(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { feedPosts = it }
                            feedLoading = false
                        }
                    },
                    onOpenProfile = { uid ->
                        profileParentRoute = ZagerRoute.Feed
                        route = ZagerRoute.Profile(uid)
                        profileLoading = true
                        scope.launch {
                            api.getUserProfile(ZagerPreferences.DEFAULT_SERVER_URL, token, uid).onSuccess { activeProfileWall = it }
                            profileLoading = false
                        }
                    },
                    onToggleLike = { postId ->
                        scope.launch {
                            api.toggleProfilePostLike(ZagerPreferences.DEFAULT_SERVER_URL, token, postId)
                                .onSuccess { (cnt, liked) ->
                                    feedPosts = feedPosts.map { p -> if (p.id == postId) p.copy(likeCount = cnt, likedByMe = liked) else p }
                                }
                        }
                    },
                    onAddComment = { postId, content ->
                        scope.launch {
                            api.addProfilePostComment(ZagerPreferences.DEFAULT_SERVER_URL, token, postId, content)
                                .onSuccess { cmt ->
                                    feedPosts = feedPosts.map { p -> if (p.id == postId) p.copy(comments = p.comments + cmt) else p }
                                }
                        }
                    },
                    onDeletePost = { postId ->
                        scope.launch {
                            api.deleteProfilePost(ZagerPreferences.DEFAULT_SERVER_URL, token, postId).onSuccess {
                                feedPosts = feedPosts.filterNot { it.id == postId }
                                Toast.makeText(context, "Đã xóa bài đăng", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    onDeleteComment = { postId, commentId ->
                        scope.launch {
                            api.deleteProfilePostComment(ZagerPreferences.DEFAULT_SERVER_URL, token, postId, commentId)
                                .onSuccess {
                                    feedPosts = feedPosts.map { p -> if (p.id == postId) p.copy(comments = p.comments.filterNot { it.id == commentId }) else p }
                                    Toast.makeText(context, "Đã xóa bình luận", Toast.LENGTH_SHORT).show()
                                }
                                .onFailure { Toast.makeText(context, it.message ?: "Không xóa được bình luận", Toast.LENGTH_SHORT).show() }
                        }
                    }
                )
            }
        }
        }

        if (currentHomeTab != null && !isInBubble && !isInPip && !imeOpen) {
            com.zager.app.ui.screens.ZagerFloatingBottomBar(
                selectedTab = currentHomeTab,
                unreadInboxCount = friends.sumOf { it.unreadCount },
                missedCallCount = callHistory.count {
                    it.direction.equals("INCOMING", ignoreCase = true) &&
                        !it.outcome.equals("COMPLETED", ignoreCase = true)
                },
                onSelectTab = { tab ->
                    when (tab) {
                        com.zager.app.ui.screens.ZagerHomeTab.INBOX -> route = ZagerRoute.Friends
                        com.zager.app.ui.screens.ZagerHomeTab.FEED -> {
                            route = ZagerRoute.Feed
                            if (feedPosts.isEmpty()) {
                                feedLoading = true
                                scope.launch {
                                    api.getFeed(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { feedPosts = it }
                                    feedLoading = false
                                }
                            }
                        }
                        com.zager.app.ui.screens.ZagerHomeTab.CALLS -> {
                            route = ZagerRoute.CallHistory
                            scope.launch {
                                api.getCallHistory(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { callHistory = it }
                            }
                        }
                        com.zager.app.ui.screens.ZagerHomeTab.PROFILE -> {
                            route = ZagerRoute.Settings
                            scope.launch {
                                api.getPrivacy(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { privacySettings = it }
                            }
                        }
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
        }

        val activeLt = listenTogetherState
        val showYtHost = activeLt != null && activeLt.joined &&
            activeLt.currentTrack.sourceType == "youtube" && listenWebView != null
        if (showYtHost || listenReactions.isNotEmpty()) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (showYtHost) {
                    val lt = activeLt!!
                    com.zager.app.ui.screens.YouTubeMvHost(
                        webView = listenWebView,
                        showMv = lt.showMv,
                        modifier = if (lt.showMv) {
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 190.dp, end = 10.dp)
                        } else {
                            Modifier.align(Alignment.TopStart)
                        }
                    )
                }
                if (listenReactions.isNotEmpty()) {
                    com.zager.app.ui.screens.FloatingListenReactions(
                        reactions = listenReactions,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(bottom = 86.dp, end = 12.dp)
                    )
                }
            }
        }

        // Crop / Zoom Confirm Dialog for Avatar (1:1 circle), Cover (16:9), Wallpaper (9:16)
        pendingCropEdit?.let { (srcUri, cropMode, onCropped) ->
            com.zager.app.ui.screens.ImageCropConfirmDialog(
                sourceUri = srcUri,
                mode = cropMode,
                onConfirm = { outUri ->
                    pendingCropEdit = null
                    onCropped(outUri)
                },
                onDismiss = { pendingCropEdit = null }
            )
        }

        // Image Editor Dialog (crop, rotate, filter, draw, text, emoji)
        pendingImageEdit?.let { (srcUri, onEdited) ->
            com.zager.app.ui.screens.ImageEditorDialog(
                sourceUri = srcUri,
                onDone = { outUri ->
                    pendingImageEdit = null
                    onEdited(outUri)
                },
                onSkip = {
                    pendingImageEdit = null
                    onEdited(srcUri)
                },
                onDismiss = { pendingImageEdit = null }
            )
        }

        // Video Editor Dialog (trim, mute, filter preview, text baked into 0ms thumbnail)
        pendingVideoEdit?.let { (srcUri, onEdited) ->
            fun finishVideoEdit(chosenUri: Uri, bakedThumb: java.io.File?, overlayText: String) {
                scope.launch {
                    val needsAvc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.zager.app.util.VideoCompressor.needsH264Transcode(context, chosenUri)
                    }
                    val finalUri = if (needsAvc) {
                        Toast.makeText(context, "Đang chuyển video H.265/HEVC sang H.264 để xem được trên Web PC...", Toast.LENGTH_LONG).show()
                        val converted = com.zager.app.util.VideoCompressor.compressTo720p(context, chosenUri, forceH264 = true)
                        if (converted != null) Uri.fromFile(converted) else chosenUri
                    } else chosenUri
                    onEdited(finalUri, bakedThumb, overlayText)
                }
            }
            com.zager.app.ui.screens.VideoEditorDialog(
                sourceUri = srcUri,
                onDone = { outUri, bakedThumb, overlayText ->
                    pendingVideoEdit = null
                    finishVideoEdit(outUri, bakedThumb, overlayText)
                },
                onSkip = {
                    pendingVideoEdit = null
                    finishVideoEdit(srcUri, null, "")
                },
                onDismiss = { pendingVideoEdit = null }
            )
        }

        // Chat Lock PIN overlays
        pendingUnlockTarget?.let { (label, onUnlocked) ->
            ChatLockPinDialog(
                title = "🔒 Mở khóa $label",
                isSettingNew = false,
                verifyPin = { candidate -> prefs.verifyChatLockPin(candidate) },
                allowBiometric = true,
                onSuccess = {
                    pendingUnlockTarget = null
                    onUnlocked()
                },
                onDismiss = { pendingUnlockTarget = null }
            )
        }
        settingNewChatPinFor?.let { chatKey ->
            ChatLockPinDialog(
                title = "🔒 Đặt mã PIN khóa đoạn chat",
                expectedPin = "",
                isSettingNew = true,
                onSuccess = { newPin ->
                    prefs.setChatLockPin(newPin)
                    prefs.toggleChatLocked(chatKey)
                    lockedChatKeys = prefs.getLockedChatKeys()
                    authToken?.let { tok ->
                        scope.launch { api.syncChatLockedFlag(ZagerPreferences.DEFAULT_SERVER_URL, tok, chatKey, true) }
                    }
                    settingNewChatPinFor = null
                    Toast.makeText(context, "Đã đặt PIN và khóa đoạn chat", Toast.LENGTH_SHORT).show()
                },
                onDismiss = { settingNewChatPinFor = null }
            )
        }

        // Incoming Call Dialog
        val offer = incomingCall
        if (offer != null) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text(if (offer.isVideo) "Cuộc gọi video đến" else "Cuộc gọi thoại đến") },
                text = { Text("${offer.fromDisplayName} đang gọi cho bạn trên Zager.") },
                confirmButton = {
                    Button(
                        onClick = {
                            CallAudioHelper.stopAll()
                            NotificationHelper.cancelIncomingCallNotification(context, offer.callId)
                            incomingCall = null
                            remoteSignals.resetReplayCache()
                            callConnected = true
                            api.sendWsPayload(
                                JSONObject().apply {
                                    put("type", "call_accept")
                                    put("toUserId", offer.fromUserId)
                                    put("callId", offer.callId)
                                }
                            )
                            route = ZagerRoute.Call(
                                peerId = offer.fromUserId,
                                peerName = offer.fromDisplayName,
                                callId = offer.callId,
                                isVideo = offer.isVideo,
                                isCaller = false,
                                startedAt = System.currentTimeMillis()
                            )
                        }
                    ) { Text("Nghe máy") }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            CallAudioHelper.stopAll()
                            NotificationHelper.cancelIncomingCallNotification(context, offer.callId)
                            incomingCall = null
                            scope.launch {
                                api.saveCallHistory(
                                    ZagerPreferences.DEFAULT_SERVER_URL,
                                    token,
                                    offer.callId,
                                    offer.fromUserId,
                                    offer.isVideo,
                                    "INCOMING",
                                    "REJECTED",
                                    0,
                                    System.currentTimeMillis()
                                )
                            }
                            api.sendWsPayload(
                                JSONObject().apply {
                                    put("type", "call_reject")
                                    put("toUserId", offer.fromUserId)
                                    put("callId", offer.callId)
                                }
                            )
                        }
                    ) { Text("Từ chối") }
                }
            )
        }

        // Incoming P2P Unlimited File Dialog
        val p2pOffer = incomingP2POffer
        if (p2pOffer != null) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Nhận tệp P2P không giới hạn") },
                text = {
                    Text("${p2pOffer.fromDisplayName} muốn gửi trực tiếp tệp \"${p2pOffer.fileName}\" (${FileUtils.formatFileSize(p2pOffer.fileSizeBytes)}).")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            incomingP2POffer = null
                            p2pAccepted = true
                            activeP2PSession = P2PTransferSession(
                                transferId = p2pOffer.transferId,
                                peerId = p2pOffer.fromUserId,
                                isSender = false,
                                fileName = p2pOffer.fileName,
                                fileSizeBytes = p2pOffer.fileSizeBytes,
                                mimeType = p2pOffer.mimeType
                            )
                            api.sendWsPayload(
                                JSONObject().apply {
                                    put("type", "p2p_file_accept")
                                    put("toUserId", p2pOffer.fromUserId)
                                    put("transferId", p2pOffer.transferId)
                                }
                            )
                        }
                    ) { Text("Nhận & Lưu") }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            incomingP2POffer = null
                            api.sendWsPayload(
                                JSONObject().apply {
                                    put("type", "p2p_file_reject")
                                    put("toUserId", p2pOffer.fromUserId)
                                    put("transferId", p2pOffer.transferId)
                                }
                            )
                        }
                    ) { Text("Từ chối") }
                }
            )
        }

        ServerStatusDialogs(
            serverConfig = serverConfig,
            activeBroadcast = activeBroadcast,
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName,
            dismissedUpdateVersion = dismissedUpdateVersion,
            forceShowUpdate = forceShowUpdateDialog,
            dismissedMaintenance = dismissedMaintenance,
            onDismissBroadcast = { activeBroadcast = null },
            onDismissUpdate = { ver ->
                dismissedUpdateVersion = ver
                prefs.setDismissedUpdateVersion(ver)
                forceShowUpdateDialog = false
            },
            onCloseForcedUpdateDialog = { forceShowUpdateDialog = false },
            onDismissMaintenance = { dismissedMaintenance = true },
            onOpenUpdateUrl = { url -> FileUtils.openExternalUrl(context, url) }
        )
    }
}

@Composable
private fun ServerStatusDialogs(
    serverConfig: ServerAppConfig?,
    activeBroadcast: SystemBroadcast?,
    currentVersionCode: Int,
    currentVersionName: String = "",
    dismissedUpdateVersion: Int,
    forceShowUpdate: Boolean = false,
    dismissedMaintenance: Boolean,
    onDismissBroadcast: () -> Unit,
    onDismissUpdate: (Int) -> Unit,
    onCloseForcedUpdateDialog: () -> Unit = {},
    onDismissMaintenance: () -> Unit,
    onOpenUpdateUrl: (String) -> Unit
) {
    val cfg = serverConfig
    val targetVersionCode = cfg?.let { maxOf(it.minVersionCode, it.latestVersionCode) } ?: 0
    val hasUpdate = cfg != null && targetVersionCode > currentVersionCode
    val isMandatory = cfg != null && cfg.forceUpdate && cfg.minVersionCode > currentVersionCode
    val shouldShowUpdate = hasUpdate && (isMandatory || dismissedUpdateVersion < targetVersionCode || forceShowUpdate)
    if (shouldShowUpdate && cfg != null) {
        val ctx = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()
        var isDownloading by remember(cfg.updateUrl, targetVersionCode) { mutableStateOf(false) }
        var downloadProgress by remember(cfg.updateUrl, targetVersionCode) { mutableFloatStateOf(0f) }
        var downloadedBytes by remember(cfg.updateUrl, targetVersionCode) { mutableLongStateOf(0L) }
        var totalBytes by remember(cfg.updateUrl, targetVersionCode) { mutableLongStateOf(-1L) }
        var downloadFailed by remember(cfg.updateUrl, targetVersionCode) { mutableStateOf(false) }
        var updateStatus by remember(cfg.updateUrl, targetVersionCode) { mutableStateOf<String?>(null) }
        var cachedApk by remember(cfg.updateUrl, targetVersionCode, cfg.updateSha256) { mutableStateOf<java.io.File?>(null) }
        var hasInstallPermission by remember { mutableStateOf(FileUtils.canRequestPackageInstalls(ctx)) }
        var awaitingPermission by remember { mutableStateOf(false) }

        LaunchedEffect(cfg.updateUrl, targetVersionCode, cfg.updateSha256) {
            cachedApk = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                FileUtils.getCachedValidUpdateApk(ctx, targetVersionCode, cfg.updateSha256)
            }
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    val granted = FileUtils.canRequestPackageInstalls(ctx)
                    hasInstallPermission = granted
                    if (awaitingPermission && granted) {
                        awaitingPermission = false
                        updateStatus = "Đã cấp quyền cài đặt — bấm nút bên dưới để tiếp tục."
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val launchInstall: (java.io.File) -> Unit = { apkFile ->
            if (!FileUtils.canRequestPackageInstalls(ctx)) {
                awaitingPermission = true
                updateStatus = "Vui lòng bật quyền 'Cài đặt ứng dụng không rõ nguồn gốc' cho Zager."
                FileUtils.openUnknownAppSourcesSettings(ctx)
            } else {
                updateStatus = "Đang mở trình cài đặt..."
                if (!FileUtils.installApk(ctx, apkFile)) {
                    updateStatus = "Không mở được trình cài đặt. Bạn có thể bấm 'Mở trình duyệt'."
                }
            }
        }

        val startDirectUpdate: () -> Unit = {
            if (!FileUtils.canRequestPackageInstalls(ctx)) {
                awaitingPermission = true
                hasInstallPermission = false
                updateStatus = "Vui lòng bật quyền 'Cài đặt ứng dụng không rõ nguồn gốc' cho Zager rồi quay lại."
                FileUtils.openUnknownAppSourcesSettings(ctx)
            } else if (!isDownloading) {
                isDownloading = true
                downloadFailed = false
                downloadProgress = 0f
                downloadedBytes = 0L
                totalBytes = -1L
                updateStatus = "Đang tải bản cập nhật..."
                scope.launch {
                    val res = FileUtils.downloadApkToCacheWithProgress(
                        context = ctx,
                        url = cfg.updateUrl,
                        expectedSha256 = cfg.updateSha256,
                        minVersionCode = targetVersionCode,
                        appVersionName = currentVersionName
                    ) { p, copied, total ->
                        downloadProgress = p
                        downloadedBytes = copied
                        totalBytes = total
                    }
                    isDownloading = false
                    res.onSuccess { apkFile ->
                        cachedApk = apkFile
                        downloadFailed = false
                        launchInstall(apkFile)
                    }.onFailure { err ->
                        cachedApk = null
                        downloadFailed = true
                        updateStatus = when (err.message) {
                            "NOT_APK" -> "Link tải không trả về tệp .apk trực tiếp."
                            "CHECKSUM_MISMATCH" -> "Tệp tải về sai mã kiểm tra SHA-256. Vui lòng thử lại."
                            "INVALID_APK" -> "Gói APK tải về không hợp lệ hoặc sai phiên bản."
                            else -> "Tải bản cập nhật thất bại (${err.message ?: "lỗi mạng"}). Bạn có thể thử lại hoặc mở trình duyệt."
                        }
                    }
                }
            }
        }

        val targetLabel = cfg.latestVersionName.takeIf { it.isNotBlank() }?.let { "v$it" } ?: "build $targetVersionCode"
        val dialogContent: @Composable () -> Unit = {
            androidx.compose.foundation.layout.Column(
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    cfg.updateMessage.ifBlank {
                        if (isMandatory) {
                            "Phiên bản hiện tại đã cũ. Vui lòng cập nhật lên $targetLabel để tiếp tục sử dụng."
                        } else {
                            "Đã có phiên bản mới ($targetLabel). Bạn có muốn cập nhật ngay không?"
                        }
                    }
                )
                if (isDownloading) {
                    if (downloadProgress >= 0f && totalBytes > 0L) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Đang tải: ${FileUtils.formatFileSize(downloadedBytes)} / ${FileUtils.formatFileSize(totalBytes)} (${(downloadProgress * 100).toInt()}%)",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                        )
                    } else {
                        androidx.compose.material3.LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Đang tải: ${FileUtils.formatFileSize(downloadedBytes)}",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (!updateStatus.isNullOrBlank() && !isDownloading) {
                    Text(
                        text = updateStatus!!,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = if (downloadFailed) androidx.compose.material3.MaterialTheme.colorScheme.error
                        else androidx.compose.material3.MaterialTheme.colorScheme.primary
                    )
                }
                if (!isDownloading && cachedApk != null) {
                    Text(
                        text = if (hasInstallPermission) "Đã tải sẵn tệp cập nhật (${FileUtils.formatFileSize(cachedApk!!.length())})."
                        else "Đã tải sẵn tệp cập nhật. Cần cấp quyền cài nguồn ngoài để cài đặt.",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!isDownloading && cfg.updateUrl.isNotBlank() && (downloadFailed || cachedApk != null)) {
                    TextButton(onClick = { onOpenUpdateUrl(cfg.updateUrl) }) {
                        Text("Mở bằng trình duyệt")
                    }
                }
            }
        }

        val confirmLabel = when {
            isDownloading -> "Đang tải..."
            cachedApk != null -> "Cài đặt ngay"
            downloadFailed -> "Thử lại"
            else -> "Cập nhật ngay"
        }
        val onConfirmClick: () -> Unit = {
            val ready = cachedApk
            if (ready != null) launchInstall(ready) else startDirectUpdate()
        }

        if (isMandatory) {
            AlertDialog(
                onDismissRequest = {},
                properties = androidx.compose.ui.window.DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false
                ),
                title = { Text("Bắt buộc cập nhật Zager") },
                text = dialogContent,
                confirmButton = {
                    if (cfg.updateUrl.isNotBlank() || cachedApk != null) {
                        Button(enabled = !isDownloading, onClick = onConfirmClick) {
                            Text(confirmLabel)
                        }
                    } else {
                        Button(onClick = { (ctx as? android.app.Activity)?.finishAffinity() }) { Text("Thoát app") }
                    }
                },
                dismissButton = {
                    if ((cfg.updateUrl.isNotBlank() || cachedApk != null) && !isDownloading) {
                        TextButton(onClick = { (ctx as? android.app.Activity)?.finishAffinity() }) { Text("Thoát app") }
                    }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = {
                    if (!isDownloading) {
                        onCloseForcedUpdateDialog()
                        onDismissUpdate(targetVersionCode)
                    }
                },
                title = { Text("Cập nhật Zager mới") },
                text = dialogContent,
                confirmButton = {
                    if (cfg.updateUrl.isNotBlank() || cachedApk != null) {
                        Button(enabled = !isDownloading, onClick = onConfirmClick) {
                            Text(confirmLabel)
                        }
                    } else {
                        Button(onClick = {
                            onCloseForcedUpdateDialog()
                            onDismissUpdate(targetVersionCode)
                        }) { Text("Đã hiểu") }
                    }
                },
                dismissButton = {
                    if ((cfg.updateUrl.isNotBlank() || cachedApk != null) && !isDownloading) {
                        TextButton(onClick = {
                            onCloseForcedUpdateDialog()
                            onDismissUpdate(targetVersionCode)
                        }) { Text("Để sau") }
                    }
                }
            )
        }
        return
    }

    if (cfg != null && cfg.maintenanceEnabled && !dismissedMaintenance) {
        AlertDialog(
            onDismissRequest = onDismissMaintenance,
            title = { Text("Thông báo bảo trì máy chủ") },
            text = {
                Text(cfg.maintenanceMessage.ifBlank { "Máy chủ đang bảo trì, vui lòng quay lại sau." })
            },
            confirmButton = {
                Button(onClick = onDismissMaintenance) { Text("Đã hiểu") }
            }
        )
        return
    }

    if (activeBroadcast != null) {
        AlertDialog(
            onDismissRequest = onDismissBroadcast,
            title = { Text(activeBroadcast.title.ifBlank { "Thông báo hệ thống" }) },
            text = { Text(activeBroadcast.message) },
            confirmButton = {
                Button(onClick = onDismissBroadcast) { Text("Đóng") }
            }
        )
    }
}

