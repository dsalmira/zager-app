package com.zager.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zager.app.data.Friend
import com.zager.app.data.GroupInfo
import com.zager.app.util.FileUtils

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GroupsScreen(
    currentUserId: String,
    groups: List<GroupInfo>,
    friends: List<Friend>,
    resolveFileUrl: (String) -> String,
    onBack: () -> Unit,
    onCreateGroup: (String, List<String>) -> Unit,
    onSelectGroup: (GroupInfo) -> Unit,
    onClearGroupMessages: (GroupInfo) -> Unit,
    onLeaveGroup: (GroupInfo) -> Unit,
    onRenameGroup: (GroupInfo, String) -> Unit,
    onTogglePinGroup: (GroupInfo) -> Unit,
    onToggleMuteGroup: (GroupInfo) -> Unit,
    lockedChatKeys: Set<String> = emptySet(),
    onToggleLockGroup: (String) -> Unit = {}
) {
    var creating by remember { mutableStateOf(false) }
    var actionGroup by remember { mutableStateOf<GroupInfo?>(null) }
    var confirmClear by remember { mutableStateOf<GroupInfo?>(null) }
    var confirmLeave by remember { mutableStateOf<GroupInfo?>(null) }
    var renameTarget by remember { mutableStateOf<GroupInfo?>(null) }
    var renameText by remember { mutableStateOf("") }

    SoftGlassBackdrop {
    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = { Text("Nhóm chat (${groups.size})", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại") } },
                actions = {
                    Box(
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .size(38.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(com.zager.app.ui.theme.LocalZagerColors.current.accentBrush)
                            .clickable { creating = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.GroupAdd, contentDescription = "Tạo nhóm", tint = com.zager.app.ui.theme.LocalZagerColors.current.onAccent, modifier = Modifier.size(20.dp))
                    }
                }
            )
        }
    ) { padding ->
        if (groups.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                ZagerEmptyState(
                    emoji = "👥",
                    title = "Chưa có nhóm chat",
                    subtitle = "Tạo nhóm và chọn bạn bè để trò chuyện, xem chung và chơi đố vui cùng nhau.",
                    actionLabel = "Tạo nhóm mới",
                    onAction = { creating = true }
                )
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(12.dp)) {
                items(groups, key = { it.id }) { group ->
                    val zc = com.zager.app.ui.theme.LocalZagerColors.current
                    val isLocked = "group:${group.id}" in lockedChatKeys
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .combinedClickable(
                                onClick = { onSelectGroup(group) },
                                onLongClick = { actionGroup = group }
                            ),
                        shape = RoundedCornerShape(20.dp),
                        color = zc.glassSurface,
                        border = androidx.compose.foundation.BorderStroke(1.dp, zc.glassBorder)
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            AvatarBadge(
                                name = group.name,
                                color = Color(0xFFA78BFA),
                                sizeDp = 46,
                                avatarUrl = group.avatarFileId?.let(resolveFileUrl)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        text = (if (group.pinned) "📌 " else "") + (if (isLocked) "🔒 " else "") + group.name + (if (group.muted) " 🔕" else ""),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = FileUtils.formatTimeShort(group.lastMessageTime),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = if (isLocked) "Tin nhắn nhóm đã khóa" else group.lastMessage.ifBlank { "${group.members.size} thành viên" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    actionGroup?.let { group ->
        val canRename = canUserEditGroupInfo(group, currentUserId)
        SoftGlassDialog(
            onDismissRequest = { actionGroup = null },
            title = { Text(group.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (canRename) {
                        TextButton(onClick = { renameTarget = group; renameText = group.name; actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                            Text("Đổi tên nhóm", modifier = Modifier.fillMaxWidth())
                        }
                    }
                    TextButton(onClick = { onTogglePinGroup(group); actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (group.pinned) "Bỏ ghim nhóm" else "Ghim nhóm lên đầu", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { onToggleMuteGroup(group); actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (group.muted) "Bật thông báo nhóm" else "Tắt thông báo nhóm", modifier = Modifier.fillMaxWidth())
                    }
                    val gLocked = "group:${group.id}" in lockedChatKeys
                    TextButton(onClick = { onToggleLockGroup("group:${group.id}"); actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (gLocked) "🔓 Mở khóa nhóm" else "🔒 Khóa nhóm bằng mã PIN", modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { confirmClear = group; actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Xóa tin nhắn (chỉ phía bạn)", color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(onClick = { confirmLeave = group; actionGroup = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Rời nhóm", color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionGroup = null }) { Text("Đóng") } }
        )
    }

    confirmClear?.let { group ->
        SoftGlassDialog(
            onDismissRequest = { confirmClear = null },
            title = { Text("Xóa tin nhắn?") },
            text = { Text("Lịch sử nhóm \"${group.name}\" sẽ chỉ bị xóa trên máy bạn. Thành viên khác vẫn giữ nguyên.") },
            confirmButton = {
                TextButton(onClick = { onClearGroupMessages(group); confirmClear = null }) {
                    Text("Xóa", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmClear = null }) { Text("Hủy") } }
        )
    }

    confirmLeave?.let { group ->
        SoftGlassDialog(
            onDismissRequest = { confirmLeave = null },
            title = { Text("Rời nhóm \"${group.name}\"?") },
            text = { Text("Bạn sẽ không còn nhận tin nhắn từ nhóm này.") },
            confirmButton = {
                TextButton(onClick = { onLeaveGroup(group); confirmLeave = null }) {
                    Text("Rời nhóm", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = null }) { Text("Hủy") } }
        )
    }

    renameTarget?.let { group ->
        SoftGlassDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Đổi tên nhóm") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("Tên nhóm mới") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.trim().isNotEmpty(),
                    onClick = { onRenameGroup(group, renameText.trim()); renameTarget = null }
                ) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Hủy") } }
        )
    }

    if (creating) {
        var name by remember { mutableStateOf("") }
        val selected = remember { mutableStateListOf<String>() }
        SoftGlassDialog(
            onDismissRequest = { creating = false },
            title = { Text("Tạo nhóm") },
            text = {
                Column(Modifier.heightIn(max = 420.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Tên nhóm") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    Text("Chọn thành viên", style = MaterialTheme.typography.labelLarge)
                    LazyColumn {
                        items(friends, key = { it.id }) { friend ->
                            Row(Modifier.fillMaxWidth().clickable { if (friend.id in selected) selected.remove(friend.id) else selected.add(friend.id) }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = friend.id in selected, onCheckedChange = { checked -> if (checked) selected.add(friend.id) else selected.remove(friend.id) })
                                Text(friend.displayName)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { if (name.isNotBlank()) { onCreateGroup(name.trim(), selected.toList()); creating = false } }) { Text("Tạo") } },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Hủy") } }
        )
    }
    }
}
