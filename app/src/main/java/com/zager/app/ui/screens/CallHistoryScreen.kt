package com.zager.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zager.app.data.CallHistoryItem
import com.zager.app.data.Friend
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallHistoryScreen(history: List<CallHistoryItem>, friends: List<Friend>, onBack: () -> Unit, onCall: (Friend, Boolean) -> Unit) {
    SoftGlassBackdrop {
    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = { Text("Lịch sử cuộc gọi", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại") } }
            )
        }
    ) { padding ->
        if (history.isEmpty()) Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { Text("Chưa có cuộc gọi", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(12.dp)) {
            items(history, key = { it.id }) { item ->
                val friend = friends.firstOrNull { it.id == item.peerId }
                Row(Modifier.fillMaxWidth().clickable(enabled = friend != null) { friend?.let { onCall(it, item.isVideo) } }.padding(vertical = 12.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Call, contentDescription = null, tint = if (item.outcome == "COMPLETED") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.peerName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("${if (item.direction == "OUTGOING") "Đi" else "Đến"} • ${if (item.isVideo) "Video" else "Thoại"} • ${item.outcome.lowercase()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(item.endedAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${item.durationSeconds / 60}:${(item.durationSeconds % 60).toString().padStart(2, '0')}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (friend != null) {
                        IconButton(onClick = { onCall(friend, item.isVideo) }) {
                            Icon(Icons.Rounded.Call, contentDescription = "Gọi lại", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }
    }
}
