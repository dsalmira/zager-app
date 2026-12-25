package com.zager.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.Image
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zager.app.data.AccentPreset
import com.zager.app.data.AppSettings
import com.zager.app.data.ZagerThemeMode
import com.zager.app.data.UserAccount
import com.zager.app.ui.theme.LocalZagerColors
import com.zager.app.data.StoredFileItem
import com.zager.app.data.DeviceSession
import com.zager.app.data.BlockedUser
import com.zager.app.data.ServerAppConfig
import com.zager.app.util.FileUtils
import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentUser: UserAccount,
    settings: AppSettings,
    resolveFileUrl: (String) -> String = { "" },
    onChangeAvatar: (Uri) -> Unit = {},
    onRemoveAvatar: () -> Unit = {},
    onBack: () -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onSelectThemeMode: (ZagerThemeMode) -> Unit = { onToggleDarkMode(it.isDark) },
    onOpenMyProfile: () -> Unit = {},
    onSelectAccent: (AccentPreset) -> Unit,
    onSelectChatFontSize: (String) -> Unit = {},
    onApproveQrLogin: suspend (String) -> Result<Unit> = { Result.failure(Exception("Chưa hỗ trợ")) },
    onToggleNotifications: (Boolean) -> Unit,
    searchable: Boolean,
    allowFriendAdd: Boolean,
    onPrivacyChange: (Boolean, Boolean) -> Unit,
    appLockEnabled: Boolean,
    onSetAppPin: (String) -> Unit,
    onVerifyAppPin: (String) -> Boolean = { true },
    hasChatLockPin: Boolean = false,
    onVerifyChatLockPin: (String) -> Boolean = { true },
    onChangeChatLockPin: (String) -> Unit = {},
    onBackupExport: (Uri) -> Unit,
    onBackupImport: (Uri) -> Unit,
    storedFiles: List<StoredFileItem>,
    onRefreshStoredFiles: () -> Unit,
    onDeleteStoredFile: (StoredFileItem) -> Unit,
    devices: List<DeviceSession>,
    onRefreshDevices: () -> Unit,
    onRevokeDevice: (DeviceSession) -> Unit,
    blockedUsers: List<BlockedUser>,
    onRefreshBlockedUsers: () -> Unit,
    onUnblockUser: (BlockedUser) -> Unit,
    currentVersionName: String = "",
    currentVersionCode: Int = 0,
    serverConfig: ServerAppConfig? = null,
    onCheckForUpdate: () -> Unit = {},
    onOpenUpdateDialog: () -> Unit = {},
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    var currentPin by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var oldChatPin by remember { mutableStateOf("") }
    var newChatPin by remember { mutableStateOf("") }
    var newChatPinConfirm by remember { mutableStateOf("") }
    var showStorageManager by remember { mutableStateOf(false) }
    var filePendingDelete by remember { mutableStateOf<StoredFileItem?>(null) }
    var showDevices by remember { mutableStateOf(false) }
    var showBlockedUsers by remember { mutableStateOf(false) }
    var showQr by remember { mutableStateOf(false) }
    val pickAvatarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onChangeAvatar)
    }
    val qrBitmap = remember(currentUser.username) {
        runCatching {
            val matrix = MultiFormatWriter().encode("zager://user/${currentUser.username}", BarcodeFormat.QR_CODE, 640, 640)
            Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).apply {
                for (y in 0 until 640) for (x in 0 until 640) setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }.getOrNull()
    }
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result.values.count { it }
        Toast.makeText(context, "Đã cấp $granted/${result.size} quyền", Toast.LENGTH_SHORT).show()
    }
    val saveBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(onBackupExport) }
    val loadBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(onBackupImport) }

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
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = { Text("Cá nhân", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            androidx.compose.material3.Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = Color.Transparent,
                border = androidx.compose.foundation.BorderStroke(1.dp, zc.accent.copy(alpha = 0.30f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            androidx.compose.ui.graphics.Brush.linearGradient(
                                listOf(zc.accentSoft, zc.glassSurface)
                            )
                        )
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .border(2.dp, zc.accentBrush, CircleShape)
                                .padding(3.dp)
                                .clickable { pickAvatarLauncher.launch(arrayOf("image/*")) }
                        ) {
                            AvatarBadge(
                                name = currentUser.displayName,
                                color = Color(currentUser.avatarColor),
                                sizeDp = 58,
                                avatarUrl = currentUser.avatarFileId?.let(resolveFileUrl)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(currentUser.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("@${currentUser.username}", style = MaterialTheme.typography.bodySmall, color = zc.accentText)
                            Text(currentUser.bio.ifBlank { "Đang sử dụng Zager v14" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ZagerGradientButton(
                            text = "Tường cá nhân",
                            onClick = onOpenMyProfile,
                            height = 40.dp,
                            cornerRadius = 999.dp,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { pickAvatarLauncher.launch(arrayOf("image/*")) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text("Đổi ảnh")
                        }
                        if (!currentUser.avatarFileId.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = onRemoveAvatar,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Xóa")
                            }
                        }
                    }
                }
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("🔒 Khóa ứng dụng", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(if (appLockEnabled) "Đang bật khóa bằng mã PIN — cần nhập PIN cũ để tắt hoặc đổi" else "Đặt mã PIN để khóa Zager khi rời ứng dụng", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (appLockEnabled) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(shape = SoftGlassFieldShape, value = currentPin, onValueChange = { currentPin = it.filter(Char::isDigit).take(8) }, label = { Text("Mã PIN hiện tại") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(shape = SoftGlassFieldShape, value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8) }, label = { Text(if (appLockEnabled) "Mã PIN mới 4–8 số (để trống để tắt)" else "Mã PIN 4–8 số") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (pin.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(shape = SoftGlassFieldShape, value = pinConfirm, onValueChange = { pinConfirm = it.filter(Char::isDigit).take(8) }, label = { Text("Nhập lại mã PIN mới") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(shape = SoftGlassFieldShape, onClick = {
                        if (appLockEnabled && !onVerifyAppPin(currentPin)) {
                            Toast.makeText(context, "Mã PIN hiện tại không đúng", Toast.LENGTH_SHORT).show()
                            return@OutlinedButton
                        }
                        if (pin.isBlank()) {
                            if (appLockEnabled) {
                                onSetAppPin("")
                                currentPin = ""; pin = ""; pinConfirm = ""
                            }
                        } else if (pin.length >= 4 && pin == pinConfirm) {
                            onSetAppPin(pin)
                            currentPin = ""; pin = ""; pinConfirm = ""
                        } else {
                            Toast.makeText(context, "PIN mới phải có 4–8 số và hai lần nhập phải trùng nhau", Toast.LENGTH_SHORT).show()
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (pin.isBlank() && appLockEnabled) "Tắt khóa PIN" else "Lưu mã PIN") }
                }
            }

            if (hasChatLockPin) {
                SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("🔐 Đổi mã PIN khóa đoạn chat", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("Cần nhập đúng PIN đoạn chat hiện tại để đổi sang PIN mới", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(shape = SoftGlassFieldShape, value = oldChatPin, onValueChange = { oldChatPin = it.filter(Char::isDigit).take(6) }, label = { Text("Mã PIN đoạn chat hiện tại") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(shape = SoftGlassFieldShape, value = newChatPin, onValueChange = { newChatPin = it.filter(Char::isDigit).take(6) }, label = { Text("Mã PIN đoạn chat mới (4–6 số)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(shape = SoftGlassFieldShape, value = newChatPinConfirm, onValueChange = { newChatPinConfirm = it.filter(Char::isDigit).take(6) }, label = { Text("Nhập lại mã PIN mới") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(shape = SoftGlassFieldShape, onClick = {
                            if (!onVerifyChatLockPin(oldChatPin)) {
                                Toast.makeText(context, "PIN đoạn chat hiện tại không đúng", Toast.LENGTH_SHORT).show()
                            } else if (newChatPin.length < 4 || newChatPin != newChatPinConfirm) {
                                Toast.makeText(context, "PIN mới phải có 4–6 số và trùng khớp", Toast.LENGTH_SHORT).show()
                            } else {
                                onChangeChatLockPin(newChatPin)
                                oldChatPin = ""; newChatPin = ""; newChatPinConfirm = ""
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Đổi PIN đoạn chat") }
                    }
                }
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Giao diện & Màu chủ đạo", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Chế độ nền", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ZagerThemeMode.entries.forEach { mode ->
                            val selected = settings.themeMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) zc.accentBrush else androidx.compose.ui.graphics.SolidColor(zc.glassSurfaceAlt))
                                    .border(1.dp, if (selected) Color.Transparent else zc.glassBorder, RoundedCornerShape(14.dp))
                                    .clickable { haptics.tap(); onSelectThemeMode(mode) }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.labelVi,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) zc.onAccent else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Màu chủ đạo: ${settings.accentPreset.labelVi}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        AccentPreset.entries.forEach { preset ->
                            val selected = preset == settings.accentPreset
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(Color(preset.colorHex), Color(preset.gradientEndHex))
                                        )
                                    )
                                    .then(if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                    .clickable { haptics.tap(); onSelectAccent(preset) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(imageVector = Icons.Rounded.Check, contentDescription = preset.labelVi, tint = Color(0xFF061318), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Cỡ chữ tin nhắn", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("small" to "Nhỏ", "medium" to "Vừa", "large" to "Lớn").forEach { (key, label) ->
                            androidx.compose.material3.FilterChip(
                                selected = settings.chatFontSize == key,
                                onClick = { onSelectChatFontSize(key) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            var showQrWebLogin by remember { mutableStateOf(false) }
            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Đăng nhập Zager Web nhanh (QR)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Quét hoặc nhập mã QR trên Zager Web để đăng nhập ngay không cần mật khẩu.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(shape = SoftGlassFieldShape, onClick = { showQrWebLogin = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("📷 Quét mã QR đăng nhập Web")
                    }
                }
            }
            if (showQrWebLogin) {
                QrWebLoginDialog(onApproveCode = onApproveQrLogin, onDismiss = { showQrWebLogin = false })
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Quyền riêng tư", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingSwitchRow("Cho phép tìm thấy tài khoản", "Ẩn tài khoản khỏi kết quả tìm kiếm", searchable) { onPrivacyChange(it, allowFriendAdd) }
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingSwitchRow("Nhận lời mời kết bạn", "Người khác có thể thêm bạn bằng username", allowFriendAdd) { onPrivacyChange(searchable, it) }
                }
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Sao lưu & khôi phục", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Xuất lịch sử tin nhắn và tùy chọn chat thành tệp JSON.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { saveBackupLauncher.launch("zager-backup-${System.currentTimeMillis()}.json") }, modifier = Modifier.fillMaxWidth()) { Text("Tạo bản sao lưu") }
                    OutlinedButton(onClick = { loadBackupLauncher.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.fillMaxWidth()) { Text("Khôi phục từ tệp JSON") }
                }
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Quản lý dung lượng", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Xem các tệp đang lưu trên máy chủ và xóa tệp không cần thiết.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showStorageManager = true; onRefreshStoredFiles() }, modifier = Modifier.fillMaxWidth()) { Text("Xem và xóa tệp đã tải lên") }
                }
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Thiết bị đã đăng nhập", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Quản lý các phiên đăng nhập của tài khoản.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showDevices = true; onRefreshDevices() }, modifier = Modifier.fillMaxWidth()) { Text("Xem thiết bị") }
                }
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Chia sẻ liên hệ", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text("Bạn bè có thể quét mã để xem username của bạn.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showQr = true }, modifier = Modifier.fillMaxWidth()) { Text("Hiện mã QR @${currentUser.username}") }
                }
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Tài khoản đã chặn", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { showBlockedUsers = true; onRefreshBlockedUsers() }, modifier = Modifier.fillMaxWidth()) { Text("Quản lý người bị chặn") }
                }
            }

            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Thông báo mọi lúc & Bóng chat", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(10.dp))
                    SettingSwitchRow(
                        title = "Nhận thông báo & Bóng chat chạy nền",
                        subtitle = "Giữ kết nối nền để hiện thông báo và bóng chat kể cả khi đã thoát ứng dụng",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = onToggleNotifications
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            val perms = buildList {
                                add(Manifest.permission.CAMERA)
                                add(Manifest.permission.RECORD_AUDIO)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }
                            permissionsLauncher.launch(perms.toTypedArray())
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Cấp quyền Camera, Micro & Thông báo") }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    val i = Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    context.startActivity(i)
                                } else {
                                    val i = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    }
                                    context.startActivity(i)
                                }
                            }.onFailure {
                                Toast.makeText(context, "Mở Cài đặt > Thông báo > Bong bóng để bật Bóng chat", Toast.LENGTH_LONG).show()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Bật Bóng chat nổi (Android Bubbles)") }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(i)
                            }.onFailure {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Cho phép chạy nền không bị tắt pin") }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Trên Xiaomi, hãy bật Tự khởi động nền cho Zager, chọn Không hạn chế pin và khóa Zager trong màn hình đa nhiệm. Không chọn Buộc dừng nếu muốn tiếp tục nhận tin. Thông báo ‘Zager đang hoạt động’ được Android yêu cầu để giữ kết nối nền.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val targetVerCode = serverConfig?.let { maxOf(it.minVersionCode, it.latestVersionCode) } ?: 0
            val hasUpdateAvailable = targetVerCode > currentVersionCode && currentVersionCode > 0
            val versionLabel = if (currentVersionName.isNotBlank() && currentVersionCode > 0) {
                "v$currentVersionName (build $currentVersionCode)"
            } else if (currentVersionCode > 0) {
                "build $currentVersionCode"
            } else {
                "Không rõ phiên bản"
            }
            val latestLabel = serverConfig?.latestVersionName?.takeIf { it.isNotBlank() }?.let { "v$it" }
                ?: if (targetVerCode > 0) "build $targetVerCode" else ""
            SoftGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Cập nhật ứng dụng", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Phiên bản hiện tại: $versionLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            hasUpdateAvailable && serverConfig?.forceUpdate == true && (serverConfig.minVersionCode > currentVersionCode) ->
                                "Bắt buộc cập nhật lên $latestLabel"
                            hasUpdateAvailable ->
                                "Có phiên bản mới: $latestLabel"
                            serverConfig != null ->
                                "Bạn đang dùng phiên bản mới nhất"
                            else ->
                                "Chưa kiểm tra thông tin cập nhật từ máy chủ"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (hasUpdateAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        shape = RoundedCornerShape(12.dp),
                        onClick = onCheckForUpdate,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Kiểm tra cập nhật") }
                    if (hasUpdateAvailable && !serverConfig?.updateUrl.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Button(
                            shape = RoundedCornerShape(12.dp),
                            onClick = onOpenUpdateDialog,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Cập nhật ngay") }
                    }
                }
            }

            Button(
                onClick = onLogout,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                    contentColor = MaterialTheme.colorScheme.error
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) { Text("Đăng xuất", fontWeight = FontWeight.SemiBold) }
        }
    }

    if (showStorageManager) {
        SoftGlassDialog(
            onDismissRequest = { showStorageManager = false },
            title = { Text("Tệp của bạn (${storedFiles.size})") },
            text = {
                if (storedFiles.isEmpty()) Text("Chưa có tệp đã tải lên.")
                else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(storedFiles, key = { it.id }) { file ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(file.fileName, maxLines = 1, fontWeight = FontWeight.Medium)
                                Text("${FileUtils.formatFileSize(file.sizeBytes)} • ${file.mimeType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { filePendingDelete = file }) { Text("Xóa") }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showStorageManager = false }) { Text("Đóng") } }
        )
    }
    if (showDevices) {
        SoftGlassDialog(
            onDismissRequest = { showDevices = false },
            title = { Text("Thiết bị đăng nhập (${devices.size})") },
            text = {
                if (devices.isEmpty()) Text("Chưa có phiên thiết bị được đăng ký. Đăng nhập lại trên thiết bị để thêm phiên này.")
                else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(devices, key = { it.id }) { device ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(device.deviceName, fontWeight = FontWeight.Medium)
                                Text(if (device.current) "Thiết bị này" else "Hoạt động ${FileUtils.formatTimeShort(device.lastSeen)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { onRevokeDevice(device) }) { Text(if (device.current) "Đăng xuất" else "Gỡ") }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDevices = false }) { Text("Đóng") } }
        )
    }
    if (showBlockedUsers) {
        SoftGlassDialog(
            onDismissRequest = { showBlockedUsers = false },
            title = { Text("Tài khoản đã chặn (${blockedUsers.size})") },
            text = {
                if (blockedUsers.isEmpty()) Text("Danh sách đang trống.")
                else LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(blockedUsers, key = { it.id }) { blocked ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) { Text(blocked.displayName); Text("@${blocked.username}", style = MaterialTheme.typography.labelSmall) }
                            TextButton(onClick = { onUnblockUser(blocked) }) { Text("Bỏ chặn") }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBlockedUsers = false }) { Text("Đóng") } }
        )
    }
    filePendingDelete?.let { file ->
        SoftGlassDialog(
            onDismissRequest = { filePendingDelete = null },
            title = { Text("Xóa tệp?") },
            text = { Text("Tệp ${file.fileName} sẽ bị xóa khỏi máy chủ. Tin nhắn có đính kèm tệp này sẽ không tải được nữa.") },
            confirmButton = { TextButton(onClick = { onDeleteStoredFile(file); filePendingDelete = null }) { Text("Xóa tệp") } },
            dismissButton = { TextButton(onClick = { filePendingDelete = null }) { Text("Hủy") } }
        )
    }
    if (showQr) {
        SoftGlassDialog(
            onDismissRequest = { showQr = false },
            title = { Text("Liên hệ Zager") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    if (qrBitmap != null) Image(qrBitmap.asImageBitmap(), contentDescription = "Mã QR Zager", modifier = Modifier.size(240.dp))
                    Text("@${currentUser.username}", style = MaterialTheme.typography.titleMedium)
                    Text("zager://user/${currentUser.username}", style = MaterialTheme.typography.labelSmall)
                }
            },
            confirmButton = { TextButton(onClick = { showQr = false }) { Text("Đóng") } }
        )
    }
    }
}

@Composable
private fun SettingSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
