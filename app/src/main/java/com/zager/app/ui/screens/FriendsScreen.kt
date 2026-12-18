package com.zager.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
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
    pendingReminderCount: Int,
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
    onAddFriendByUsername: suspend (String) -> Result<Friend>,
    onOpenReminders: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGroups: () -> Unit,
    onSearchMessages: suspend (String) -> Result<List<ChatMessage>>,
    onOpenCallHistory: () -> Unit,
    pendingAddUsername: String?,
    onConsumeScannedUsername: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var addDialogInitialUsername by remember { mutableStateOf("") }
    var unreadOnly by remember { mutableStateOf(false) }
    var attachmentsOnly by remember { mutableStateOf(false) }
    var messageResults by remember { mutableStateOf<List<ChatMessage>>(emptyList()) }
    var actionFriend by remember { mutableStateOf<Friend?>(null) }
    var actionGroup by remember { mutableStateOf<GroupInfo?>(null) }
    var confirmClearTarget by remember { mutableStateOf<Pair<String, Any>?>(null) }
    var confirmLeaveGroup by remember { mutableStateOf<GroupInfo?>(null) }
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
    val filteredFriends = remember(friends, searchQuery, unreadOnly, attachmentsOnly) {
        val q = searchQuery.trim()
        val matching = if (q.isEmpty()) friends
        else friends.filter {
            it.displayName.contains(q, ignoreCase = true) ||
                it.username.contains(q, ignoreCase = true)
        }
        matching.filter { (!unreadOnly || it.unreadCount > 0) && (!attachmentsOnly || it.lastMessageType in mediaTypes) }
    }
    val filteredGroups = remember(groups, searchQuery, unreadOnly, attachmentsOnly) {
        val q = searchQuery.trim()
        if (unreadOnly) return@remember emptyList()
        groups.filter { g ->
            (q.isEmpty() || g.name.contains(q, ignoreCase = true)) &&
                (!attachmentsOnly || g.lastMessageType in mediaTypes)
        }
    }
    val conversations = remember(filteredFriends, filteredGroups) {
        (filteredFriends.map { MainConversationItem.Direct(it) } + filteredGroups.map { MainConversationItem.Group(it) })
            .sortedWith(compareByDescending<MainConversationItem> { it.pinned }.thenByDescending { it.lastMessageTime })
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AvatarBadge(
                            name = currentUser.displayName,
                            color = Color(currentUser.avatarColor),
                            sizeDp = 36,
                            avatarUrl = currentUser.avatarFileId?.let(resolveFileUrl)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Zager",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (wsConnected) "@${currentUser.username} • Trực tuyến"
                                else "@${currentUser.username} • Đang kết nối...",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (wsConnected) Color(0xFF22C55E) else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onOpenCallHistory) { Icon(Icons.Rounded.Call, contentDescription = "Lịch sử cuộc gọi") }
                    IconButton(onClick = onOpenGroups) { Icon(Icons.Rounded.Group, contentDescription = "Nhóm chat") }
                    IconButton(onClick = onRefresh) {
                        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = "Làm mới")
                    }
                    IconButton(onClick = onOpenReminders) {
                        Box {
                            Icon(imageVector = Icons.Rounded.Notifications, contentDescription = "Nhắc nhở")
                            if (pendingReminderCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                        .align(Alignment.TopEnd)
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(imageVector = Icons.Rounded.Settings, contentDescription = "Cài đặt")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { addDialogInitialUsername = ""; showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(imageVector = Icons.Rounded.PersonAdd, contentDescription = "Tìm & kết bạn")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Tìm bạn bè, nhóm hoặc tin nhắn...") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = unreadOnly, onClick = { unreadOnly = !unreadOnly }, label = { Text("Chưa đọc") })
                FilterChip(selected = attachmentsOnly, onClick = { attachmentsOnly = !attachmentsOnly }, label = { Text("Có tệp") })
            }

            if (searchQuery.trim().length >= 2) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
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
                                    Text(message.content.ifBlank { message.fileName ?: "Tệp đính kèm" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(FileUtils.formatTimeShort(message.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                HorizontalDivider(Modifier.padding(start = 18.dp))
                            }
                        }
                    }
                }
            } else {
                Text(
                    text = "Trò chuyện (${conversations.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                )

                if (conversations.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Chưa có cuộc trò chuyện nào.\nNhấn nút + ở góc dưới để tìm @username kết bạn hoặc bấm biểu tượng Nhóm để tạo nhóm.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(conversations, key = { it.key }) { item ->
                            when (item) {
                                is MainConversationItem.Direct -> FriendRow(
                                    friend = item.friend,
                                    isTyping = item.friend.id in typingUsers,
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
                }
            }
        }
    }

    actionFriend?.let { friend ->
        AlertDialog(
            onDismissRequest = { actionFriend = null },
            title = { Text(friend.displayName) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onTogglePinFriend(friend); actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (friend.pinned) "Bỏ ghim cuộc trò chuyện" else "Ghim lên đầu danh sách", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { onToggleMuteFriend(friend); actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (friend.muted) "Bật lại thông báo" else "Tắt thông báo", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { confirmClearTarget = "dm" to friend; actionFriend = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Xóa tin nhắn (chỉ phía bạn)", color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionFriend = null }) { Text("Đóng") } }
        )
    }

    actionGroup?.let { group ->
        val canRename = canUserEditGroupInfo(group, currentUser.id)
        AlertDialog(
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
        AlertDialog(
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
        AlertDialog(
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
        AlertDialog(
            onDismissRequest = { renameGroupTarget = null },
            title = { Text("Đổi tên nhóm") },
            text = {
                OutlinedTextField(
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FriendRow(
    friend: Friend,
    isTyping: Boolean = false,
    avatarUrl: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AvatarBadge(name = friend.displayName, color = Color(friend.avatarColor), sizeDp = 50, avatarUrl = avatarUrl)
            if (friend.isOnline) {
                Box(
                    modifier = Modifier
                        .size(13.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF22C55E))
                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                        .align(Alignment.BottomEnd)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = (if (friend.pinned) "📌 " else "") + friend.displayName + (if (friend.muted) " 🔕" else ""),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (!friend.isOnline && friend.lastSeenAt != null) formatLastSeenVi(friend.lastSeenAt) else FileUtils.formatTimeShort(friend.lastMessageTime),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isTyping) "Đang nhập..." else friend.lastMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isTyping) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (friend.unreadCount > 0) {
                    Spacer(Modifier.width(6.dp))
                    Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.primary) {
                        Text(
                            text = if (friend.unreadCount > 99) "99+" else friend.unreadCount.toString(),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarBadge(name = group.name, color = Color(0xFFA78BFA), sizeDp = 50, avatarUrl = avatarUrl)
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            text = "Nhóm",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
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
    onAddFriend: suspend (String) -> Result<Friend>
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tìm bạn bè trên Zager") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; statusText = null },
                    label = { Text("Nhập tên hoặc @username") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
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
                                                added.onSuccess {
                                                    statusText = "Đã kết bạn với @${u.username}"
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
