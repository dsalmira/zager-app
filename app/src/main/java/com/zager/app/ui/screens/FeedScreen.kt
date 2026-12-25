package com.zager.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.zager.app.data.FeedPost
import com.zager.app.util.FileUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(
    currentUserId: String,
    posts: List<FeedPost>,
    isLoading: Boolean,
    resolveFileUrl: (String) -> String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onToggleLike: (String) -> Unit,
    onAddComment: (postId: String, content: String) -> Unit,
    onDeletePost: (String) -> Unit,
    onDeleteComment: (postId: String, commentId: String) -> Unit = { _, _ -> }
) {
    val haptics = LocalHapticFeedback.current
    var fullscreenMedia by remember { mutableStateOf<Pair<String, String>?>(null) }
    var activeCommentPost by remember { mutableStateOf<FeedPost?>(null) }
    var pendingDeletePost by remember { mutableStateOf<FeedPost?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bảng tin bạn bè", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                    }
                }
            )
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isLoading && posts.isNotEmpty(),
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                isLoading && posts.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        repeat(3) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    SkeletonBox(Modifier.size(40.dp), cornerRadius = 20.dp)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SkeletonBox(Modifier.width(140.dp).height(14.dp))
                                        SkeletonBox(Modifier.width(90.dp).height(10.dp))
                                    }
                                }
                                SkeletonBox(Modifier.fillMaxWidth().height(210.dp), cornerRadius = 18.dp)
                            }
                        }
                    }
                }
                posts.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("📰 Chưa có bài đăng nào", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Khi bạn bè đăng ảnh/video lên Trang chủ, bài sẽ xuất hiện ở đây.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(posts, key = { it.id }) { post ->
                            var heartTrigger by remember(post.id) { mutableIntStateOf(0) }
                            val mediaUrl = resolveFileUrl(post.fileId)
                            val thumbUrl = post.thumbFileId?.let(resolveFileUrl)
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.clickable { onOpenProfile(post.userId) }
                                        ) {
                                            AvatarBadge(
                                                name = post.authorName,
                                                color = Color(post.authorAvatarColor),
                                                sizeDp = 38,
                                                avatarUrl = post.authorAvatarFileId?.let(resolveFileUrl)
                                            )
                                            Column {
                                                Text(post.authorName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                                Text(FileUtils.formatTimeShort(post.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        if (post.userId == currentUserId) {
                                            IconButton(onClick = { pendingDeletePost = post }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Rounded.Delete, contentDescription = "Xóa bài", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(230.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(Color.Black)
                                            .pointerInput(post.id, post.likedByMe) {
                                                detectTapGestures(
                                                    onDoubleTap = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        heartTrigger++
                                                        if (!post.likedByMe) onToggleLike(post.id)
                                                    },
                                                    onTap = { fullscreenMedia = post.mediaType to mediaUrl }
                                                )
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (post.mediaType == "VIDEO") {
                                            if (!thumbUrl.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = thumbUrl,
                                                    contentDescription = post.caption,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Box(
                                                    modifier = Modifier.size(54.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text("▶", color = Color.White)
                                                }
                                            } else {
                                                VideoThumbnailPreview(
                                                    videoUrl = mediaUrl,
                                                    showCenterPlay = true,
                                                    showDurationBadge = true,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        } else {
                                            AsyncImage(
                                                model = mediaUrl,
                                                contentDescription = post.caption,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        HeartBurstBadge(triggerKey = heartTrigger)
                                    }

                                    if (post.caption.isNotBlank()) {
                                        Text(post.caption, style = MaterialTheme.typography.bodyMedium)
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = if (post.likedByMe) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                                            modifier = Modifier.springPress {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onToggleLike(post.id)
                                            }
                                        ) {
                                            Text(
                                                text = if (post.likedByMe) "❤️ ${post.likeCount}" else "🤍 ${post.likeCount}",
                                                style = MaterialTheme.typography.labelMedium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                                            modifier = Modifier.springPress { activeCommentPost = post }
                                        ) {
                                            Text(
                                                text = "💬 ${post.comments.size}",
                                                style = MaterialTheme.typography.labelMedium,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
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

    activeCommentPost?.let { post ->
        val freshPost = posts.firstOrNull { it.id == post.id } ?: post
        var commentDraft by remember(freshPost.id) { mutableStateOf("") }
        SoftGlassDialog(
            onDismissRequest = { activeCommentPost = null },
            title = { Text("Bình luận • ${freshPost.authorName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyColumn(modifier = Modifier.heightIn(max = 200.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (freshPost.comments.isEmpty()) {
                            item { Text("Chưa có bình luận nào.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        } else {
                            items(freshPost.comments, key = { it.id }) { cmt ->
                                val canDel = cmt.userId == currentUserId || freshPost.userId == currentUserId
                                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(cmt.displayName, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                            Text(cmt.content, style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (canDel) {
                                            IconButton(
                                                modifier = Modifier.size(28.dp),
                                                onClick = { onDeleteComment(freshPost.id, cmt.id) }
                                            ) {
                                                Icon(Icons.Rounded.Delete, contentDescription = "Xóa bình luận", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            shape = SoftGlassFieldShape,
                            value = commentDraft,
                            onValueChange = { commentDraft = it },
                            placeholder = { Text("Viết bình luận...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            enabled = commentDraft.isNotBlank(),
                            onClick = {
                                onAddComment(freshPost.id, commentDraft.trim())
                                commentDraft = ""
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Gửi")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { activeCommentPost = null }) { Text("Đóng") } }
        )
    }

    pendingDeletePost?.let { post ->
        SoftGlassConfirmDialog(
            title = "Xóa bài đăng này?",
            message = "Bài đăng sẽ bị xóa vĩnh viễn và không thể hoàn tác.",
            confirmText = "Xóa bài",
            previewUrl = (post.thumbFileId ?: post.fileId).let(resolveFileUrl),
            isVideoPreview = post.mediaType == "VIDEO",
            onConfirm = {
                onDeletePost(post.id)
                pendingDeletePost = null
            },
            onDismiss = { pendingDeletePost = null }
        )
    }

    fullscreenMedia?.let { (type, url) ->
        if (type == "VIDEO") {
            FullscreenVideoPlayerDialog(videoUrl = url, fileName = "zager_feed.mp4", onDownload = {}, onDismiss = { fullscreenMedia = null })
        } else {
            FullscreenImageViewerDialog(imageUrl = url, fileName = "Ảnh bảng tin", onDownload = {}, onDismiss = { fullscreenMedia = null })
        }
    }
}
