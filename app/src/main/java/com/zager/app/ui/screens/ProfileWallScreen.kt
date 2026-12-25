package com.zager.app.ui.screens

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.zager.app.data.ProfilePost
import com.zager.app.data.UserProfileWall
import com.zager.app.util.FileUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileWallScreen(
    currentUserId: String,
    profile: UserProfileWall?,
    isLoading: Boolean,
    resolveFileUrl: (String) -> String,
    onBack: () -> Unit,
    onChangeAvatar: (Uri) -> Unit,
    onChangeCover: (Uri) -> Unit,
    onUpdateBio: (String) -> Unit,
    onCreatePost: (mediaType: String, uri: Uri, caption: String) -> Unit,
    onDeletePost: (String) -> Unit,
    onToggleLike: (String) -> Unit,
    onAddComment: (postId: String, content: String) -> Unit,
    onDeleteComment: (postId: String, commentId: String) -> Unit = { _, _ -> },
    onOpenChat: (userId: String) -> Unit,
    onAddFriend: (username: String) -> Unit,
    onUnfriend: (userId: String) -> Unit = {},
    onRefresh: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val isMe = profile?.userId == currentUserId

    var showEditBio by remember { mutableStateOf(false) }
    var bioDraft by remember(profile?.bio) { mutableStateOf(profile?.bio ?: "") }
    var pendingPostUri by remember { mutableStateOf<Pair<String, Uri>?>(null) }
    var pendingPostCaption by remember { mutableStateOf("") }
    var activePostId by remember { mutableStateOf<String?>(null) }
    var pendingDeletePost by remember { mutableStateOf<ProfilePost?>(null) }
    var fullscreenMedia by remember { mutableStateOf<Pair<String, String>?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onChangeAvatar(uri)
    }
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onChangeCover(uri)
    }
    val postPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val kind = if (mime.startsWith("video/")) "VIDEO" else "IMAGE"
            pendingPostCaption = ""
            pendingPostUri = kind to uri
        }
    }

    val activePost: ProfilePost? = profile?.posts?.firstOrNull { it.id == activePostId }

    SoftGlassBackdrop {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                    ),
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Quay lại")
                        }
                    },
                    title = {
                        Text(
                            text = if (isMe) "Trang chủ của tôi" else (profile?.displayName ?: "Trang cá nhân"),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        ) { innerPadding ->
            if (isLoading && profile == null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SkeletonShimmerBox(Modifier.fillMaxWidth().height(175.dp), RoundedCornerShape(22.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SkeletonShimmerBox(Modifier.size(74.dp), RoundedCornerShape(999.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SkeletonShimmerBox(Modifier.width(150.dp).height(20.dp), RoundedCornerShape(8.dp))
                            SkeletonShimmerBox(Modifier.width(100.dp).height(14.dp), RoundedCornerShape(8.dp))
                        }
                    }
                    SkeletonShimmerBox(Modifier.fillMaxWidth().height(110.dp), RoundedCornerShape(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { SkeletonShimmerBox(Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(14.dp)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { SkeletonShimmerBox(Modifier.weight(1f).aspectRatio(1f), RoundedCornerShape(14.dp)) }
                    }
                }
            } else if (profile == null) {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    Text("Không tải được trang cá nhân", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val postRows = remember(profile.posts) { profile.posts.chunked(3) }
                androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                    isRefreshing = isLoading,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize().padding(innerPadding)
                ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp)
                ) {
                    item(key = "header") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            // Cover image
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(175.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        Brush.linearGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                                                Color(0xFF6366F1).copy(alpha = 0.40f)
                                            )
                                        )
                                    )
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                            ) {
                                if (!profile.coverFileId.isNullOrBlank()) {
                                    AsyncImage(
                                        model = resolveFileUrl(profile.coverFileId),
                                        contentDescription = "Ảnh bìa",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                if (isMe) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color.Black.copy(alpha = 0.55f),
                                        contentColor = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(10.dp)
                                            .clickable { coverPicker.launch(arrayOf("image/*")) }
                                    ) {
                                        Text("📷 Đổi ảnh bìa", fontSize = 12.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                                    }
                                }
                            }

                            // Avatar + Name row overlapping cover
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .offset(y = (-26).dp)
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .border(3.dp, MaterialTheme.colorScheme.background, CircleShape)
                                        .then(if (isMe) Modifier.clickable { avatarPicker.launch(arrayOf("image/*")) } else Modifier)
                                ) {
                                    AvatarBadge(
                                        name = profile.displayName,
                                        color = Color(profile.avatarColor),
                                        sizeDp = 78,
                                        avatarUrl = profile.avatarFileId?.let(resolveFileUrl)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                                    Text(
                                        text = profile.displayName,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "@${profile.username}" + if (profile.isOnline) " • Đang hoạt động" else "",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (profile.isOnline) Color(0xFF22C55E) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // Bio & Stats card
                            SoftGlassCard(
                                modifier = Modifier.fillMaxWidth().offset(y = (-12).dp),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = profile.bio.ifBlank { if (isMe) "Chưa có tiểu sử — chạm nút sửa để thêm" else "Chưa có tiểu sử" },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (profile.bio.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isMe) {
                                            IconButton(onClick = { bioDraft = profile.bio; showEditBio = true }, modifier = Modifier.size(32.dp)) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Sửa tiểu sử", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("${profile.postCount}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text("Bài đăng", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("${profile.friendCount}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                            Text("Bạn bè", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (isMe) {
                                            Button(
                                                shape = SoftGlassFieldShape,
                                                onClick = { postPicker.launch(arrayOf("image/*", "video/*")) },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Đăng ảnh / video")
                                            }
                                        } else {
                                            Button(
                                                shape = SoftGlassFieldShape,
                                                onClick = { onOpenChat(profile.userId) },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("💬 Nhắn tin")
                                            }
                                            var showConfirmUnfriend by remember { mutableStateOf(false) }
                                            if (!profile.isFriend) {
                                                OutlinedButton(
                                                    shape = SoftGlassFieldShape,
                                                    onClick = { onAddFriend(profile.username) },
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text("➕ Kết bạn")
                                                }
                                            } else {
                                                OutlinedButton(
                                                    shape = SoftGlassFieldShape,
                                                    onClick = { showConfirmUnfriend = true },
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text("Hủy kết bạn", color = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                            if (showConfirmUnfriend) {
                                                SoftGlassConfirmDialog(
                                                    title = "Hủy kết bạn với ${profile.displayName}?",
                                                    message = "Hai bạn sẽ không còn trong danh sách bạn bè. Lịch sử tin nhắn vẫn được giữ nguyên.",
                                                    confirmText = "Hủy kết bạn",
                                                    destructive = true,
                                                    onDismiss = { showConfirmUnfriend = false },
                                                    onConfirm = {
                                                        showConfirmUnfriend = false
                                                        onUnfriend(profile.userId)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Text(
                                text = "Bài đăng (${profile.posts.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                    }

                    if (profile.posts.isEmpty()) {
                        item(key = "empty_posts") {
                            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                Text("Chưa có ảnh hoặc video nào được đăng.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        items(postRows, key = { row -> row.joinToString("_") { it.id } }) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                row.forEach { post ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                                            .springPress { activePostId = post.id }
                                    ) {
                                        if (post.mediaType == "VIDEO") {
                                            val thumbUrl = post.thumbFileId?.let(resolveFileUrl)
                                            if (!thumbUrl.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = thumbUrl,
                                                    contentDescription = post.caption,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.Center)
                                                        .size(34.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.55f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                                }
                                            } else {
                                                VideoThumbnailPreview(
                                                    videoUrl = resolveFileUrl(post.fileId),
                                                    showCenterPlay = true,
                                                    showDurationBadge = true,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        } else {
                                            AsyncImage(
                                                model = resolveFileUrl(post.fileId),
                                                contentDescription = post.caption,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        if (post.likeCount > 0) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color.Black.copy(alpha = 0.55f),
                                                contentColor = Color.White,
                                                modifier = Modifier.align(Alignment.BottomStart).padding(5.dp)
                                            ) {
                                                Text("❤️ ${post.likeCount}", fontSize = 10.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                                            }
                                        }
                                    }
                                }
                                repeat(3 - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    // Edit Bio dialog
    if (showEditBio) {
        SoftGlassDialog(
            onDismissRequest = { showEditBio = false },
            title = { Text("✏️ Sửa tiểu sử (Bio)") },
            text = {
                OutlinedTextField(
                    shape = SoftGlassFieldShape,
                    value = bioDraft,
                    onValueChange = { if (it.length <= 300) bioDraft = it },
                    label = { Text("Giới thiệu ngắn về bạn (tối đa 300 ký tự)") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = { onUpdateBio(bioDraft.trim()); showEditBio = false }) { Text("Lưu") }
            },
            dismissButton = {
                TextButton(onClick = { showEditBio = false }) { Text("Hủy") }
            }
        )
    }

    // Create post caption dialog
    pendingPostUri?.let { (mediaType, uri) ->
        SoftGlassDialog(
            onDismissRequest = { pendingPostUri = null },
            title = { Text(if (mediaType == "VIDEO") "🎬 Đăng video mới" else "🖼️ Đăng ảnh mới") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        shape = SoftGlassFieldShape,
                        value = pendingPostCaption,
                        onValueChange = { if (it.length <= 500) pendingPostCaption = it },
                        label = { Text("Chú thích (tùy chọn)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cap = pendingPostCaption.trim()
                    pendingPostUri = null
                    onCreatePost(mediaType, uri, cap)
                }) { Text("Đăng ngay") }
            },
            dismissButton = {
                TextButton(onClick = { pendingPostUri = null }) { Text("Hủy") }
            }
        )
    }

    // Post Detail Dialog (Media + Like + Comments + Delete)
    activePost?.let { post ->
        var commentDraft by remember(post.id) { mutableStateOf("") }
        var heartTrigger by remember(post.id) { mutableIntStateOf(0) }
        val url = resolveFileUrl(post.fileId)
        val thumbUrl = post.thumbFileId?.let(resolveFileUrl)
        SoftGlassDialog(
            onDismissRequest = { activePostId = null },
            title = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (post.mediaType == "VIDEO") "🎬 Bài đăng Video" else "🖼️ Bài đăng Ảnh")
                    if (isMe) {
                        IconButton(onClick = { pendingDeletePost = post }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Xóa bài", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
            text = {
                Column(modifier = Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                            .pointerInput(post.id, post.likedByMe) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                        heartTrigger++
                                        if (!post.likedByMe) onToggleLike(post.id)
                                    },
                                    onTap = { fullscreenMedia = post.mediaType to url }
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
                                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                                }
                            } else {
                                VideoThumbnailPreview(
                                    videoUrl = url,
                                    showCenterPlay = true,
                                    showDurationBadge = true,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        } else {
                            AsyncImage(
                                model = url,
                                contentDescription = post.caption,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        HeartBurstBadge(triggerKey = heartTrigger)
                    }
                    if (post.caption.isNotBlank()) {
                        Text(post.caption, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(shape = SoftGlassFieldShape, onClick = {
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onToggleLike(post.id)
                        }) {
                            Text(if (post.likedByMe) "❤️ ${post.likeCount}" else "🤍 ${post.likeCount}")
                        }
                        TextButton(onClick = { fullscreenMedia = post.mediaType to url }) {
                            Text(if (post.mediaType == "VIDEO") "Xem & tua video" else "Phóng to ảnh")
                        }
                    }
                    HorizontalDivider()
                    Text("Bình luận (${post.comments.size})", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn(modifier = Modifier.heightIn(max = 120.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(post.comments, key = { it.id }) { cmt ->
                            val canDel = cmt.userId == currentUserId || profile?.userId == currentUserId
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ) {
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
                                            onClick = { onDeleteComment(post.id, cmt.id) }
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Xóa bình luận", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                                onAddComment(post.id, commentDraft.trim())
                                commentDraft = ""
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Gửi", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { activePostId = null }) { Text("Đóng") } }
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
                activePostId = null
            },
            onDismiss = { pendingDeletePost = null }
        )
    }

    // Fullscreen image / video viewer from Profile Wall
    fullscreenMedia?.let { (mediaType, url) ->
        val onSave: () -> Unit = {
            scope.launch {
                FileUtils.saveUrlToDownloads(
                    context, url,
                    if (mediaType == "VIDEO") "zager_post.mp4" else "zager_post.jpg",
                    if (mediaType == "VIDEO") "video/mp4" else "image/jpeg"
                ).onSuccess { Toast.makeText(context, "Đã lưu vào Downloads/Zager", Toast.LENGTH_SHORT).show() }
            }
        }
        if (mediaType == "VIDEO") {
            FullscreenVideoPlayerDialog(videoUrl = url, fileName = "zager_post.mp4", onDownload = onSave, onDismiss = { fullscreenMedia = null })
        } else {
            FullscreenImageViewerDialog(imageUrl = url, fileName = "Ảnh bài đăng", onDownload = onSave, onDismiss = { fullscreenMedia = null })
        }
    }
}
