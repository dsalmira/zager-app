package com.zager.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import com.zager.app.ui.theme.LocalZagerColors
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.zager.app.data.Friend
import com.zager.app.data.GroupInfo
import com.zager.app.data.ChatMessage
import com.zager.app.data.MessageType
import com.zager.app.data.SearchUserResult
import com.zager.app.data.UserAccount
import com.zager.app.util.FileUtils
import kotlinx.coroutines.launch

private sealed interface MainConversationItem {
    val key: String
    val pinned: Boolean
    val lastMessageTime: Long

    data class Direct(val friend: Friend) : MainConversationItem {
        override val key: String = "dm_${friend.id}"
        override val pinned: Boolean = friend.pinned
        override val lastMessageTime: Long = friend.lastMessageTime
    }

    data class Group(val group: GroupInfo) : MainConversationItem {
        override val key: String = "grp_${group.id}"
        override val pinned: Boolean = group.pinned
        override val lastMessageTime: Long = group.lastMessageTime
    }
}

fun canUserEditGroupInfo(group: GroupInfo, userId: String): Boolean {
    if (group.ownerId == userId) return true
    if (group.members.any { it.id == userId && (it.role == "ADMIN" || it.role == "OWNER") }) return true
    if (group.allowMemberInfoEdit) return true
    return userId in group.infoEditUserIds
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun FriendsScreen(
    currentUser: UserAccount,
    friends: List<Friend>,
    groups: List<GroupInfo> = emptyList(),
    typingUsers: Set<String> = emptySet(),
    resolveFileUrl: (String) -> String = { "" },
    wsConnected: Boolean,
    onRefresh: () -> Unit,
    onSelectFriend: (Friend) -> Unit,
    onSelectGroup: (GroupInfo) -> Unit = {},
    onClearDmMessages: (Friend) -> Unit = {},
    onTogglePinFriend: (Friend) -> Unit = {},
    onToggleMuteFriend: (Friend) -> Unit = {},
    onClearGroupMessages: (GroupInfo) -> Unit = {},
    onLeaveGroup: (GroupInfo) -> Unit = {},
    onRenameGroup: (GroupInfo, String) -> Unit = { _, _ -> },
    onTogglePinGroup: (GroupInfo) -> Unit = {},
    onToggleMuteGroup: (GroupInfo) -> Unit = {},
    onSearchUsers: suspend (String) -> Result<List<SearchUserResult>>,
    onAddFriendByUsername: suspend (String) -> Result<com.zager.app.data.AddFriendResult>,
    onOpenReminders: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGroups: () -> Unit,
    onSearchMessages: suspend (String) -> Result<List<ChatMessage>>,
    onOpenCallHistory: () -> Unit,
    pendingAddUsername: String?,
    onConsumeScannedUsername: () -> Unit,
    notes: List<com.zager.app.data.UserNote> = emptyList(),
    stories: List<com.zager.app.data.StoryItem> = emptyList(),
    onUpdateMyNote: (text: String, musicTitle: String, musicArtist: String, musicPreviewUrl: String, musicArtworkUrl: String) -> Unit = { _, _, _, _, _ -> },
    onSearchMusic: suspend (String) -> Result<List<com.zager.app.data.MusicTrack>> = { Result.success(emptyList()) },
    onReplyToNote: (friendId: String, noteText: String, replyText: String) -> Unit = { _, _, _ -> },
    onReactToNote: (ownerId: String, emoji: String) -> Unit = { _, _ -> },
    onAddStoryClick: () -> Unit = {},
    onStoryViewed: (String) -> Unit = {},
    onReactToStory: (storyId: String, emoji: String) -> Unit = { _, _ -> },
    onDeleteStory: (String) -> Unit = {},
    onOpenFeed: () -> Unit = {},
    typingModes: Map<String, String> = emptyMap(),
    folders: List<com.zager.app.data.ChatFolder> = emptyList(),
    onCreateFolder: (String, List<String>) -> Unit = { _, _ -> },
    onDeleteFolder: (String) -> Unit = {},
    lockedChatKeys: Set<String> = emptySet(),
    onToggleLockChat: (String) -> Unit = {},
    unreadNotifCount: Int = 0,
    onUnfriend: (Friend) -> Unit = {},
    onOpenMyProfile: () -> Unit = {},
    onOpenUserProfile: (String) -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogInitialUsername by remember { mutableStateOf("") }
    var unreadOnly by remember { mutableStateOf(false) }
    var groupsOnly by remember { mutableStateOf(false) }
    var attachmentsOnly by remember { mutableStateOf(false) }
    var showPlusMenu by remember { mutableStateOf(false) }
    var activeFolderId by remember { mutableStateOf<String?>(null) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var messageResults by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var actionFriend by remember { mutableStateOf<Friend?>(null) }
    var actionGroup by remember { mutableStateOf<GroupInfo?>(null) }
    var confirmClearTarget by remember { mutableStateOf<Pair<String, Any>?>(null) }
    var confirmLeaveGroup by remember { mutableStateOf<GroupInfo?>(null) }
    var confirmUnfriend by remember { mutableStateOf<Friend?>(null) }
    var renameGroupTarget by remember { mutableStateOf<GroupInfo?>(null) }
    var renameGroupText by remember { mutableStateOf("") }

    LaunchedEffect(pendingAddUsername) {
        if (!pendingAddUsername.isNullOrBlank()) {
            addDialogInitialUsername = pendingAddUsername
            showAddDialog = true
            onConsumeScannedUsername()
        }
    }
    LaunchedEffect(searchQuery) {
        if (searchQuery.trim().length >= 2) {
            kotlinx.coroutines.delay(300)
            onSearchMessages(searchQuery.trim()).onSuccess { messageResults = it }
        } else messageResults = emptyList()
    }

    val mediaTypes = remember { setOf(MessageType.IMAGE, MessageType.VIDEO, MessageType.AUDIO, MessageType.FILE) }
    val activeFolder = remember(folders, activeFolderId) { folders.firstOrNull { it.id == activeFolderId } }
    val filteredFriends = remember(friends, searchQuery, unreadOnly, groupsOnly, attachmentsOnly, activeFolder) {
        if (groupsOnly) return@remember emptyList()
        val q = searchQuery.trim()
        val matching = if (q.isEmpty()) friends
        else friends.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.username.contains(q, ignoreCase = true)
        }
        matching.filter {
            (!unreadOnly || it.unreadCount > 0) &&
                (!attachmentsOnly || it.lastMessageType in mediaTypes) &&
                (activeFolder == null || "dm:${it.id}" in activeFolder.targets)
        }
    }
    val filteredGroups = remember(groups, searchQuery, unreadOnly, attachmentsOnly, activeFolder) {
        val q = searchQuery.trim()
        if (unreadOnly) return@remember emptyList()
        groups.filter { g ->
            (q.isEmpty() || g.name.contains(q, ignoreCase = true)) &&
                (!attachmentsOnly || g.lastMessageType in mediaTypes) &&
                (activeFolder == null || "group:${g.id}" in activeFolder.targets)
        }
    }
    val conversations = remember(filteredFriends, filteredGroups) {
        (filteredFriends.map { MainConversationItem.Direct(it) } + filteredGroups.map { MainConversationItem.Group(it) })
            .sortedWith(compareByDescending<MainConversationItem> { it.pinned }.thenByDescending { it.lastMessageTime })
    }

    var confirmDeleteFolder by remember { mutableStateOf<com.zager.app.data.ChatFolder?>(null) }

    val zc = LocalZagerColors.current
    val haptics = rememberZagerHaptics()

    SoftGlassBackdrop {
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.clickable { onOpenMyProfile() }
                    ) {
                        ZagerBrandMark(size = 30.dp)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = "Zager",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (wsConnected) zc.online else zc.danger)
                            )
                        }
                    }
                },
                actions = {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(zc.glassSurface)
                            .border(1.dp, zc.glassBorder, CircleShape)
                            .clickable { haptics.tap(); onOpenReminders() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = "Thông báo",
                            modifier = Modifier.size(19.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        if (unreadNotifCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 4.dp, end = 4.dp)
                                    .clip(CircleShape)
                                    .background(zc.danger)
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (unreadNotifCount > 99) "99+" else unreadNotifCount.toString(),
                                    color = Color.White,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = 10.sp
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(zc.accentBrush)
                            .clickable { haptics.tap(); showPlusMenu = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Thêm bạn hoặc tạo nhóm",
                            tint = zc.onAccent,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        var pullRefreshing by remember { mutableStateOf(false) }
        val pullScope = androidx.compose.runtime.rememberCoroutineScope()
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = pullRefreshing,
            onRefresh = {
                pullRefreshing = true
                onRefresh()
                pullScope.launch {
                    kotlinx.coroutines.delay(650)
                    pullRefreshing = false
                }
            },
            modifier = Modifier.fillMaxSize().padding(innerPadding)
        ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 112.dp)
        ) {
            item(key = "main_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ZagerPillSearchBar(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Tìm bạn bè, nhóm hoặc tin nhắn...",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    NotesStripRow(
                        currentUser = currentUser,
                        notes = notes,
                        stories = stories,
                        resolveFileUrl = resolveFileUrl,
                        onUpdateMyNote = onUpdateMyNote,
                        onSearchMusic = onSearchMusic,
                        onReplyToNote = onReplyToNote,
                        onReactToNote = onReactToNote,
                        onAddStoryClick = onAddStoryClick,
                        onStoryViewed = onStoryViewed,
                        onReactToStory = onReactToStory,
                        onDeleteStory = onDeleteStory,
                        onOpenFriendChat = { uid -> friends.firstOrNull { it.id == uid }?.let(onSelectFriend) }
                    )

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = !unreadOnly && !groupsOnly && !attachmentsOnly && activeFolderId == null,
                            onClick = { unreadOnly = false; groupsOnly = false; attachmentsOnly = false; activeFolderId = null },
                            shape = RoundedCornerShape(999.dp),
                            label = { Text("Tất cả") }
                        )
                        FilterChip(
                            selected = unreadOnly,
                            onClick = { unreadOnly = !unreadOnly; if (unreadOnly) groupsOnly = false },
                            shape = RoundedCornerShape(999.dp),
                            label = { Text("Chưa đọc") }
                        )
                        FilterChip(
                            selected = groupsOnly,
                            onClick = { groupsOnly = !groupsOnly; if (groupsOnly) unreadOnly = false },
                            shape = RoundedCornerShape(999.dp),
                            label = { Text("Nhóm") }
                        )
                        FilterChip(
                            selected = attachmentsOnly,
                            onClick = { attachmentsOnly = !attachmentsOnly },
                            shape = RoundedCornerShape(999.dp),
                            label = { Text("Có tệp") }
                        )
                        folders.forEach { fld ->
                            FilterChip(
                                selected = activeFolderId == fld.id,
                                onClick = { activeFolderId = if (activeFolderId == fld.id) null else fld.id },
                                shape = RoundedCornerShape(999.dp),
                                label = { Text("📂 ${fld.name}") },
                                trailingIcon = {
                                    Text(
                                        "✕",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { confirmDeleteFolder = fld }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = { showCreateFolder = true },
                            shape = RoundedCornerShape(999.dp),
                            label = { Text("+ Thư mục") }
                        )
                    }
                }
            }

            if (searchQuery.trim().length >= 2) {
                item(key = "hdr_conv") {
                    Text(
                        text = "Cuộc trò chuyện khớp (${conversations.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                    )
                }
                if (conversations.isEmpty()) {
                    item(key = "empty_friends") {
                        Text(
                            text = "Không có cuộc trò chuyện phù hợp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    items(conversations, key = { it.key }) { item ->
                        when (item) {
                            is MainConversationItem.Direct -> FriendRow(
                                friend = item.friend,
                                isTyping = item.friend.id in typingUsers,
                                typingMode = typingModes[item.friend.id] ?: "typing",
                                avatarUrl = item.friend.avatarFileId?.let(resolveFileUrl),
                                onClick = { onSelectFriend(item.friend) },
                                onLongClick = { actionFriend = item.friend }
                            )
                            is MainConversationItem.Group -> GroupConversationRow(
                                group = item.group,
                                avatarUrl = item.group.avatarFileId?.let(resolveFileUrl),
                                onClick = { onSelectGroup(item.group) },
                                onLongClick = { actionGroup = item.group }
                            )
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                            modifier = Modifier.padding(start = 78.dp, end = 16.dp)
                        )
                    }
                }
                item(key = "hdr_messages") {
                    Text(
                        text = "Kết quả tin nhắn (${messageResults.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp)
                    )
                }
                if (messageResults.isEmpty()) {
                    item(key = "empty_messages") {
                        Text(
                            text = "Không tìm thấy tin nhắn phù hợp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                    }
                } else {
                    items(messageResults, key = { "search_${it.id}" }) { message ->
                        val peerId = if (message.fromUserId == currentUser.id) message.toUserId else message.fromUserId
                        val peer = friends.firstOrNull { it.id == peerId }
                        if (peer != null) {
                            Column(Modifier.fillMaxWidth().clickable { onSelectFriend(peer) }.padding(horizontal = 18.dp, vertical = 10.dp)) {
                                Text(peer.displayName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Text(message.content.ifBlank { message.fileName ?: "Tệp đính kèm" }, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground)
                                Text(FileUtils.formatTimeShort(message.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(Modifier.padding(start = 18.dp))
                        }
                    }
                }
            } else {
                item(key = "hdr_all_conv") {
                    Text(
                        text = "Trò chuyện (${conversations.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                    )
                }
                if (conversations.isEmpty()) {
                    item(key = "empty_all_conv") {
                        ZagerEmptyState(
                            emoji = "💬",
                            title = "Chưa có cuộc trò chuyện",
                            subtitle = "Nhấn nút + ở góc trên để tìm @username kết bạn hoặc mở Nhóm chat.",
                            actionLabel = "Thêm bạn bè",
                            onAction = { addDialogInitialUsername = ""; showAddDialog = true }
                        )
                    }
                } else {
                    items(conversations, key = { it.key }) { item ->
                        when (item) {
                            is MainConversationItem.Direct -> FriendRow(
                                friend = item.friend,
                                isTyping = item.friend.id in typingUsers,
                                typingMode = typingModes[item.friend.id] ?: "typing",
                                avatarUrl = item.friend.avatarFileId?.let(resolveFileUrl),
                                onClick = { onSelectFriend(item.friend) },
                                onLongClick = { actionFriend = item.friend }
                            )
                            is MainConversationItem.Group -> GroupConversationRow(
                                group = item.group,
                                avatarUrl = item.group.avatarFileId?.let(resolveFileUrl),
                                onClick = { onSelectGroup(item.group) },
                                onLongClick = { actionGroup = item.group }
                            )
                        }
                    }
                }
            }
        }
        }
    }

    confirmDeleteFolder?.let { fld ->
        SoftGlassDialog(
            onDismissRequest = { confirmDeleteFolder = null },
            title = { Text("Xóa thư mục") },
            text = { Text("Bạn có muốn xóa thư mục \"${fld.name}\" khỏi danh sách không?") },
            confirmButton = {
                TextButton(onClick = {
                    if (activeFolderId == fld.id) activeFolderId = null
                    onDeleteFolder(fld.id)
                    confirmDeleteFolder = null
                }) { Text("Xóa", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteFolder = null }) { Text("Hủy") }
            }
        )
    }

    if (showCreateFolder) {
        ChatFolderDialog(
            friends = friends,
            groups = groups,
            onCreate = onCreateFolder,
            onDismiss = { showCreateFolder = false }
        )
    }

    actionFriend?.let { friend ->
        val isLocked = "dm:${friend.id}" in lockedChatKeys
        SoftGlassDialog(
            onDismissRequest = { actionFriend = null },
            title = { Text(friend.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onOpenUserProfile(friend.id); actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("🏠 Xem trang cá nhân", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { onTogglePinFriend(friend); actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (friend.pinned) "Bỏ ghim cuộc trò chuyện" else "Ghim lên đầu danh sách", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { onToggleMuteFriend(friend); actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (friend.muted) "Bật lại thông báo" else "Tắt thông báo", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { onToggleLockChat("dm:${friend.id}"); actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isLocked) "🔓 Mở khóa đoạn chat" else "🔒 Khóa đoạn chat bằng mã PIN", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { confirmClearTarget = "dm" to friend; actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Xóa tin nhắn (chỉ phía bạn)", color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { confirmUnfriend = friend; actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("💔 Hủy kết bạn", color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionFriend = null }) { Text("Đóng") } }
        )
    }

    confirmUnfriend?.let { friend ->
        SoftGlassConfirmDialog(
            title = "Hủy kết bạn với ${friend.displayName}?",
            message = "Hai bạn sẽ không còn trong danh sách bạn bè. Lịch sử tin nhắn vẫn được giữ nguyên.",
            confirmText = "Hủy kết bạn",
            destructive = true,
            onDismiss = { confirmUnfriend = null },
            onConfirm = {
                onUnfriend(friend)
                confirmUnfriend = null
            }
        )
    }

    actionGroup?.let { group ->
        val canRename = canUserEditGroupInfo(group, currentUser.id)
        val isLocked = "group:${group.id}" in lockedChatKeys
        SoftGlassDialog(
            onDismissRequest = { actionGroup = null },
            title = { Text(group.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canRename) {
                        TextButton(onClick = {
                            renameGroupTarget = group
                            renameGroupText = group.name
                            actionGroup = null
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text("Đổi tên nhóm", modifier = Modifier.fillMaxWidth())
                        }
                    }
                    TextButton(onClick = { onTogglePinGroup(group); actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (group.pinned) "Bỏ ghim nhóm" else "Ghim nhóm lên đầu", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { onToggleMuteGroup(group); actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (group.muted) "Bật thông báo nhóm" else "Tắt thông báo nhóm", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { onToggleLockChat("group:${group.id}"); actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isLocked) "🔓 Mở khóa nhóm" else "🔒 Khóa nhóm bằng mã PIN", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { confirmClearTarget = "group" to group; actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Xóa tin nhắn (chỉ phía bạn)", color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { confirmLeaveGroup = group; actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Rời nhóm", color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionGroup = null }) { Text("Đóng") } }
        )
    }

    confirmClearTarget?.let { (kind, target) ->
        val label = if (kind == "dm") (target as Friend).displayName else (target as GroupInfo).name
        SoftGlassDialog(
            onDismissRequest = { confirmClearTarget = null },
            title = { Text("Xóa tin nhắn?") },
            text = { Text("Lịch sử đoạn chat với \"$label\" sẽ chỉ bị xóa trên máy bạn. Người khác vẫn giữ nguyên.") },
            confirmButton = {
                TextButton(onClick = {
                    if (kind == "dm") onClearDmMessages(target as Friend)
                    else onClearGroupMessages(target as GroupInfo)
                    confirmClearTarget = null
                }) { Text("Xóa", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClearTarget = null }) { Text("Hủy") } }
        )
    }

    confirmLeaveGroup?.let { group ->
        SoftGlassDialog(
            onDismissRequest = { confirmLeaveGroup = null },
            title = { Text("Rời nhóm \"${group.name}\"?") },
            text = { Text("Bạn sẽ không còn nhận tin nhắn từ nhóm này. Nếu bạn là trưởng nhóm, quyền trưởng nhóm sẽ được chuyển cho thành viên khác.") },
            confirmButton = {
                TextButton(onClick = { onLeaveGroup(group); confirmLeaveGroup = null }) {
                    Text("Rời nhóm", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmLeaveGroup = null }) { Text("Hủy") } }
        )
    }

    renameGroupTarget?.let { group ->
        SoftGlassDialog(
            onDismissRequest = { renameGroupTarget = null },
            title = { Text("Đổi tên nhóm") },
            text = {
                OutlinedTextField(shape = SoftGlassFieldShape, 
                    value = renameGroupText,
                    onValueChange = { renameGroupText = it },
                    label = { Text("Tên nhóm mới") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameGroupText.trim().isNotEmpty(),
                    onClick = { onRenameGroup(group, renameGroupText.trim()); renameGroupTarget = null }
                ) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { renameGroupTarget = null }) { Text("Hủy") } }
        )
    }

    if (showPlusMenu) {
        SoftGlassDialog(
            onDismissRequest = { showPlusMenu = false },
            title = { Text("Bắt đầu mới") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = zc.glassSurfaceAlt,
                        border = BorderStroke(1.dp, zc.glassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showPlusMenu = false
                                addDialogInitialUsername = ""
                                showAddDialog = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.PersonAdd, null, tint = zc.accentText)
                            Column {
                                Text("Tìm & kết bạn", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Kết nối qua @username", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = zc.glassSurfaceAlt,
                        border = BorderStroke(1.dp, zc.glassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showPlusMenu = false
                                onOpenGroups()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.Group, null, tint = zc.accentText)
                            Column {
                                Text("Nhóm chat & Tạo nhóm", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Quản lý hoặc lập nhóm mới", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPlusMenu = false }) { Text("Đóng") } }
        )
    }

    if (showAddDialog) {
        SearchAndAddFriendDialog(
            onDismiss = { showAddDialog = false },
            initialQuery = addDialogInitialUsername,
            resolveFileUrl = resolveFileUrl,
            onSearchUsers = onSearchUsers,
            onAddFriend = { uname -> onAddFriendByUsername(uname) }
        )
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FriendRow(
    friend: Friend,
    isTyping: Boolean = false,
    typingMode: String = "typing",
    avatarUrl: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val zc = LocalZagerColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(20.dp),
        color = if (friend.pinned || friend.unreadCount > 0) zc.glassSurface else Color.Transparent,
        border = if (friend.pinned || friend.unreadCount > 0) BorderStroke(1.dp, zc.glassBorder) else null
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AvatarBadge(name = friend.displayName, color = Color(friend.avatarColor), sizeDp = 48, avatarUrl = avatarUrl)
            if (friend.isOnline) {
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(zc.online)
                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                        .align(Alignment.BottomEnd)
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = (if (friend.pinned) "📌 " else "") + friend.displayName + (if (friend.muted) " 🔕" else ""),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (friend.unreadCount > 0) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (!friend.isOnline && friend.lastSeenAt != null) formatLastSeenVi(friend.lastSeenAt) else FileUtils.formatTimeShort(friend.lastMessageTime),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (friend.unreadCount > 0) zc.accentText else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = when {
                        isTyping && typingMode == "recording" -> "🎙️ Đang ghi âm..."
                        isTyping -> "Đang nhập..."
                        else -> friend.lastMessage
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isTyping) zc.accentText else if (friend.unreadCount > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isTyping || friend.unreadCount > 0) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (friend.unreadCount > 0) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(zc.accentBrush)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (friend.unreadCount > 99) "99+" else friend.unreadCount.toString(),
                            color = zc.onAccent,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GroupConversationRow(
    group: GroupInfo,
    avatarUrl: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val zc = LocalZagerColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(20.dp),
        color = if (group.pinned) zc.glassSurface else Color.Transparent,
        border = if (group.pinned) BorderStroke(1.dp, zc.glassBorder) else null
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarBadge(name = group.name, color = Color(0xFFA78BFA), sizeDp = 48, avatarUrl = avatarUrl)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(999.dp), color = zc.accentSoft) {
                        Text(
                            text = "Nhóm",
                            style = MaterialTheme.typography.labelSmall,
                            color = zc.accentText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = (if (group.pinned) "📌 " else "") + group.name + (if (group.muted) " 🔕" else ""),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = FileUtils.formatTimeShort(group.lastMessageTime),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = group.lastMessage.ifBlank { "${group.members.size} thành viên" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    }
}

@Composable
fun AvatarBadge(
    name: String,
    color: Color,
    sizeDp: Int,
    avatarUrl: String? = null
) {
    val initials = remember(name) {
        val parts = name.trim().split(" ").filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}".uppercase()
            parts.isNotEmpty() -> parts.first().take(2).uppercase()
            else -> "Z"
        }
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.2f))
            .border(1.dp, color.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = (sizeDp * 0.36f).sp
        )
        if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        }
    }
}

@Composable
private fun SearchAndAddFriendDialog(
    onDismiss: () -> Unit,
    initialQuery: String,
    resolveFileUrl: (String) -> String,
    onSearchUsers: suspend (String) -> Result<List<SearchUserResult>>,
    onAddFriend: suspend (String) -> Result<com.zager.app.data.AddFriendResult>
) {
    val scope = rememberCoroutineScope()
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<SearchUserResult>>(emptyList()) }
    var statusText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(250)
        val res = onSearchUsers(q)
        res.onSuccess { results = it }
            .onFailure { statusText = it.message }
    }

    SoftGlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tìm bạn bè trên Zager") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; statusText = null },
                    label = { Text("Nhập tên hoặc @username") },
                    singleLine = true,
                    shape = SoftGlassFieldShape,
                    modifier = Modifier.fillMaxWidth()
                )
                if (statusText != null) {
                    Text(
                        text = statusText ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (query.trim().isEmpty()) {
                    Text(
                        text = "Nhập tên hoặc @username để tìm bạn bè.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (results.isEmpty()) {
                    Text(
                        text = "Chưa tìm thấy tài khoản nào.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(results, key = { it.id }) { u ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarBadge(
                                    name = u.displayName,
                                    color = Color(u.avatarColor),
                                    sizeDp = 36,
                                    avatarUrl = u.avatarFileId?.let(resolveFileUrl)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(u.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(
                                        "@${u.username}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (u.isFriend) {
                                    Text("Đã là bạn", style = MaterialTheme.typography.labelSmall, color = Color(0xFF22C55E))
                                } else {
                                    TextButton(
                                        onClick = {
                                            scope.launch {
                                                val added = onAddFriend(u.username)
                                                added.onSuccess { res ->
                                                    statusText = res.message.ifBlank {
                                                        if (res.status == "PENDING") "Đã gửi lời mời kết bạn tới @${u.username}, đang chờ đồng ý"
                                                        else "Đã kết bạn với @${u.username}"
                                                    }
                                                    onSearchUsers(query).onSuccess { results = it }
                                                }.onFailure { statusText = it.message }
                                            }
                                        }
                                    ) { Text("Kết bạn") }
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
