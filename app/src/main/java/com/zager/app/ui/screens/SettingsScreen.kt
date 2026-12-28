package com.zager.app.ui.screens

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.zager.app.data.AccentPreset
import com.zager.app.data.AppSettings
import com.zager.app.data.BlockedUser
import com.zager.app.data.DeviceSession
import com.zager.app.data.PushStatusInfo
import com.zager.app.data.PushTestResult
import com.zager.app.data.ServerAppConfig
import com.zager.app.data.StoredFileItem
import com.zager.app.data.UserAccount
import com.zager.app.data.ZagerThemeMode
import com.zager.app.ui.theme.LocalZagerColors
import com.zager.app.util.FileUtils
import kotlinx.coroutines.launch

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
    onToggleKeepBackgroundService: (Boolean) -> Unit = {},
    onLoadPushStatus: suspend () -> Result<PushStatusInfo> = { Result.failure(Exception("N/A")) },
    onSendTestPush: suspend (Int) -> Result<PushTestResult> = { Result.failure(Exception("N/A")) },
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
    val zc = LocalZagerColors.current
    val haptics = rememberZagerHaptics()

    var currentPin by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var pinConfirm by remember { mutableStateOf("") }
    var oldChatPin by remember { mutableStateOf("") }
    var newChatPin by remember { mutableStateOf("") }
    var newChatPinConfirm by remember { mutableStateOf("") }

    var showAvatarSheet by remember { mutableStateOf(false) }
    var showNotifDialog by remember { mutableStateOf(false) }
    var showSecurityDialog by remember { mutableStateOf(false) }
    var showStorageBackupDialog by remember { mutableStateOf(false) }
    var showDevicesHub by remember { mutableStateOf(false) }
    var showQrWebLogin by remember { mutableStateOf(false) }
    var showUpdateSheet by remember { mutableStateOf(false) }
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

    val targetVerCode = serverConfig?.let { maxOf(it.minVersionCode, it.latestVersionCode) } ?: 0
    val hasUpdateAvailable = targetVerCode > currentVersionCode && currentVersionCode > 0
    val versionLabel = if (currentVersionName.isNotBlank() && currentVersionCode > 0) {
        "v$currentVersionName"
    } else if (currentVersionCode > 0) {
        "build $currentVersionCode"
    } else {
        "Zager"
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
                            "Cá nhân",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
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
                // Hero Profile Card — exact demo layout
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, zc.accent.copy(alpha = 0.30f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Brush.linearGradient(listOf(zc.accentSoft, zc.glassSurface)))
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .border(2.dp, zc.accentBrush, CircleShape)
                                .padding(3.dp)
                                .clickable { showAvatarSheet = true }
                        ) {
                            AvatarBadge(
                                name = currentUser.displayName,
                                color = Color(currentUser.avatarColor),
                                sizeDp = 58,
                                avatarUrl = currentUser.avatarFileId?.let(resolveFileUrl)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentUser.displayName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "@${currentUser.username} · Đang hoạt động",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = zc.glassSurface,
                                border = BorderStroke(1.dp, zc.glassBorderStrong),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onOpenMyProfile() }
                            ) {
                                Text(
                                    text = "Xem tường cá nhân",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Theme Quick Card — exact demo layout
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = zc.glassSurface,
                    border = BorderStroke(1.dp, zc.glassBorder)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Giao diện (Đồng bộ 3 chế độ)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(10.dp))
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
                                        .background(if (selected) zc.accentBrush else SolidColor(zc.glassSurfaceAlt))
                                        .border(1.dp, if (selected) Color.Transparent else zc.glassBorder, RoundedCornerShape(14.dp))
                                        .clickable { haptics.tap(); onSelectThemeMode(mode) }
                                        .padding(vertical = 9.dp),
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AccentPreset.entries.forEach { preset ->
                                val selected = preset == settings.accentPreset
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(
                                                listOf(Color(preset.colorHex), Color(preset.gradientEndHex))
                                            )
                                        )
                                        .then(if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                        .clickable { haptics.tap(); onSelectAccent(preset) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = preset.labelVi,
                                            tint = Color(0xFF061318),
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Cỡ chữ",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            listOf("small" to "Nhỏ", "medium" to "Vừa", "large" to "Lớn").forEach { (key, label) ->
                                ZagerFilterPill(
                                    label = label,
                                    selected = settings.chatFontSize == key,
                                    onClick = { onSelectChatFontSize(key) }
                                )
                            }
                        }
                    }
                }

                // Single grouped chevron list — exact demo layout!
                ZagerSectionCard {
                    ZagerSettingChevronRow(
                        emoji = "🔔",
                        title = "Thông báo & Âm thanh",
                        subtitle = if (settings.notificationsEnabled) {
                            if (settings.keepBackgroundService) "FCM + Giữ kết nối nền" else "Đang bật (FCM, không cần chạy nền)"
                        } else "Đang tắt",
                        onClick = { showNotifDialog = true }
                    )
                    ZagerSettingChevronRow(
                        emoji = "🔒",
                        title = "Khóa ứng dụng & Riêng tư",
                        subtitle = if (appLockEnabled) "Đã bật mã PIN khóa app" else "PIN, tìm kiếm & người bị chặn",
                        onClick = { showSecurityDialog = true }
                    )
                    ZagerSettingChevronRow(
                        emoji = "💻",
                        title = "Thiết bị đã đăng nhập (QR)",
                        subtitle = "Đăng nhập Zager Web & quản lý phiên",
                        onClick = { showDevicesHub = true }
                    )
                    ZagerSettingChevronRow(
                        emoji = "💾",
                        title = "Kho tệp & Sao lưu",
                        subtitle = "Quản lý dung lượng & JSON",
                        onClick = { showStorageBackupDialog = true }
                    )
                    ZagerSettingChevronRow(
                        emoji = "📲",
                        title = "Mã QR liên hệ @${currentUser.username}",
                        onClick = { showQr = true }
                    )
                    ZagerSettingChevronRow(
                        emoji = "✨",
                        title = if (hasUpdateAvailable) "Có bản cập nhật mới!" else "Cập nhật Zager $versionLabel",
                        subtitle = if (hasUpdateAvailable) "Nhấn để xem & tải về" else "Kiểm tra phiên bản mới",
                        onClick = { showUpdateSheet = true }
                    )
                    ZagerSettingChevronRow(
                        emoji = "🚪",
                        title = "Đăng xuất",
                        danger = true,
                        showDivider = false,
                        onClick = onLogout
                    )
                }
            }
        }

        // Dialogs triggered cleanly from the grouped rows
        if (showAvatarSheet) {
            SoftGlassDialog(
                onDismissRequest = { showAvatarSheet = false },
                title = { Text("Ảnh đại diện") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ZagerGradientButton(
                            text = "Chọn ảnh mới",
                            onClick = { showAvatarSheet = false; pickAvatarLauncher.launch(arrayOf("image/*")) },
                            modifier = Modifier.fillMaxWidth(),
                            height = 44.dp
                        )
                        if (!currentUser.avatarFileId.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { showAvatarSheet = false; onRemoveAvatar() },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Gỡ ảnh đại diện", color = zc.danger) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showAvatarSheet = false }) { Text("Đóng") } }
            )
        }

        if (showNotifDialog) {
            var pushDiagText by remember { mutableStateOf("Đang kiểm tra trạng thái push...") }
            var pushTesting by remember { mutableStateOf(false) }
            val notifScope = rememberCoroutineScope()
            LaunchedEffect(showNotifDialog) {
                onLoadPushStatus().onSuccess { st ->
                    val errs = buildList {
                        if (!st.lastFcmError.isNullOrBlank()) add("FCM: ${st.lastFcmError}")
                        if (!st.lastWebError.isNullOrBlank()) add("Web: ${st.lastWebError}")
                    }
                    pushDiagText = "FCM server: ${if (st.fcmConfigured) "OK" else (st.fcmConfigError ?: "Chưa cấu hình")} • Android: ${st.androidTokensCount} • Web: ${st.webSubsCount}" +
                        if (errs.isNotEmpty()) "\nLỗi gần nhất: ${errs.joinToString(" | ")}" else ""
                }.onFailure {
                    pushDiagText = "Không tải được chẩn đoán: ${it.message ?: "lỗi mạng"}"
                }
            }
            SoftGlassDialog(
                onDismissRequest = { showNotifDialog = false },
                title = { Text("Thông báo & Âm thanh") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                        SettingSwitchRow(
                            title = "Thông báo tin nhắn & cuộc gọi",
                            subtitle = "Nhận qua Google FCM ngay cả khi đã vuốt tắt app",
                            checked = settings.notificationsEnabled,
                            onCheckedChange = onToggleNotifications
                        )
                        SettingSwitchRow(
                            title = "Giữ kết nối chạy nền (Tùy chọn)",
                            subtitle = "Giữ WebSocket liên tục cho Bóng chat & cuộc gọi tức thì (hiện icon trên thanh trạng thái)",
                            checked = settings.keepBackgroundService,
                            onCheckedChange = onToggleKeepBackgroundService
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    pushDiagText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    OutlinedButton(
                                        enabled = !pushTesting,
                                        onClick = {
                                            pushTesting = true
                                            notifScope.launch {
                                                onSendTestPush(0).onSuccess { r ->
                                                    val msg = "FCM ${r.fcmOk}/${r.fcmTokens} • Web ${r.webOk}" +
                                                        (if (!r.fcmError.isNullOrBlank()) " (${r.fcmError})" else "")
                                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                                    onLoadPushStatus().onSuccess { st ->
                                                        val errs = buildList {
                                                            if (!st.lastFcmError.isNullOrBlank()) add("FCM: ${st.lastFcmError}")
                                                            if (!st.lastWebError.isNullOrBlank()) add("Web: ${st.lastWebError}")
                                                        }
                                                        pushDiagText = "FCM server: ${if (st.fcmConfigured) "OK" else (st.fcmConfigError ?: "Chưa cấu hình")} • Android: ${st.androidTokensCount} • Web: ${st.webSubsCount}" +
                                                            if (errs.isNotEmpty()) "\nLỗi gần nhất: ${errs.joinToString(" | ")}" else ""
                                                    }
                                                }.onFailure {
                                                    Toast.makeText(context, it.message ?: "Không gửi được thử nghiệm", Toast.LENGTH_SHORT).show()
                                                }
                                                pushTesting = false
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Kiểm tra ngay") }
                                    OutlinedButton(
                                        enabled = !pushTesting,
                                        onClick = {
                                            pushTesting = true
                                            notifScope.launch {
                                                onSendTestPush(5).onSuccess {
                                                    Toast.makeText(context, "Đã hẹn sau 5 giây — hãy vuốt tắt Zager khỏi đa nhiệm để test!", Toast.LENGTH_LONG).show()
                                                }.onFailure {
                                                    Toast.makeText(context, it.message ?: "Không hẹn được gửi thử", Toast.LENGTH_SHORT).show()
                                                }
                                                pushTesting = false
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Gửi thử sau 5s") }
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val perms = buildList {
                                    add(Manifest.permission.CAMERA)
                                    add(Manifest.permission.RECORD_AUDIO)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                permissionsLauncher.launch(perms.toTypedArray())
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Cấp quyền Camera, Micro & Thông báo") }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val i = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                        Intent(Settings.ACTION_APP_NOTIFICATION_BUBBLE_SETTINGS).apply { putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) }
                                    } else {
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply { putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName) }
                                    }
                                    context.startActivity(i)
                                }.onFailure { Toast.makeText(context, "Mở Cài đặt > Thông báo > Bong bóng", Toast.LENGTH_LONG).show() }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Bật Bóng chat nổi (Android Bubbles)") }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = Uri.parse("package:${context.packageName}") })
                                }.onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Cho phép chạy nền không bị tắt pin") }
                        Text(
                            "Tin nhắn hoạt động bình thường không cần chạy nền. Riêng cuộc gọi đến tức thì trên Xiaomi/HyperOS/OPPO nên tắt tối ưu pin hoặc bật Giữ kết nối chạy nền.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = { TextButton(onClick = { showNotifDialog = false }) { Text("Đóng") } }
            )
        }

        if (showSecurityDialog) {
            SoftGlassDialog(
                onDismissRequest = { showSecurityDialog = false },
                title = { Text("Khóa ứng dụng & Riêng tư") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState()).heightIn(max = 460.dp)) {
                        Text("Mã PIN khóa ứng dụng", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (appLockEnabled) {
                            OutlinedTextField(shape = SoftGlassFieldShape, value = currentPin, onValueChange = { currentPin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN hiện tại") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        OutlinedTextField(shape = SoftGlassFieldShape, value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8) }, label = { Text(if (appLockEnabled) "PIN mới (để trống để tắt)" else "PIN 4–8 số") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (pin.isNotBlank()) {
                            OutlinedTextField(shape = SoftGlassFieldShape, value = pinConfirm, onValueChange = { pinConfirm = it.filter(Char::isDigit).take(8) }, label = { Text("Nhập lại PIN mới") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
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
                            } else if (pin.length < 4 || pin != pinConfirm) {
                                Toast.makeText(context, "Mã PIN phải có 4–8 số và trùng khớp", Toast.LENGTH_SHORT).show()
                            } else {
                                onSetAppPin(pin)
                                currentPin = ""; pin = ""; pinConfirm = ""
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (appLockEnabled && pin.isBlank()) "Tắt khóa ứng dụng" else "Lưu mã PIN") }

                        if (hasChatLockPin) {
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            Text("Đổi PIN đoạn chat đã khóa", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(shape = SoftGlassFieldShape, value = oldChatPin, onValueChange = { oldChatPin = it.filter(Char::isDigit).take(6) }, label = { Text("PIN chat hiện tại") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(shape = SoftGlassFieldShape, value = newChatPin, onValueChange = { newChatPin = it.filter(Char::isDigit).take(6) }, label = { Text("PIN chat mới (4–6 số)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(shape = SoftGlassFieldShape, value = newChatPinConfirm, onValueChange = { newChatPinConfirm = it.filter(Char::isDigit).take(6) }, label = { Text("Nhập lại PIN mới") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), singleLine = true, modifier = Modifier.fillMaxWidth())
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

                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        SettingSwitchRow("Cho phép tìm thấy tài khoản", "Hiện trong kết quả tìm kiếm", searchable) { onPrivacyChange(it, allowFriendAdd) }
                        SettingSwitchRow("Nhận lời mời kết bạn", "Người khác có thể thêm @username", allowFriendAdd) { onPrivacyChange(searchable, it) }
                        OutlinedButton(
                            onClick = { showSecurityDialog = false; showBlockedUsers = true; onRefreshBlockedUsers() },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Quản lý người bị chặn") }
                    }
                },
                confirmButton = { TextButton(onClick = { showSecurityDialog = false }) { Text("Đóng") } }
            )
        }

        if (showDevicesHub) {
            SoftGlassDialog(
                onDismissRequest = { showDevicesHub = false },
                title = { Text("Thiết bị & Zager Web") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ZagerGradientButton(
                            text = "📷 Quét mã QR đăng nhập Web",
                            onClick = { showDevicesHub = false; showQrWebLogin = true },
                            modifier = Modifier.fillMaxWidth(),
                            height = 44.dp
                        )
                        OutlinedButton(
                            onClick = { showDevicesHub = false; showDevices = true; onRefreshDevices() },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Xem các thiết bị đang đăng nhập") }
                    }
                },
                confirmButton = { TextButton(onClick = { showDevicesHub = false }) { Text("Đóng") } }
            )
        }

        if (showStorageBackupDialog) {
            SoftGlassDialog(
                onDismissRequest = { showStorageBackupDialog = false },
                title = { Text("Kho tệp & Sao lưu") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showStorageBackupDialog = false; showStorageManager = true; onRefreshStoredFiles() },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Quản lý tệp đã tải lên") }
                        OutlinedButton(
                            onClick = { showStorageBackupDialog = false; saveBackupLauncher.launch("zager-backup-${System.currentTimeMillis()}.json") },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Tạo bản sao lưu (JSON)") }
                        OutlinedButton(
                            onClick = { showStorageBackupDialog = false; loadBackupLauncher.launch(arrayOf("application/json", "text/*")) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Khôi phục từ tệp JSON") }
                    }
                },
                confirmButton = { TextButton(onClick = { showStorageBackupDialog = false }) { Text("Đóng") } }
            )
        }

        if (showUpdateSheet) {
            val latestLabel = serverConfig?.latestVersionName?.takeIf { it.isNotBlank() }?.let { "v$it" }
                ?: if (targetVerCode > 0) "build $targetVerCode" else ""
            SoftGlassDialog(
                onDismissRequest = { showUpdateSheet = false },
                title = { Text("Cập nhật ứng dụng") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Phiên bản hiện tại: $versionLabel (build $currentVersionCode)", style = MaterialTheme.typography.bodySmall)
                        Text(
                            when {
                                hasUpdateAvailable -> "Có phiên bản mới: $latestLabel"
                                serverConfig != null -> "Bạn đang dùng phiên bản mới nhất"
                                else -> "Nhấn kiểm tra để lấy thông tin từ máy chủ"
                            },
                            color = if (hasUpdateAvailable) zc.accentText else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = onCheckForUpdate, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) { Text("Kiểm tra cập nhật") }
                        if (hasUpdateAvailable && !serverConfig?.updateUrl.isNullOrBlank()) {
                            ZagerGradientButton(text = "Cập nhật ngay", onClick = { showUpdateSheet = false; onOpenUpdateDialog() }, modifier = Modifier.fillMaxWidth(), height = 44.dp)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showUpdateSheet = false }) { Text("Đóng") } }
            )
        }

        if (showQrWebLogin) {
            QrWebLoginDialog(onApproveCode = onApproveQrLogin, onDismiss = { showQrWebLogin = false })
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
                    if (devices.isEmpty()) Text("Chưa có phiên thiết bị được đăng ký.")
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
                text = { Text("Tệp ${file.fileName} sẽ bị xóa khỏi máy chủ.") },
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
