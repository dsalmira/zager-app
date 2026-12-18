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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.zager.app.data.RealtimeEvent
import com.zager.app.data.ReminderItem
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
import com.zager.app.ui.screens.SettingsScreen
import com.zager.app.ui.theme.ZagerTheme
import com.zager.app.util.FileUtils
import com.zager.app.util.NotificationHelper
import com.zager.app.util.P2PFileTransferHost
import com.zager.app.util.P2PTransferSession
import com.zager.app.util.ZagerBackgroundService
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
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
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        handleIncomingIntent(intent)

        setContent {
            ZagerOnlineApp(prefs = ZagerApp.prefs, api = ZagerApp.api)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val fid = intent?.getStringExtra(NotificationHelper.EXTRA_OPEN_FRIEND_ID)
        if (!fid.isNullOrBlank()) {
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
    api: ZagerApiClient
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by prefs.settings.collectAsState()
    val wsConnected by api.wsConnected.collectAsState()
    val pendingOpenFriend by ZagerApp.pendingOpenFriendId.collectAsState()
    val pendingAddUsername by ZagerApp.pendingAddUsername.collectAsState()

    var restoringSession by remember { mutableStateOf(true) }
    var pinLocked by remember { mutableStateOf(prefs.isAppLockEnabled()) }
    var authToken by remember { mutableStateOf<String?>(null) }
    var currentUser by remember { mutableStateOf<UserAccount?>(null) }
    var friends by remember { mutableStateOf<List<Friend>>(emptyList()) }
    var groups by remember { mutableStateOf<List<GroupInfo>>(emptyList()) }
    var groupMessages by remember { mutableStateOf<List<GroupChatMessage>>(emptyList()) }
    var chatPreferencesByFriend by remember { mutableStateOf<Map<String, com.zager.app.data.ChatPreferences>>(emptyMap()) }
    var privacySettings by remember { mutableStateOf(com.zager.app.data.PrivacySettings()) }
    var chatMessages by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var typingUsers by remember { mutableStateOf<Set<String>>(emptySet()) }
    var reminders by remember { mutableStateOf(prefs.loadReminders()) }
    var callHistory by remember { mutableStateOf<List<CallHistoryItem>>(emptyList()) }
    var storedFiles by remember { mutableStateOf<List<com.zager.app.data.StoredFileItem>>(emptyList()) }
    var deviceSessions by remember { mutableStateOf<List<com.zager.app.data.DeviceSession>>(emptyList()) }
    var blockedUsers by remember { mutableStateOf<List<com.zager.app.data.BlockedUser>>(emptyList()) }
    var uploadProgress by remember { mutableStateOf<Float?>(null) }
    var transferStatusText by remember { mutableStateOf<String?>(null) }
    var serverConfig by remember { mutableStateOf<ServerAppConfig?>(null) }
    var activeBroadcast by remember { mutableStateOf<SystemBroadcast?>(null) }
    var dismissedUpdateVersion by remember { mutableIntStateOf(0) }
    var dismissedMaintenance by remember { mutableStateOf(false) }
    val currentVersionCode = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode.toInt()
            else @Suppress("DEPRECATION") info.versionCode
        }.getOrDefault(8)
    }

    var route by remember { mutableStateOf<ZagerRoute>(ZagerRoute.Friends) }
    var incomingCall by remember { mutableStateOf<IncomingCallOffer?>(null) }
    var callConnected by remember { mutableStateOf(false) }
    val remoteSignals = remember { MutableSharedFlow<Pair<String, String>>(replay = 64, extraBufferCapacity = 64) }

    // P2P Unlimited File Transfer State
    var incomingP2POffer by remember { mutableStateOf<IncomingP2PFileOffer?>(null) }
    var activeP2PSession by remember { mutableStateOf<P2PTransferSession?>(null) }
    var p2pAccepted by remember { mutableStateOf(false) }
    val p2pSignals = remember { MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 64) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> ZagerApp.isAppInForeground = true
                Lifecycle.Event.ON_PAUSE -> ZagerApp.isAppInForeground = false
                Lifecycle.Event.ON_STOP -> if (prefs.isAppLockEnabled() && authToken != null) pinLocked = true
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
    }

    fun refreshFriendsList() {
        val tok = authToken ?: return
        scope.launch {
            api.getFriends(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { loaded ->
                val openPeer = (route as? ZagerRoute.Chat)?.friendId
                friends = if (openPeer != null) {
                    loaded.map { if (it.id == openPeer) it.copy(unreadCount = 0) else it }
                } else {
                    loaded
                }
            }
            api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { groups = it }
        }
    }

    fun refreshGroupsList() {
        val tok = authToken ?: return
        scope.launch { api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, tok).onSuccess { groups = it } }
    }

    var groupParentRoute by remember { mutableStateOf<ZagerRoute>(ZagerRoute.Friends) }

    fun openGroupChat(group: GroupInfo, fromRoute: ZagerRoute) {
        val tok = authToken ?: return
        groupParentRoute = fromRoute
        route = ZagerRoute.GroupChat(group.id)
        groupMessages = emptyList()
        scope.launch {
            api.getGroupMessages(ZagerPreferences.DEFAULT_SERVER_URL, tok, group.id).onSuccess { loaded ->
                val names = group.members.associate { it.id to it.displayName }
                groupMessages = loaded.map { m ->
                    if (m.senderName.isNotBlank()) m else m.copy(senderName = names[m.fromUserId] ?: "Thành viên")
                }
            }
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
                    prefs.loadCachedMessages(userId, friendId)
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
                chatMessages = messages.map { if (it.toUserId == userId) it.copy(status = "READ") else it }
                prefs.saveCachedMessages(userId, friendId, chatMessages)
                friends = friends.map { if (it.id == friendId) it.copy(unreadCount = 0) else it }
                refreshFriendsList()
            }
        }
    }

    fun enqueueOfflineMedia(peerId: String, type: MessageType, uri: Uri) {
        val user = currentUser ?: return
        val meta = runCatching { FileUtils.inspectUri(context, uri) }.getOrNull() ?: return
        val localId = "queued-${UUID.randomUUID()}"
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        prefs.queueMediaMessage(user.id, localId, peerId, type, uri.toString(), meta.displayName, meta.sizeBytes)
        val queued = ChatMessage(localId, user.id, peerId, type, meta.displayName, fileName = meta.displayName, fileSizeBytes = meta.sizeBytes, mimeType = meta.mimeType, timestamp = System.currentTimeMillis(), status = "QUEUED")
        if ((route as? ZagerRoute.Chat)?.friendId == peerId) chatMessages = chatMessages + queued
        prefs.saveCachedMessages(user.id, peerId, chatMessages)
        Toast.makeText(context, "Đã xếp tệp vào hàng đợi; sẽ tự gửi khi có mạng", Toast.LENGTH_SHORT).show()
    }

    fun onAuthenticated(tok: String, acc: UserAccount) {
        prefs.saveAuthToken(tok)
        prefs.saveUserIdentity(acc.id, acc.displayName)
        authToken = tok
        currentUser = acc
        pinLocked = prefs.isAppLockEnabled()
        api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, tok)
        if (settings.notificationsEnabled) {
            ZagerBackgroundService.start(context)
        }
        prefs.getPushToken()?.let { pushToken ->
            scope.launch { api.registerPushToken(ZagerPreferences.DEFAULT_SERVER_URL, tok, pushToken) }
        }
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { pushToken ->
                prefs.savePushToken(pushToken)
                scope.launch { api.registerPushToken(ZagerPreferences.DEFAULT_SERVER_URL, tok, pushToken) }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !NotificationHelper.hasNotificationPermission(context)) {
            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(Unit) {
        api.getAppConfig(ZagerPreferences.DEFAULT_SERVER_URL).onSuccess { (cfg, latestBc) ->
            serverConfig = cfg
            val sp = context.getSharedPreferences("zager_server_cfg", android.content.Context.MODE_PRIVATE)
            val seenBcId = sp.getString("last_bc_id", null)
            if (latestBc != null && latestBc.id.isNotBlank() && latestBc.id != seenBcId) {
                activeBroadcast = latestBc
                sp.edit().putString("last_bc_id", latestBc.id).apply()
            }
        }
        val savedToken = prefs.getAuthToken()
        if (!savedToken.isNullOrBlank()) {
            api.getMe(ZagerPreferences.DEFAULT_SERVER_URL, savedToken)
                .onSuccess { user ->
                    onAuthenticated(savedToken, user)
                    api.getFriends(ZagerPreferences.DEFAULT_SERVER_URL, savedToken).onSuccess { friends = it }
                    api.getGroups(ZagerPreferences.DEFAULT_SERVER_URL, savedToken).onSuccess { groups = it }
                }
                .onFailure { prefs.clearAuthToken() }
        }
        restoringSession = false
    }

    // Open friend chat when tapped from a Notification or Android Chat Bubble
    LaunchedEffect(pendingOpenFriend, friends, authToken) {
        val targetId = pendingOpenFriend
        if (!targetId.isNullOrBlank() && authToken != null && friends.any { it.id == targetId }) {
            ZagerApp.pendingOpenFriendId.value = null
            openChat(targetId)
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
                }

                is RealtimeEvent.Presence -> {
                    friends = friends.map {
                        if (it.id == event.userId) it.copy(isOnline = event.isOnline, lastSeenAt = event.lastSeenAt ?: it.lastSeenAt) else it
                    }
                }

                is RealtimeEvent.Typing -> {
                    typingUsers = if (event.isTyping) typingUsers + event.userId else typingUsers - event.userId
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

                is RealtimeEvent.CallInvite -> {
                    incomingCall = event.offer
                }

                is RealtimeEvent.CallAccept -> {
                    val activeCall = route as? ZagerRoute.Call
                    if (activeCall != null && activeCall.callId == event.callId) callConnected = true
                }

                is RealtimeEvent.CallReject -> {
                    val activeCall = route as? ZagerRoute.Call
                    if (activeCall != null && activeCall.callId == event.callId) {
                        scope.launch { api.saveCallHistory(ZagerPreferences.DEFAULT_SERVER_URL, authToken.orEmpty(), activeCall.callId, activeCall.peerId, activeCall.isVideo, if (activeCall.isCaller) "OUTGOING" else "INCOMING", "REJECTED", 0, activeCall.startedAt) }
                        Toast.makeText(context, "Đối phương đã từ chối cuộc gọi", Toast.LENGTH_SHORT).show()
                        callConnected = false
                        route = ZagerRoute.Chat(activeCall.peerId)
                    }
                }

                is RealtimeEvent.CallEnd -> {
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
                    if (settings.notificationsEnabled) {
                        NotificationHelper.showMessageNotification(
                            context = context,
                            title = event.offer.fromDisplayName,
                            messagePreview = "Muốn gửi tệp P2P: ${event.offer.fileName}",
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
            }
        }
    }

    LaunchedEffect(authToken, currentUser?.id) {
        val tokenNow = authToken ?: return@LaunchedEffect
        val userIdNow = currentUser?.id ?: return@LaunchedEffect
        while (true) {
            api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, tokenNow)
            val queue = prefs.queuedMessages(userIdNow)
            for (queued in queue) {
                val localId = queued.optString("localId")
                val peer = queued.optString("friendId")
                val body = queued.optString("text")
                val replyId = queued.optString("replyToId").takeIf { it.isNotBlank() }
                val sendResult: Result<ChatMessage>
                if (queued.optString("kind") == "MEDIA") {
                    val type = runCatching { MessageType.valueOf(queued.optString("type")) }.getOrDefault(MessageType.FILE)
                    val uri = runCatching { Uri.parse(queued.getString("uri")) }.getOrNull()
                    if (uri == null) {
                        prefs.removeQueuedTextMessage(userIdNow, localId)
                        continue
                    }
                    val uploaded = api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, tokenNow, uri) { }
                    if (uploaded.isFailure) break
                    val file = uploaded.getOrThrow()
                    sendResult = api.sendMessage(ZagerPreferences.DEFAULT_SERVER_URL, tokenNow, peer, type, file.fileName, file.fileId, file.fileName, file.sizeBytes, file.mimeType)
                } else {
                    sendResult = api.sendMessage(ZagerPreferences.DEFAULT_SERVER_URL, tokenNow, peer, MessageType.TEXT, body, replyToMessageId = replyId)
                }
                sendResult.onSuccess { sent ->
                        prefs.removeQueuedTextMessage(userIdNow, localId)
                        if ((route as? ZagerRoute.Chat)?.friendId == peer) {
                            chatMessages = chatMessages.map { if (it.id == localId) sent else it }
                            prefs.saveCachedMessages(userIdNow, peer, chatMessages)
                        }
                        refreshFriendsList()
                    }
                if (sendResult.isFailure) break
            }
            delay(5_000)
        }
    }

    ZagerTheme(darkTheme = settings.darkMode, accentPreset = settings.accentPreset) {
        if (restoringSession) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@ZagerTheme
        }

        val user = currentUser
        val token = authToken
        if (user != null && token != null && pinLocked && prefs.isAppLockEnabled()) {
            AppLockScreen { candidate ->
                if (prefs.verifyAppPin(candidate)) pinLocked = false
                else Toast.makeText(context, "Mã PIN không đúng", Toast.LENGTH_SHORT).show()
            }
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
                dismissedUpdateVersion = dismissedUpdateVersion,
                dismissedMaintenance = dismissedMaintenance,
                onDismissBroadcast = { activeBroadcast = null },
                onDismissUpdate = { dismissedUpdateVersion = it },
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

        AnimatedContent(
            targetState = route,
            label = "route_transition",
            contentKey = { r ->
                when (r) {
                    is ZagerRoute.Chat -> "chat_${r.friendId}"
                    is ZagerRoute.GroupChat -> "group_${r.groupId}"
                    is ZagerRoute.Call -> "call_${r.callId}"
                    else -> r::class.java.name
                }
            },
            transitionSpec = {
                fun depth(r: ZagerRoute): Int = when (r) {
                    is ZagerRoute.Friends -> 0
                    is ZagerRoute.Groups, is ZagerRoute.Reminders, is ZagerRoute.Settings, is ZagerRoute.CallHistory -> 1
                    is ZagerRoute.Chat, is ZagerRoute.GroupChat -> 2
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
                    pendingReminderCount = reminders.count { !it.isDone },
                    onRefresh = {
                        api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, token)
                        refreshFriendsList()
                    },
                    onSelectFriend = { friend -> openChat(friend.id) },
                    onSelectGroup = { group -> openGroupChat(group, ZagerRoute.Friends) },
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
                        res.onSuccess { refreshFriendsList() }
                        res
                    },
                    onOpenReminders = { route = ZagerRoute.Reminders },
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
                    onConsumeScannedUsername = { ZagerApp.pendingAddUsername.value = null }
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
                    onSelectGroup = { group -> openGroupChat(group, ZagerRoute.Groups) },
                    onClearGroupMessages = { group -> clearGroupMessages(group) },
                    onLeaveGroup = { group -> leaveGroupNow(group) },
                    onRenameGroup = { group, newName -> renameGroupNow(group, newName) },
                    onTogglePinGroup = { group -> updateGroupPrefs(group.id, null, !group.pinned, null, null, false) },
                    onToggleMuteGroup = { group -> updateGroupPrefs(group.id, !group.muted, null, null, null, false) }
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
                                }.onFailure { Toast.makeText(context, it.message ?: "Không thể gửi tin nhóm", Toast.LENGTH_SHORT).show() }
                            }
                        },
                        onSendMedia = { type, uri ->
                            scope.launch {
                                uploadProgress = 0.01f
                                transferStatusText = "Đang tải lên..."
                                val uploaded = api.uploadFileChunked(
                                    context = context,
                                    baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                    token = token,
                                    uri = uri,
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
                                    }.onFailure { Toast.makeText(context, it.message ?: "Không thể gửi tệp nhóm", Toast.LENGTH_SHORT).show() }
                                }.onFailure { Toast.makeText(context, it.message ?: "Không thể tải tệp lên", Toast.LENGTH_SHORT).show() }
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
                            scope.launch {
                                val compressed = runCatching { FileUtils.compressImageForSending(context, uri) }.getOrDefault(uri)
                                api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, compressed) { }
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
                        onGalleryOpen = { url -> FileUtils.openExternalUrl(context, url) }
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
                        connectionActive = wsConnected,
                        onTypingChanged = { typing ->
                            api.sendWsPayload(JSONObject().put("type", "typing").put("toUserId", friend.id).put("isTyping", typing))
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
                                    prefs.queueTextMessage(user.id, localId, friend.id, text, replyToMessageId)
                                    val queued = ChatMessage(
                                        id = localId, fromUserId = user.id, toUserId = friend.id,
                                        type = MessageType.TEXT, content = text, timestamp = System.currentTimeMillis(), status = "QUEUED",
                                        replyToMessageId = replyToMessageId
                                    )
                                    chatMessages = chatMessages + queued
                                    prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                    Toast.makeText(context, "Đã xếp tin vào hàng đợi; sẽ tự gửi khi có mạng", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onSendMedia = { type, uri ->
                            scope.launch {
                                uploadProgress = 0.01f
                                transferStatusText = "Đang tải lên..."
                                val uploaded = api.uploadFileChunked(
                                    context = context,
                                    baseUrl = ZagerPreferences.DEFAULT_SERVER_URL,
                                    token = token,
                                    uri = uri,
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
                                        fileName = fileRes.fileName,
                                        fileSizeBytes = fileRes.sizeBytes,
                                        mimeType = fileRes.mimeType
                                    ).onSuccess { msg ->
                                        if (chatMessages.none { it.id == msg.id }) {
                                            chatMessages = chatMessages + msg
                                            prefs.saveCachedMessages(user.id, friend.id, chatMessages)
                                        }
                                        refreshFriendsList()
                                    }.onFailure { enqueueOfflineMedia(friend.id, type, uri) }
                                }.onFailure {
                                    enqueueOfflineMedia(friend.id, type, uri)
                                }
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
                        }
                    )
                }
            }

            is ZagerRoute.Call -> {
                CallScreen(
                    peerName = activeRoute.peerName,
                    callId = activeRoute.callId,
                    isVideo = activeRoute.isVideo,
                    isCaller = activeRoute.isCaller,
                    callConnected = callConnected,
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
                    reminders = reminders,
                    onBack = { route = ZagerRoute.Friends },
                    onAddReminder = { title, note, delayMinutes ->
                        val delayMillis = delayMinutes * 60_000L
                        val item = ReminderItem(
                            id = System.currentTimeMillis(),
                            title = title,
                            note = note,
                            triggerTimeMillis = System.currentTimeMillis() + delayMillis,
                            isDone = false
                        )
                        reminders = (reminders + item).sortedBy { it.triggerTimeMillis }
                        prefs.saveReminders(reminders)
                        if (settings.notificationsEnabled) {
                            NotificationHelper.scheduleReminder(context, item.id, item.title, item.note, delayMillis)
                        }
                    },
                    onToggleDone = { id, done ->
                        reminders = reminders.map { if (it.id == id) it.copy(isDone = done) else it }
                        prefs.saveReminders(reminders)
                    },
                    onDeleteReminder = { id ->
                        reminders = reminders.filterNot { it.id == id }
                        prefs.saveReminders(reminders)
                    }
                )
            }

            is ZagerRoute.Settings -> {
                SettingsScreen(
                    currentUser = user,
                    settings = settings,
                    resolveFileUrl = { fileId -> api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, fileId, token) },
                    onChangeAvatar = { uri ->
                        scope.launch {
                            val compressed = runCatching { FileUtils.compressImageForSending(context, uri) }.getOrDefault(uri)
                            api.uploadFileChunked(context, ZagerPreferences.DEFAULT_SERVER_URL, token, compressed) { }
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
                    onSelectAccent = { prefs.setAccentPreset(it) },
                    onSelectChatFontSize = { prefs.setChatFontSize(it) },
                    onToggleNotifications = { enabled ->
                        prefs.setNotificationsEnabled(enabled)
                        if (enabled) ZagerBackgroundService.start(context)
                        else ZagerBackgroundService.stop(context)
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
                    onLogout = {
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
        }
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
            dismissedUpdateVersion = dismissedUpdateVersion,
            dismissedMaintenance = dismissedMaintenance,
            onDismissBroadcast = { activeBroadcast = null },
            onDismissUpdate = { dismissedUpdateVersion = it },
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
    dismissedUpdateVersion: Int,
    dismissedMaintenance: Boolean,
    onDismissBroadcast: () -> Unit,
    onDismissUpdate: (Int) -> Unit,
    onDismissMaintenance: () -> Unit,
    onOpenUpdateUrl: (String) -> Unit
) {
    val cfg = serverConfig
    if (cfg != null && cfg.minVersionCode > currentVersionCode && dismissedUpdateVersion < cfg.minVersionCode) {
        AlertDialog(
            onDismissRequest = { onDismissUpdate(cfg.minVersionCode) },
            title = { Text("Cập nhật Zager mới") },
            text = {
                Text(
                    cfg.updateMessage.ifBlank {
                        "Máy chủ yêu cầu phiên bản mới hơn (v${cfg.minVersionCode}). Vui lòng cập nhật ứng dụng."
                    }
                )
            },
            confirmButton = {
                if (cfg.updateUrl.isNotBlank()) {
                    Button(onClick = { onOpenUpdateUrl(cfg.updateUrl) }) { Text("Tải bản mới") }
                } else {
                    Button(onClick = { onDismissUpdate(cfg.minVersionCode) }) { Text("Đã hiểu") }
                }
            },
            dismissButton = {
                if (cfg.updateUrl.isNotBlank()) {
                    TextButton(onClick = { onDismissUpdate(cfg.minVersionCode) }) { Text("Để sau") }
                }
            }
        )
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

