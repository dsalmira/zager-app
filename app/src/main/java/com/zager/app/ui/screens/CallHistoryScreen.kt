package com.zager.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zager.app.data.CallHistoryItem
import com.zager.app.data.Friend
import com.zager.app.ui.theme.LocalZagerColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallHistoryScreen(
    history: List<CallHistoryItem>,
    friends: List<Friend>,
    onBack: () -> Unit,
    onCall: (Friend, Boolean) -> Unit
) {
    val zc = LocalZagerColors.current
    var missedOnly by remember { mutableStateOf(false) }
    val missedCount = remember(history) {
        history.count { !it.outcome.equals("COMPLETED", ignoreCase = true) && it.direction.equals("INCOMING", ignoreCase = true) }
    }
    val visibleHistory = remember(history, missedOnly) {
        if (!missedOnly) history
        else history.filter { !it.outcome.equals("COMPLETED", ignoreCase = true) && it.direction.equals("INCOMING", ignoreCase = true) }
    }

    SoftGlassBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    title = {
                        Text(
                            "Cuộc gọi",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !missedOnly,
                        onClick = { missedOnly = false },
                        shape = RoundedCornerShape(999.dp),
                        label = { Text("Tất cả (${history.size})") }
                    )
                    FilterChip(
                        selected = missedOnly,
                        onClick = { missedOnly = !missedOnly },
                        shape = RoundedCornerShape(999.dp),
                        label = { Text("Cuộc gọi nhỡ ($missedCount)") }
                    )
                }

                if (visibleHistory.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ZagerEmptyState(
                            emoji = if (missedOnly) "✅" else "📞",
                            title = if (missedOnly) "Không có cuộc gọi nhỡ" else "Chưa có cuộc gọi nào",
                            subtitle = if (missedOnly) "Bạn đã bắt kịp mọi cuộc gọi." else "Lịch sử gọi thoại và gọi video HD sẽ hiển thị tại đây."
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(visibleHistory, key = { it.id }) { item ->
                            val friend = friends.firstOrNull { it.id == item.peerId }
                            val isCompleted = item.outcome.equals("COMPLETED", ignoreCase = true)
                            val isOutgoing = item.direction.equals("OUTGOING", ignoreCase = true)
                            val dirIcon = when {
                                !isCompleted && !isOutgoing -> Icons.Rounded.CallMissed
                                isOutgoing -> Icons.Rounded.CallMade
                                else -> Icons.Rounded.CallReceived
                            }
                            val statusColor = if (!isCompleted && !isOutgoing) zc.danger else if (isCompleted) zc.online else MaterialTheme.colorScheme.onSurfaceVariant

                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = zc.glassSurface,
                                border = BorderStroke(1.dp, zc.glassBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable(enabled = friend != null) { friend?.let { onCall(it, item.isVideo) } }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AvatarBadge(
                                        name = item.peerName,
                                        color = friend?.let { Color(it.avatarColor) } ?: zc.accent,
                                        sizeDp = 44
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = item.peerName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = if (!isCompleted && !isOutgoing) zc.danger else MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(dirIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(14.dp))
                                            Text(
                                                text = "${if (isOutgoing) "Đi" else "Đến"} · ${if (item.isVideo) "Video" else "Thoại"} · ${item.durationSeconds / 60}:${(item.durationSeconds % 60).toString().padStart(2, '0')}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.End,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(item.endedAt)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = zc.subtleText
                                        )
                                        if (friend != null) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(zc.accentSoft)
                                                    .clickable { onCall(friend, item.isVideo) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = if (item.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                                    contentDescription = "Gọi lại",
                                                    tint = zc.accentText,
                                                    modifier = Modifier.size(18.dp)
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
    }
}
