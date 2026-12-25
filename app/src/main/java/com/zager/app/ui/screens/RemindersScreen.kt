package com.zager.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.zager.app.data.FriendRequestItem
import com.zager.app.data.NotificationItem
import com.zager.app.util.FileUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    notifications: List<NotificationItem> = emptyList(),
    incomingRequests: List<FriendRequestItem> = emptyList(),
    outgoingRequests: List<FriendRequestItem> = emptyList(),
    resolveFileUrl: (String) -> String = { it },
    onRefreshNotifications: () -> Unit = {},
    onMarkAllNotificationsRead: () -> Unit = {},
    onDeleteNotification: (String) -> Unit = {},
    onNotificationClick: (NotificationItem) -> Unit = {},
    onRespondFriendRequest: (requestId: String, accept: Boolean) -> Unit = { _, _ -> },
    onCancelFriendRequest: (requestId: String) -> Unit = {},
    onBack: () -> Unit
) {
    val unreadCount = remember(notifications) { notifications.count { !it.isRead } }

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
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(imageVector = Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                        }
                    },
                    title = {
                        Text(
                            if (unreadCount > 0) "Thông báo ($unreadCount)" else "Thông báo",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    actions = {
                        if (unreadCount > 0) {
                            IconButton(onClick = onMarkAllNotificationsRead) {
                                Icon(Icons.Rounded.DoneAll, contentDescription = "Đọc tất cả", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = onRefreshNotifications) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Làm mới")
                        }
                    }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                ActivityNotificationsList(
                    notifications = notifications,
                    incomingRequests = incomingRequests,
                    outgoingRequests = outgoingRequests,
                    resolveFileUrl = resolveFileUrl,
                    onNotificationClick = onNotificationClick,
                    onDeleteNotification = onDeleteNotification,
                    onRespondFriendRequest = onRespondFriendRequest,
                    onCancelFriendRequest = onCancelFriendRequest
                )
            }
        }
    }
}

@Composable
private fun ActivityNotificationsList(
    notifications: List<NotificationItem>,
    incomingRequests: List<FriendRequestItem>,
    outgoingRequests: List<FriendRequestItem>,
    resolveFileUrl: (String) -> String,
    onNotificationClick: (NotificationItem) -> Unit,
    onDeleteNotification: (String) -> Unit,
    onRespondFriendRequest: (String, Boolean) -> Unit,
    onCancelFriendRequest: (String) -> Unit
) {
    if (notifications.isEmpty() && incomingRequests.isEmpty() && outgoingRequests.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsNone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(46.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Chưa có thông báo mới.\nBài đăng, tim, bình luận, story, cảm xúc và lời mời kết bạn sẽ hiện ở đây.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (incomingRequests.isNotEmpty()) {
            item(key = "hdr_incoming") {
                Text(
                    "Lời mời kết bạn (${incomingRequests.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }
            items(incomingRequests, key = { "in_${it.id}" }) { req ->
                FriendRequestCard(
                    item = req,
                    resolveFileUrl = resolveFileUrl,
                    onAccept = { onRespondFriendRequest(req.id, true) },
                    onDecline = { onRespondFriendRequest(req.id, false) },
                    onCancel = null
                )
            }
        }

        if (outgoingRequests.isNotEmpty()) {
            item(key = "hdr_outgoing") {
                Text(
                    "Đã gửi lời mời (${outgoingRequests.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
            items(outgoingRequests, key = { "out_${it.id}" }) { req ->
                FriendRequestCard(
                    item = req,
                    resolveFileUrl = resolveFileUrl,
                    onAccept = null,
                    onDecline = null,
                    onCancel = { onCancelFriendRequest(req.id) }
                )
            }
        }

        if (notifications.isNotEmpty()) {
            item(key = "hdr_activity") {
                Text(
                    "Hoạt động gần đây",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )
            }
            items(notifications, key = { "n_${it.id}" }) { n ->
                val badgeEmoji = when (n.type) {
                    "POST_LIKE" -> "❤️"
                    "POST_COMMENT" -> "💬"
                    "NEW_POST" -> "📰"
                    "NEW_STORY" -> "✨"
                    "NOTE_REACTION" -> "💭"
                    "STORY_REACTION" -> "😍"
                    "FRIEND_REQUEST" -> "👋"
                    "FRIEND_ACCEPTED" -> "🤝"
                    else -> "🔔"
                }
                val isPendingReq = n.type == "FRIEND_REQUEST" && n.requestStatus == "PENDING" && !n.targetId.isNullOrBlank()
                SoftGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .springPress { onNotificationClick(n) },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (!n.isRead) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(modifier = Modifier.size(46.dp)) {
                            val avatarUrl = n.actorAvatarFileId?.let(resolveFileUrl)
                            if (!avatarUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = avatarUrl,
                                    contentDescription = n.actorName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp).clip(CircleShape)
                                )
                            } else {
                                AvatarBadge(name = n.actorName, color = Color(n.actorAvatarColor.toInt()), sizeDp = 44)
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(badgeEmoji, fontSize = 11.sp)
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(n.actorName) }
                                    append(" ")
                                    append(n.body)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = FileUtils.formatTimeShort(n.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (!n.isRead) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (isPendingReq) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { onRespondFriendRequest(n.targetId!!, true) },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) { Text("Chấp nhận", fontSize = 12.sp) }
                                    OutlinedButton(
                                        onClick = { onRespondFriendRequest(n.targetId!!, false) },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) { Text("Từ chối", fontSize = 12.sp) }
                                }
                            } else if (n.type == "FRIEND_REQUEST" && n.requestStatus == "ACCEPTED") {
                                Text(
                                    "Đã trở thành bạn bè",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else if (n.type == "FRIEND_REQUEST" && n.requestStatus == "DECLINED") {
                                Text(
                                    "Đã từ chối",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!n.isRead) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp, end = 2.dp)
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                        IconButton(onClick = { onDeleteNotification(n.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Xóa", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendRequestCard(
    item: FriendRequestItem,
    resolveFileUrl: (String) -> String,
    onAccept: (() -> Unit)?,
    onDecline: (() -> Unit)?,
    onCancel: (() -> Unit)?
) {
    SoftGlassCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val avatarUrl = item.avatarFileId?.let(resolveFileUrl)
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(44.dp).clip(CircleShape)
                )
            } else {
                AvatarBadge(name = item.displayName, color = Color(item.avatarColor.toInt()), sizeDp = 44)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.displayName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${item.username} • ${FileUtils.formatTimeShort(item.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (onAccept != null && onDecline != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onAccept,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp)
                        ) { Text("Chấp nhận", fontSize = 12.sp) }
                        OutlinedButton(
                            onClick = onDecline,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                        ) { Text("Từ chối", fontSize = 12.sp) }
                    }
                }
            }
            if (onCancel != null) {
                OutlinedButton(
                    onClick = onCancel,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp)
                ) { Text("Hủy", fontSize = 12.sp) }
            }
        }
    }
}
