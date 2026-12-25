package com.zager.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.net.Uri
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.zager.app.data.ActivityLeaderboardResult
import com.zager.app.data.ActivityWheelPreset
import com.zager.app.data.MusicTrack
import com.zager.app.data.parseGameResultCard
import com.zager.app.util.ActivitySessionStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class ActivityMetaItem(val id: String, val icon: String, val name: String, val desc: String)

val ZAGER_ACTIVITIES = listOf(
    ActivityMetaItem("draw", "🎨", "Vẽ chung", "Bảng vẽ realtime, xuất PNG gửi chat"),
    ActivityMetaItem("watch", "🎬", "Xem chung", "YouTube đồng bộ + thả cảm xúc bay"),
    ActivityMetaItem("caro", "⭕", "Cờ Caro", "15×15, 5 ô thẳng hàng, đổi lượt"),
    ActivityMetaItem("wordchain", "🔤", "Nối từ", "Tiếng Việt offline, đếm ngược 20s"),
    ActivityMetaItem("drawguess", "🖌️", "Vẽ đoán chữ", "160+ từ khóa VN, gợi ý & tính điểm"),
    ActivityMetaItem("wheel", "🎡", "Vòng quay", "Hôm nay ăn gì? Tùy chỉnh & quay"),
    ActivityMetaItem("trivia", "🧠", "Đố vui Trivia", "210 câu hỏi VN nhiều chủ đề")
)

private fun metaFor(id: String): ActivityMetaItem =
    ZAGER_ACTIVITIES.firstOrNull { it.id == id } ?: ActivityMetaItem(id, "🎮", id, "")

private val DRAW_PALETTE = listOf(
    "#22d3ee" to Color(0xFF22D3EE),
    "#f43f5e" to Color(0xFFF43F5E),
    "#22c55e" to Color(0xFF22C55E),
    "#fbbf24" to Color(0xFFFBBF24),
    "#a78bfa" to Color(0xFFA78BFA),
    "#ffffff" to Color.White
)

private val WHEEL_SLICE_COLORS = listOf(
    Color(0xFF06B6D4), Color(0xFF6366F1), Color(0xFF10B981), Color(0xFFF59E0B),
    Color(0xFFF43F5E), Color(0xFF8B5CF6), Color(0xFF14B8A6), Color(0xFFEC4899)
)

private val WATCH_REACT_EMOJIS = listOf("❤️", "😂", "🔥", "👏", "😮", "🍿")

private fun parseHexColor(raw: String): Color = runCatching {
    Color(AndroidColor.parseColor(raw))
}.getOrDefault(Color(0xFF22D3EE))

@Composable
fun ActivityPickerDialog(
    activeIds: Set<String>,
    onPick: (String) -> Unit,
    onOpenLeaderboard: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(onClick = onDismiss)
                .padding(16.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF0F172A),
                border = BorderStroke(1.dp, Color(0xFF22D3EE).copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = false) {}
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "🎮 Phòng chơi & Hoạt động",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onOpenLeaderboard) {
                                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("BXH")
                            }
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.Rounded.Close, contentDescription = "Đóng", tint = Color(0xFF94A3B8))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val rows = ZAGER_ACTIVITIES.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { item ->
                                    val isOpen = activeIds.contains(item.id)
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (isOpen) Color(0xFF0E7490).copy(alpha = 0.35f) else Color(0xFF1E293B),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isOpen) Color(0xFF22D3EE) else Color(0xFF334155)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { onPick(item.id) }
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(item.icon, fontSize = 22.sp)
                                                if (isOpen) {
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = Color(0xFF22D3EE).copy(alpha = 0.2f)
                                                    ) {
                                                        Text(
                                                            "Đang mở",
                                                            fontSize = 10.sp,
                                                            color = Color(0xFF22D3EE),
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(6.dp))
                                            Text(item.name, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 13.sp)
                                            Text(item.desc, color = Color(0xFF94A3B8), fontSize = 11.sp, maxLines = 2, lineHeight = 14.sp)
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActivityLeaderboardDialog(
    loading: Boolean,
    data: ActivityLeaderboardResult?,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.dp, Color(0xFF6366F1).copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
                .heightIn(max = 520.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "🏆 Bảng xếp hạng (${data?.totalGames ?: 0} ván)",
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontSize = 16.sp
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Đóng", tint = Color(0xFF94A3B8))
                    }
                }
                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color(0xFF22D3EE))
                    }
                } else {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val players = data?.players.orEmpty()
                        if (players.isEmpty()) {
                            Text(
                                "Chưa có ván chơi nào được ghi nhận trong phòng này.",
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(18.dp)
                            )
                        } else {
                            players.forEachIndexed { idx, p ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF1E293B),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "#${idx + 1}",
                                                color = if (idx == 0) Color(0xFFFBBF24) else Color(0xFF94A3B8),
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.width(28.dp)
                                            )
                                            Text(p.displayName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            if (p.currentStreak >= 2) {
                                                Spacer(Modifier.width(6.dp))
                                                Text("🔥${p.currentStreak}", fontSize = 12.sp, color = Color(0xFFFB923C))
                                            }
                                        }
                                        Text(
                                            "${p.wins}W · ${p.games} ván · ${p.points}đ",
                                            color = Color(0xFF22D3EE),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                        val recent = data?.recent.orEmpty()
                        if (recent.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text("Lịch sử gần đây", color = Color(0xFFCBD5E1), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            recent.forEach { r ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF0B1120),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "${metaFor(r.activity).icon} ${r.summary}",
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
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

@Composable
fun GameResultChatCard(
    rawContent: String,
    onRematch: (activity: String, rematchExtras: JSONObject) -> Unit
) {
    val card = remember(rawContent) { parseGameResultCard(rawContent) }
    val meta = metaFor(card.activity)
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.dp, Color(0xFF22D3EE).copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth(0.92f)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${meta.icon} ${card.title}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Button(
                        onClick = {
                            val rem = runCatching { JSONObject(card.rematchJson) }.getOrDefault(JSONObject())
                            val act = rem.optString("activity").ifBlank { card.activity }
                            rem.put("rematch", true)
                            if (act.isNotBlank()) onRematch(act, rem)
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4))
                    ) {
                        Text("Chơi lại", fontSize = 12.sp, color = Color(0xFF071014), fontWeight = FontWeight.Bold)
                    }
                }
                Text(card.summary, color = Color(0xFFE2E8F0), fontSize = 13.sp)
                if (card.scores.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        card.scores.forEach { s ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (s.won) Color(0xFFFBBF24).copy(alpha = 0.22f) else Color(0xFF1E293B)
                            ) {
                                Text(
                                    "${if (s.won) "🏆 " else ""}${s.name}: ${s.score}",
                                    color = if (s.won) Color(0xFFFBBF24) else Color(0xFFCBD5E1),
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ActivityDockBanner(
    activeRooms: Map<String, JSONObject>,
    selectedActivity: String,
    minimized: Boolean,
    currentUserId: String,
    watchReactions: List<Pair<Long, String>>,
    wheelPresets: List<ActivityWheelPreset>,
    triviaCategories: List<String>,
    onSelectActivity: (String) -> Unit,
    onSetMinimized: (Boolean) -> Unit,
    onOpenPicker: () -> Unit,
    onOpenLeaderboard: () -> Unit,
    onAction: (activity: String, action: String, extras: JSONObject) -> Unit,
    onLocalStroke: (activity: String, stroke: JSONObject) -> Unit,
    onLocalWatchReact: (String) -> Unit,
    onSearchYoutube: suspend (String) -> Result<List<MusicTrack>>,
    onExportWhiteboardUri: (Uri) -> Unit
) {
    if (activeRooms.isEmpty()) return
    val actId = if (activeRooms.containsKey(selectedActivity)) selectedActivity else activeRooms.keys.first()
    val room = activeRooms[actId] ?: return
    val meta = metaFor(actId)

    if (minimized) {
        val statusText = when (actId) {
            "caro" -> when (room.optString("status")) {
                "finished" -> "${room.optString("winnerName")} thắng"
                "waiting" -> "Đợi đối thủ"
                else -> "Lượt ${room.optString("turn")}"
            }
            "watch" -> room.optJSONObject("currentVideo")?.optString("title").orEmpty().ifBlank { "Watch Party" }
            "wordchain" -> if (room.optString("status") == "playing") "Từ: ${room.optString("currentWord")}" else room.optString("winnerName").ifBlank { "Phòng chờ" }
            "drawguess" -> "Vòng ${room.optInt("round")}/${room.optInt("totalRounds")}"
            "trivia" -> "Câu ${room.optInt("currentIndex") + 1}/${room.optInt("totalQuestions")}"
            "wheel" -> room.optString("winnerLabel").takeIf { it.isNotBlank() }?.let { "Chọn: $it" } ?: room.optString("title")
            else -> "Đang diễn ra"
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0F172A),
            border = BorderStroke(1.dp, Color(0xFF22D3EE).copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .clickable { onSetMinimized(false) }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(meta.icon, fontSize = 16.sp)
                Text(
                    "${meta.name} · $statusText",
                    color = Color.White,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (activeRooms.size > 1) {
                    TextButton(onClick = onOpenPicker, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("${activeRooms.size} phòng", fontSize = 11.sp)
                    }
                }
                IconButton(onClick = { onSetMinimized(false) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.ExpandMore, contentDescription = "Mở", tint = Color(0xFF22D3EE))
                }
                IconButton(onClick = { onAction(actId, "close", JSONObject()) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng", tint = Color(0xFFFDA4AF))
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0B1120),
        border = BorderStroke(1.dp, Color(0xFF6366F1).copy(alpha = 0.48f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .heightIn(max = 420.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF1E293B))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(meta.icon, fontSize = 17.sp)
                Spacer(Modifier.width(6.dp))
                Text(meta.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (activeRooms.size > 1) {
                    TextButton(onClick = {
                        val list = activeRooms.keys.toList()
                        val next = list[(list.indexOf(actId) + 1) % list.size]
                        onSelectActivity(next)
                    }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("Chuyển (${activeRooms.size})", fontSize = 11.sp, color = Color(0xFF22D3EE))
                    }
                }
                IconButton(onClick = onOpenLeaderboard, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.EmojiEvents, contentDescription = "BXH", tint = Color(0xFFFBBF24), modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { onSetMinimized(true) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.ExpandLess, contentDescription = "Thu gọn", tint = Color(0xFFCBD5E1))
                }
                IconButton(onClick = { onAction(actId, "close", JSONObject()) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Đóng", tint = Color(0xFFFDA4AF))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (actId) {
                    "draw" -> WhiteboardPanel(
                        room = room,
                        activityId = "draw",
                        canDraw = true,
                        allowExport = true,
                        onStrokeBatch = { batch -> onAction("draw", "strokes", JSONObject().put("strokes", batch)) },
                        onLocalStroke = { st -> onLocalStroke("draw", st) },
                        onUndo = { onAction("draw", "undo", JSONObject()) },
                        onClear = { onAction("draw", "clear", JSONObject()) },
                        onExportUri = onExportWhiteboardUri
                    )
                    "watch" -> WatchPartyPanel(
                        room = room,
                        currentUserId = currentUserId,
                        reactions = watchReactions,
                        onSearchYoutube = onSearchYoutube,
                        onAction = { a, ex -> onAction("watch", a, ex) },
                        onLocalReact = onLocalWatchReact
                    )
                    "caro" -> CaroPanel(
                        room = room,
                        currentUserId = currentUserId,
                        onAction = { a, ex -> onAction("caro", a, ex) }
                    )
                    "wordchain" -> WordChainPanel(
                        room = room,
                        currentUserId = currentUserId,
                        onAction = { a, ex -> onAction("wordchain", a, ex) }
                    )
                    "drawguess" -> DrawGuessPanel(
                        room = room,
                        currentUserId = currentUserId,
                        onAction = { a, ex -> onAction("drawguess", a, ex) },
                        onLocalStroke = { st -> onLocalStroke("drawguess", st) }
                    )
                    "wheel" -> SpinWheelPanel(
                        room = room,
                        presets = wheelPresets,
                        onAction = { a, ex -> onAction("wheel", a, ex) }
                    )
                    "trivia" -> TriviaPanel(
                        room = room,
                        currentUserId = currentUserId,
                        categories = triviaCategories,
                        onAction = { a, ex -> onAction("trivia", a, ex) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WhiteboardPanel(
    room: JSONObject,
    activityId: String,
    canDraw: Boolean,
    allowExport: Boolean,
    onStrokeBatch: (JSONArray) -> Unit,
    onLocalStroke: (JSONObject) -> Unit,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onExportUri: (Uri) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedColor by remember { mutableStateOf("#22d3ee") }
    var eraser by remember { mutableStateOf(false) }
    var brushWidth by remember { mutableFloatStateOf(5f) }
    val pendingPts = remember { mutableStateListOf<Offset>() }
    val serverRev = room.optLong("_rev", 0L)
    val strokesArr = remember(serverRev, room) { room.optJSONArray("strokes") ?: JSONArray() }

    if (canDraw) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DRAW_PALETTE.forEach { (hex, col) ->
                val active = !eraser && selectedColor == hex
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(col)
                        .border(if (active) 2.dp else 1.dp, if (active) Color.White else Color.Gray, CircleShape)
                        .clickable { selectedColor = hex; eraser = false }
                )
            }
            OutlinedButton(
                onClick = { eraser = !eraser },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp)
            ) {
                Text(if (eraser) "Đang tẩy" else "Tẩy", fontSize = 11.sp)
            }
            OutlinedButton(onClick = onUndo, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), modifier = Modifier.height(30.dp)) {
                Text("Hoàn tác", fontSize = 11.sp)
            }
            OutlinedButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp), modifier = Modifier.height(30.dp)) {
                Text("Xóa", fontSize = 11.sp, color = Color(0xFFFDA4AF))
            }
            if (allowExport) {
                Button(
                    onClick = {
                        scope.launch {
                            val bmp = renderStrokesToBitmap(strokesArr, 960, 600)
                            val file = File(ctx.cacheDir, "zager_draw_${System.currentTimeMillis()}.png")
                            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
                            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                            onExportUri(uri)
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    modifier = Modifier.height(30.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4))
                ) {
                    Text("Gửi ảnh", fontSize = 11.sp, color = Color(0xFF071014), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0F172A))
            .border(1.dp, Color(0xFF334155), RoundedCornerShape(12.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(canDraw, selectedColor, eraser, brushWidth) {
                    if (!canDraw) return@pointerInput
                    detectDragGestures(
                        onDragStart = { offset ->
                            pendingPts.clear()
                            pendingPts.add(
                                Offset(
                                    (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                    (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                )
                            )
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            val prev = pendingPts.lastOrNull()
                            if (prev == null || hypot(nx - prev.x, ny - prev.y) >= 0.006f) {
                                if (pendingPts.size < 160) pendingPts.add(Offset(nx, ny))
                            }
                        },
                        onDragEnd = {
                            if (pendingPts.isNotEmpty()) {
                                val ptsArr = JSONArray()
                                pendingPts.forEach { p ->
                                    ptsArr.put(JSONArray().put(((p.x * 1000).roundToInt() / 1000.0)).put(((p.y * 1000).roundToInt() / 1000.0)))
                                }
                                val st = JSONObject()
                                    .put("color", selectedColor)
                                    .put("width", brushWidth.toInt())
                                    .put("eraser", eraser)
                                    .put("pts", ptsArr)
                                onLocalStroke(st)
                                onStrokeBatch(JSONArray().put(st))
                                pendingPts.clear()
                            }
                        },
                        onDragCancel = { pendingPts.clear() }
                    )
                }
        ) {
            val w = size.width
            val h = size.height
            for (i in 0 until strokesArr.length()) {
                val st = strokesArr.optJSONObject(i) ?: continue
                val pts = st.optJSONArray("pts") ?: continue
                if (pts.length() == 0) continue
                val path = Path()
                for (j in 0 until pts.length()) {
                    val p = pts.optJSONArray(j) ?: continue
                    val px = p.optDouble(0, 0.0).toFloat() * w
                    val py = p.optDouble(1, 0.0).toFloat() * h
                    if (j == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                val isErase = st.optBoolean("eraser", false)
                drawPath(
                    path = path,
                    color = if (isErase) Color(0xFF0F172A) else parseHexColor(st.optString("color", "#22d3ee")),
                    style = Stroke(width = st.optDouble("width", 5.0).toFloat() * 1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            if (pendingPts.size > 1) {
                val path = Path()
                pendingPts.forEachIndexed { idx, p ->
                    val px = p.x * w
                    val py = p.y * h
                    if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                drawPath(
                    path = path,
                    color = if (eraser) Color(0xFF0F172A) else parseHexColor(selectedColor),
                    style = Stroke(width = brushWidth * 1.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}

private fun renderStrokesToBitmap(strokes: JSONArray, width: Int, height: Int): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    c.drawColor(AndroidColor.parseColor("#0F172A"))
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }
    for (i in 0 until strokes.length()) {
        val st = strokes.optJSONObject(i) ?: continue
        val pts = st.optJSONArray("pts") ?: continue
        if (pts.length() == 0) continue
        val isErase = st.optBoolean("eraser", false)
        paint.color = if (isErase) AndroidColor.parseColor("#0F172A") else runCatching { AndroidColor.parseColor(st.optString("color", "#22d3ee")) }.getOrDefault(AndroidColor.CYAN)
        paint.strokeWidth = (st.optDouble("width", 5.0).toFloat() * 2.2f).coerceAtLeast(3f)
        val path = AndroidPath()
        for (j in 0 until pts.length()) {
            val p = pts.optJSONArray(j) ?: continue
            val x = p.optDouble(0, 0.0).toFloat() * width
            val y = p.optDouble(1, 0.0).toFloat() * height
            if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        c.drawPath(path, paint)
    }
    return bmp
}

@Composable
private fun WatchPartyPanel(
    room: JSONObject,
    currentUserId: String,
    reactions: List<Pair<Long, String>>,
    onSearchYoutube: suspend (String) -> Result<List<MusicTrack>>,
    onAction: (String, JSONObject) -> Unit,
    onLocalReact: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var seekReq by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    val videoObj = room.optJSONObject("currentVideo")
    val youtubeId = videoObj?.optString("youtubeId").orEmpty()
    val videoTitle = videoObj?.optString("title").orEmpty()
    val isPlaying = room.optBoolean("isPlaying", false)
    val posMs = room.optLong("positionMs", 0L)
    val hostOnly = room.optBoolean("hostOnly", false)
    val hostId = room.optString("hostUserId")
    val canCtl = !hostOnly || hostId == currentUserId || hostId.isBlank()
    val queueArr = room.optJSONArray("queue") ?: JSONArray()

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Dán link YouTube hoặc tìm...", fontSize = 12.sp) },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        Button(
            onClick = {
                val q = query.trim()
                if (q.isEmpty()) return@Button
                val direct = extractYoutubeVideoId(q)
                if (direct.isNotBlank()) {
                    onAction("load", JSONObject().put("video", JSONObject().put("youtubeId", direct).put("title", "Video YouTube")))
                    query = ""
                    results = emptyList()
                } else {
                    searching = true
                    scope.launch {
                        onSearchYoutube(q).onSuccess { results = it }
                        searching = false
                    }
                }
            },
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier.height(44.dp)
        ) { Text(if (searching) "..." else "Tìm", fontSize = 12.sp) }
    }

    if (results.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            results.take(5).forEach { tr ->
                Surface(shape = RoundedCornerShape(10.dp), color = Color(0xFF1E293B), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(tr.title, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            val v = JSONObject().put("youtubeId", tr.youtubeId.ifBlank { tr.id }).put("title", tr.title).put("artist", tr.artist).put("durationSec", tr.durationSec)
                            onAction("load", JSONObject().put("video", v))
                            results = emptyList()
                        }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Phát", fontSize = 11.sp) }
                        TextButton(onClick = {
                            val v = JSONObject().put("youtubeId", tr.youtubeId.ifBlank { tr.id }).put("title", tr.title).put("artist", tr.artist).put("durationSec", tr.durationSec)
                            onAction("queue_add", JSONObject().put("video", v))
                            results = emptyList()
                        }, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("+Hàng", fontSize = 11.sp) }
                    }
                }
            }
        }
    }

    val ctx = LocalContext.current
    if (youtubeId.isNotBlank()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
        ) {
            WatchPartyWebPlayer(
                youtubeId = youtubeId,
                isPlaying = isPlaying,
                positionMs = posMs,
                onEnded = { if (canCtl) onAction("next", JSONObject()) },
                modifier = Modifier.fillMaxSize()
            )
            FloatingListenReactions(reactions = reactions, modifier = Modifier.fillMaxSize())
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(videoTitle, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (canCtl) {
                OutlinedButton(onClick = { onAction(if (isPlaying) "pause" else "play", JSONObject()) }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(30.dp)) {
                    Text(if (isPlaying) "Dừng" else "Phát", fontSize = 11.sp)
                }
                OutlinedButton(onClick = { onAction("next", JSONObject()) }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(30.dp)) {
                    Text("Tiếp", fontSize = 11.sp)
                }
            }
            OutlinedButton(
                onClick = {
                    runCatching {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$youtubeId")))
                    }
                },
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.height(30.dp)
            ) { Text("↗ YT", fontSize = 11.sp) }
            if (hostId == currentUserId) {
                OutlinedButton(onClick = { onAction("toggle_host_only", JSONObject()) }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(30.dp)) {
                    Text(if (hostOnly) "🔒 Host" else "🔓 Tự do", fontSize = 11.sp)
                }
            }
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            WATCH_REACT_EMOJIS.forEach { em ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF1E293B),
                    modifier = Modifier.clickable {
                        onLocalReact(em)
                        onAction("react", JSONObject().put("emoji", em))
                    }
                ) {
                    Text(em, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                }
            }
        }
        if (queueArr.length() > 0) {
            Text("Hàng đợi: ${queueArr.length()} video", color = Color(0xFF94A3B8), fontSize = 11.sp)
        }
    } else {
        Text(
            "Dán link YouTube hoặc tìm kiếm để bắt đầu rạp phim mini cùng nhau!",
            color = Color(0xFF94A3B8),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
        )
    }
}

@Composable
private fun CaroPanel(
    room: JSONObject,
    currentUserId: String,
    onAction: (String, JSONObject) -> Unit
) {
    val size = room.optInt("size", 15)
    val boardArr = room.optJSONArray("board") ?: JSONArray()
    val status = room.optString("status", "waiting")
    val turn = room.optString("turn", "X")
    val playerX = room.optString("playerX")
    val playerO = room.optString("playerO")
    val playerXName = room.optString("playerXName")
    val playerOName = room.optString("playerOName")
    val winnerId = room.optString("winnerId")
    val winnerName = room.optString("winnerName")
    val myMark = when (currentUserId) {
        playerX -> "X"
        playerO -> "O"
        else -> ""
    }
    val lastMove = room.optJSONArray("lastMove")
    val lastR = lastMove?.optInt(0, -1) ?: -1
    val lastC = lastMove?.optInt(1, -1) ?: -1
    val winSet = remember(room) {
        val wl = room.optJSONArray("winLine") ?: JSONArray()
        (0 until wl.length()).mapNotNull { i ->
            val p = wl.optJSONArray(i) ?: return@mapNotNull null
            "${p.optInt(0)}:${p.optInt(1)}"
        }.toSet()
    }

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = when (status) {
                "waiting" -> "Đang chờ người chơi thứ 2..."
                "finished" -> if (winnerId.isNotBlank() && winnerId != "null") "🏆 $winnerName thắng!" else "🤝 Hòa!"
                else -> "Lượt $turn (${if (turn == "X") playerXName else playerOName})${if (myMark == turn) " · Bạn!" else ""}"
            },
            color = if (status == "finished") Color(0xFFFBBF24) else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        if (status == "waiting" && currentUserId != playerX) {
            Button(onClick = { onAction("join", JSONObject()) }, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(30.dp)) {
                Text("Tham gia", fontSize = 11.sp)
            }
        } else if (status == "playing" && myMark.isNotEmpty()) {
            OutlinedButton(onClick = { onAction("resign", JSONObject()) }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(30.dp)) {
                Text("Xin thua", fontSize = 11.sp, color = Color(0xFFFDA4AF))
            }
        } else if (status == "finished") {
            Button(onClick = { onAction("start", JSONObject().put("rematch", true)) }, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(30.dp)) {
                Text("Chơi lại", fontSize = 11.sp)
            }
        }
    }

    val cellSize = 26.dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(270.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0F172A))
            .horizontalScroll(rememberScrollState())
            .verticalScroll(rememberScrollState())
            .padding(4.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            for (r in 0 until size) {
                Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    for (c in 0 until size) {
                        val v = boardArr.optInt(r * size + c, 0)
                        val isLast = r == lastR && c == lastC
                        val isWin = winSet.contains("$r:$c")
                        Box(
                            modifier = Modifier
                                .size(cellSize)
                                .background(
                                    when {
                                        isWin -> Color(0xFFFBBF24).copy(alpha = 0.35f)
                                        isLast -> Color(0xFF22D3EE).copy(alpha = 0.22f)
                                        else -> Color(0xFF1E293B)
                                    }
                                )
                                .clickable {
                                    if (status == "playing" && myMark == turn && v == 0) {
                                        onAction("move", JSONObject().put("row", r).put("col", c))
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (v == 1) Text("X", color = Color(0xFF22D3EE), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            if (v == 2) Text("O", color = Color(0xFFFB7185), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WatchPartyWebPlayer(
    youtubeId: String,
    isPlaying: Boolean,
    positionMs: Long,
    onEnded: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val latestOnEnded by rememberUpdatedState(onEnded)
    val latestPlaying by rememberUpdatedState(isPlaying)
    val latestPosMs by rememberUpdatedState(positionMs)

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var playerReady by remember(youtubeId) { mutableStateOf(false) }
    var loadedVid by remember { mutableStateOf(youtubeId) }
    var errorCode by remember(youtubeId) { mutableStateOf<Int?>(null) }
    var customView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val startSec = remember(youtubeId) { (positionMs / 1000L).coerceAtLeast(0L) }
    val embedBase = "https://zager-server.24hpage.workers.dev/watch-embed"
    val initialUrl = remember(youtubeId) {
        "$embedBase?vid=${Uri.encode(youtubeId)}&start=$startSec&play=${if (isPlaying) 1 else 0}"
    }

    LaunchedEffect(youtubeId, playerReady) {
        if (!playerReady) {
            delay(12_000L)
            if (!playerReady && errorCode == null) {
                errorCode = -408
            }
        }
    }

    LaunchedEffect(playerReady, youtubeId) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (playerReady && youtubeId.isNotBlank() && loadedVid != youtubeId) {
            loadedVid = youtubeId
            val sec = (latestPosMs / 1000.0).coerceAtLeast(0.0)
            wv.evaluateJavascript("loadVid('$youtubeId',$sec,$latestPlaying);", null)
        }
    }

    LaunchedEffect(playerReady, isPlaying) {
        if (playerReady) {
            webViewRef?.evaluateJavascript("setPlay($isPlaying);", null)
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    setBackgroundColor(AndroidColor.BLACK)
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    // Remove "; wv" token so YouTube doesn't serve a restricted/blank embedded view
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = object : WebChromeClient() {
                        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                            customView = view
                            customViewCallback = callback
                        }

                        override fun onHideCustomView() {
                            customView = null
                            customViewCallback?.onCustomViewHidden()
                            customViewCallback = null
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val url = request?.url ?: return false
                            val host = url.host.orEmpty()
                            if (host.contains("zager-server.24hpage.workers.dev") ||
                                host.contains("youtube.com") ||
                                host.contains("youtube-nocookie.com") ||
                                host.contains("googlevideo.com") ||
                                host.contains("ytimg.com")
                            ) {
                                return false
                            }
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                            return true
                        }

                        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                            if (request?.isForMainFrame == true) {
                                Log.w("ZagerWP", "MainFrame Err ${error?.errorCode}: ${error?.description}")
                                post { errorCode = error?.errorCode ?: -1 }
                            }
                        }
                    }
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onReady() {
                                post {
                                    playerReady = true
                                    errorCode = null
                                }
                            }

                            @JavascriptInterface
                            fun onState(state: Int) {
                                if (state == 1) post { playerReady = true; errorCode = null }
                            }

                            @JavascriptInterface
                            fun onTime(posMs: Long, durMs: Long) {}

                            @JavascriptInterface
                            fun onEnded() {
                                post { latestOnEnded() }
                            }

                            @JavascriptInterface
                            fun onError(code: Int) {
                                Log.e("ZagerWP", "YT error=$code vid=$loadedVid")
                                post { errorCode = code }
                            }
                        },
                        "ZagerWP"
                    )
                    onResume()
                    resumeTimers()
                    loadUrl(initialUrl)
                    webViewRef = this
                }
            },
            update = { wv ->
                wv.onResume()
                wv.resumeTimers()
            }
        )

        if (!playerReady && errorCode == null) {
            AsyncImage(
                model = "https://i.ytimg.com/vi/$youtubeId/hqdefault.jpg",
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color(0xFF22D3EE), modifier = Modifier.size(30.dp))
            }
        }

        val err = errorCode
        if (err != null) {
            val reason = when (err) {
                101, 150 -> "Chủ kênh chặn phát nhúng — mở trực tiếp trên YouTube"
                153 -> "YouTube từ chối nhúng (lỗi 153) — mở trên YouTube"
                100 -> "Video không tồn tại hoặc đã bị ẩn"
                2 -> "Link / ID YouTube không hợp lệ"
                -408 -> "Tải video quá lâu — kiểm tra mạng hoặc mở trên YouTube"
                else -> "Không phát được trong ứng dụng (mã $err)"
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xE60B1120))
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(reason, color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$youtubeId")))
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) { Text("Mở YouTube", fontSize = 12.sp, color = Color.White, fontWeight = FontWeight.Bold) }
                    OutlinedButton(
                        onClick = {
                            errorCode = null
                            playerReady = false
                            webViewRef?.loadUrl("$embedBase?vid=${Uri.encode(youtubeId)}&start=$startSec&play=${if (latestPlaying) 1 else 0}")
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) { Text("Thử lại", fontSize = 12.sp) }
                }
            }
        }
    }

    val fsView = customView
    if (fsView != null) {
        Dialog(
            onDismissRequest = {
                customView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                factory = { ctxFs ->
                    FrameLayout(ctxFs).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        (fsView.parent as? ViewGroup)?.removeView(fsView)
                        addView(fsView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    }
                }
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            customViewCallback?.onCustomViewHidden()
            customView = null
            customViewCallback = null
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webViewRef = null
        }
    }
}

@Composable
private fun CountdownBar(deadlineMs: Long, totalMs: Long, onTimeout: () -> Unit) {
    val clockOffset by ActivitySessionStore.serverClockOffsetMs.collectAsState()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis() + clockOffset) }
    var fired by remember(deadlineMs) { mutableStateOf(false) }
    LaunchedEffect(deadlineMs, clockOffset) {
        while (deadlineMs > 0L) {
            nowMs = System.currentTimeMillis() + clockOffset
            if (nowMs >= deadlineMs) {
                if (!fired) {
                    fired = true
                    onTimeout()
                }
                break
            }
            delay(250L)
        }
    }
    val rem = (deadlineMs - nowMs).coerceAtLeast(0L)
    val frac = (rem.toFloat() / totalMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LinearProgressIndicator(
            progress = { frac },
            modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(999.dp)),
            color = if (frac < 0.3f) Color(0xFFF43F5E) else Color(0xFF22D3EE),
            trackColor = Color(0xFF334155)
        )
        Text("${((rem + 999L) / 1000L)}s", color = Color(0xFFE2E8F0), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun WordChainPanel(
    room: JSONObject,
    currentUserId: String,
    onAction: (String, JSONObject) -> Unit
) {
    var input by remember { mutableStateOf("") }
    val status = room.optString("status", "lobby")
    val currentWord = room.optString("currentWord")
    val needStart = currentWord.split(" ").lastOrNull().orEmpty()
    val turnUserId = room.optString("currentTurnUserId")
    val isMyTurn = status == "playing" && turnUserId == currentUserId
    val deadline = room.optLong("turnDeadline", 0L)
    val playersArr = room.optJSONArray("players") ?: JSONArray()
    val joined = (0 until playersArr.length()).any { playersArr.optJSONObject(it)?.optString("userId") == currentUserId }
    val histArr = room.optJSONArray("history") ?: JSONArray()

    Text(
        "Từ hiện tại: $currentWord  →  nối tiếp bằng \"$needStart\"",
        color = Color(0xFF22D3EE),
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp
    )
    if (status == "playing" && deadline > 0L) {
        CountdownBar(deadline, 20_000L) { onAction("timeout", JSONObject()) }
    }
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val startIdx = (histArr.length() - 10).coerceAtLeast(0)
        for (i in startIdx until histArr.length()) {
            val h = histArr.optJSONObject(i) ?: continue
            Surface(shape = RoundedCornerShape(999.dp), color = Color(0xFF1E293B)) {
                Text(h.optString("word"), color = Color(0xFFE2E8F0), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
            }
        }
    }
    when (status) {
        "lobby" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${playersArr.length()} người chơi", color = Color(0xFF94A3B8), fontSize = 12.sp)
            if (!joined) Button(onClick = { onAction("join", JSONObject()) }) { Text("Tham gia") }
            if (playersArr.length() >= 2) Button(onClick = { onAction("begin", JSONObject()) }) { Text("Bắt đầu") }
        }
        "playing" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                enabled = isMyTurn,
                placeholder = { Text(if (isMyTurn) "Bắt đầu bằng '$needStart'..." else "Đợi đối thủ...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = isMyTurn && input.isNotBlank(),
                onClick = {
                    onAction("submit", JSONObject().put("word", input.trim()))
                    input = ""
                },
                modifier = Modifier.height(44.dp)
            ) { Text("Gửi", fontSize = 12.sp) }
        }
        else -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("🏆 ${room.optString("winnerName")} chiến thắng!", color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold)
            Button(onClick = { onAction("start", JSONObject()) }) { Text("Chơi lại") }
        }
    }
}

@Composable
private fun DrawGuessPanel(
    room: JSONObject,
    currentUserId: String,
    onAction: (String, JSONObject) -> Unit,
    onLocalStroke: (JSONObject) -> Unit
) {
    var guess by remember { mutableStateOf("") }
    val status = room.optString("status", "drawing")
    val drawerId = room.optString("drawerId")
    val isDrawer = drawerId == currentUserId
    val round = room.optInt("round", 1)
    val totalRounds = room.optInt("totalRounds", 4)
    val deadline = room.optLong("roundDeadline", 0L)
    val secretWord = room.optString("secretWord").takeIf { it.isNotBlank() && it != "null" }
    val wordHint = room.optString("wordHint")
    val scoresObj = room.optJSONObject("scores") ?: JSONObject()
    val playersArr = room.optJSONArray("players") ?: JSONArray()
    val guessedArr = room.optJSONArray("guessedIds") ?: JSONArray()
    val alreadyGuessed = (0 until guessedArr.length()).any { guessedArr.optString(it) == currentUserId }
    val guessesArr = room.optJSONArray("guesses") ?: JSONArray()

    Text(
        "Vòng $round/$totalRounds · ${room.optString("category")} · " +
            if (isDrawer || status != "drawing") "Từ: ${secretWord ?: wordHint}" else "Đoán: $wordHint",
        color = if (isDrawer) Color(0xFFFBBF24) else Color(0xFF22D3EE),
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp
    )
    if (status == "drawing" && deadline > 0L) {
        CountdownBar(deadline, 60_000L) { onAction("timeout", JSONObject()) }
    }
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (i in 0 until playersArr.length()) {
            val p = playersArr.optJSONObject(i) ?: continue
            val uid = p.optString("userId")
            Surface(shape = RoundedCornerShape(999.dp), color = Color(0xFF1E293B)) {
                Text(
                    "${if (uid == drawerId) "🎨 " else ""}${p.optString("displayName")}: ${scoresObj.optInt(uid, 0)}",
                    color = Color.White,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }

    WhiteboardPanel(
        room = room,
        activityId = "drawguess",
        canDraw = isDrawer && status == "drawing",
        allowExport = false,
        onStrokeBatch = { batch -> onAction("strokes", JSONObject().put("strokes", batch)) },
        onLocalStroke = onLocalStroke,
        onUndo = { onAction("undo", JSONObject()) },
        onClear = { onAction("clear", JSONObject()) },
        onExportUri = {}
    )

    when {
        isDrawer && status == "drawing" -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(onClick = { onAction("reveal_hint", JSONObject()) }, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(32.dp)) {
                Text("💡 Gợi ý", fontSize = 11.sp)
            }
            OutlinedButton(onClick = { onAction("skip_round", JSONObject()) }, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(32.dp)) {
                Text("Bỏ qua", fontSize = 11.sp)
            }
        }
        status == "drawing" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = guess,
                onValueChange = { guess = it },
                enabled = !alreadyGuessed,
                placeholder = { Text(if (alreadyGuessed) "Đã đoán đúng!" else "Nhập đáp án...", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                enabled = !alreadyGuessed && guess.isNotBlank(),
                onClick = {
                    onAction("guess", JSONObject().put("text", guess.trim()))
                    guess = ""
                },
                modifier = Modifier.height(44.dp)
            ) { Text("Đoán", fontSize = 12.sp) }
        }
        status == "round_end" -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Đáp án: ${secretWord ?: ""}", color = Color(0xFF22C55E), fontWeight = FontWeight.Bold)
            Button(onClick = { onAction("next_round", JSONObject()) }) {
                Text(if (round >= totalRounds) "Tổng kết" else "Vòng tiếp")
            }
        }
        else -> Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("🏆 ${room.optString("winnerName")}", color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold)
            Button(onClick = { onAction("start", JSONObject()) }) { Text("Chơi lại") }
        }
    }

    if (guessesArr.length() > 0) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val st = (guessesArr.length() - 5).coerceAtLeast(0)
            for (i in st until guessesArr.length()) {
                val g = guessesArr.optJSONObject(i) ?: continue
                Text(
                    "${g.optString("name")}: ${g.optString("text")}",
                    color = if (g.optBoolean("correct")) Color(0xFF22C55E) else Color(0xFFCBD5E1),
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun SpinWheelPanel(
    room: JSONObject,
    presets: List<ActivityWheelPreset>,
    onAction: (String, JSONObject) -> Unit
) {
    val optsArr = room.optJSONArray("options") ?: JSONArray()
    val options = remember(room) { (0 until optsArr.length()).map { optsArr.optString(it) }.filter { it.isNotBlank() } }
    val spinId = room.optInt("spinId", 0)
    val winnerIndex = room.optInt("winnerIndex", -1)
    val extraTurns = room.optInt("extraTurns", 5)
    val winnerLabel = room.optString("winnerLabel")
    val angle = remember { Animatable(0f) }
    var lastSpinId by remember { mutableIntStateOf(0) }
    var editOpen by remember { mutableStateOf(false) }
    var editText by remember { mutableStateOf(options.joinToString(", ")) }

    LaunchedEffect(spinId, winnerIndex) {
        if (spinId > 0 && spinId != lastSpinId && winnerIndex >= 0 && options.isNotEmpty()) {
            lastSpinId = spinId
            val sliceDeg = 360f / options.size
            val target = (kotlin.math.floor(angle.value / 360f) + 1f) * 360f +
                extraTurns * 360f + (360f - (winnerIndex * sliceDeg + sliceDeg / 2f))
            angle.animateTo(target, tween(durationMillis = 4200, easing = CubicBezierEasing(0.16f, 0.84f, 0.2f, 1f)))
        }
    }

    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.forEach { p ->
            OutlinedButton(
                onClick = { onAction("start", JSONObject().put("presetId", p.id)) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.height(30.dp)
            ) { Text(p.label, fontSize = 11.sp) }
        }
    }

    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.TopCenter) {
        Canvas(modifier = Modifier.size(210.dp).padding(top = 12.dp)) {
            val n = options.size.coerceAtLeast(1)
            val sweep = 360f / n
            val rad = min(size.width, size.height) / 2f
            val center = Offset(size.width / 2f, size.height / 2f)
            rotate(degrees = angle.value, pivot = center) {
                for (i in 0 until n) {
                    val startAngle = i * sweep - 90f
                    drawArc(
                        color = WHEEL_SLICE_COLORS[i % WHEEL_SLICE_COLORS.size],
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = true,
                        topLeft = Offset(center.x - rad, center.y - rad),
                        size = Size(rad * 2f, rad * 2f)
                    )
                    val labelAngle = Math.toRadians((startAngle + sweep / 2f).toDouble())
                    val tx = (center.x + cos(labelAngle) * rad * 0.58f).toFloat()
                    val ty = (center.y + sin(labelAngle) * rad * 0.58f).toFloat()
                    val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                        color = AndroidColor.WHITE
                        textSize = 26f
                        textAlign = AndroidPaint.Align.CENTER
                        isFakeBoldText = true
                    }
                    drawContext.canvas.nativeCanvas.drawText(options.getOrElse(i) { "" }.take(10), tx, ty + 8f, p)
                }
                drawCircle(Color(0xFF0F172A), radius = 20.dp.toPx(), center = center)
                drawCircle(Color(0xFF22D3EE), radius = 20.dp.toPx(), center = center, style = Stroke(width = 3.dp.toPx()))
            }
        }
        Text("▼", color = Color(0xFFFBBF24), fontSize = 20.sp, fontWeight = FontWeight.Black)
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = { onAction("spin", JSONObject().put("postResult", true)) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF06B6D4))) {
            Text("🎯 QUAY NGAY!", color = Color(0xFF071014), fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(8.dp))
        OutlinedButton(onClick = { editText = options.joinToString(", "); editOpen = true }) { Text("Sửa") }
    }
    if (winnerLabel.isNotBlank()) {
        Text("Kết quả: $winnerLabel", color = Color(0xFFFBBF24), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
    if (editOpen) {
        Dialog(onDismissRequest = { editOpen = false }) {
            Surface(shape = RoundedCornerShape(18.dp), color = Color(0xFF0F172A)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nhập lựa chọn (cách nhau bởi dấu phẩy)", color = Color.White, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = editText, onValueChange = { editText = it }, maxLines = 4, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { editOpen = false }) { Text("Hủy") }
                        Button(onClick = {
                            val arr = JSONArray()
                            editText.split(",").map { it.trim() }.filter { it.isNotEmpty() }.take(16).forEach { arr.put(it) }
                            if (arr.length() >= 2) onAction("update_options", JSONObject().put("options", arr))
                            editOpen = false
                        }) { Text("Lưu") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TriviaPanel(
    room: JSONObject,
    currentUserId: String,
    categories: List<String>,
    onAction: (String, JSONObject) -> Unit
) {
    val status = room.optString("status", "question")
    val qObj = room.optJSONObject("question")
    val answersObj = room.optJSONObject("answers") ?: JSONObject()
    val scoresObj = room.optJSONObject("scores") ?: JSONObject()
    val playersArr = room.optJSONArray("players") ?: JSONArray()
    val curIdx = room.optInt("currentIndex", 0)
    val totalQ = room.optInt("totalQuestions", 5)
    val deadline = room.optLong("questionDeadline", 0L)
    var localPick by remember(curIdx, deadline) { mutableStateOf<Int?>(null) }
    val serverHasAnswered = answersObj.has(currentUserId)
    val serverMyPick = if (serverHasAnswered) answersObj.optInt(currentUserId, -1) else -1
    val effectivePick = if (serverMyPick >= 0) serverMyPick else (localPick ?: -1)
    val hasAnswered = serverHasAnswered || localPick != null
    val answeredCount = room.optInt("answeredCount", answersObj.length())
    val totalPlayers = playersArr.length().coerceAtLeast(1)

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("${qObj?.optString("cat") ?: room.optString("category")} · Câu ${(curIdx + 1).coerceAtMost(totalQ)}/$totalQ", color = Color(0xFF94A3B8), fontSize = 11.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until playersArr.length()) {
                val p = playersArr.optJSONObject(i) ?: continue
                val uid = p.optString("userId")
                Text("${p.optString("displayName")}: ${scoresObj.optInt(uid, 0)}", color = Color(0xFF22D3EE), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    if (status == "question" && deadline > 0L) {
        CountdownBar(deadline, 15_000L) { onAction("timeout", JSONObject()) }
    }
    if (status == "finished") {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("🏆 ${room.optString("winnerName")}", color = Color(0xFFFBBF24), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                categories.forEach { cat ->
                    OutlinedButton(
                        onClick = { onAction("start", JSONObject().put("category", cat).put("totalQuestions", 5)) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) { Text(cat, fontSize = 11.sp) }
                }
            }
        }
    } else if (qObj != null) {
        Text(qObj.optString("q"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        val opts = qObj.optJSONArray("options") ?: JSONArray()
        val correctAns = qObj.optInt("answer", -1)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until opts.length()) {
                val isPicked = i == effectivePick
                val isCorrect = i == correctAns
                val bg = when {
                    status == "reveal" && isCorrect -> Color(0xFF16A34A).copy(alpha = 0.38f)
                    status == "reveal" && isPicked -> Color(0xFFE11D48).copy(alpha = 0.38f)
                    isPicked -> Color(0xFF0E7490).copy(alpha = 0.55f)
                    else -> Color(0xFF1E293B)
                }
                val brd = when {
                    status == "reveal" && isCorrect -> Color(0xFF22C55E)
                    status == "reveal" && isPicked -> Color(0xFFF43F5E)
                    isPicked -> Color(0xFF22D3EE)
                    else -> Color(0xFF334155)
                }
                val badge = when {
                    status == "reveal" && isCorrect -> "✓"
                    status == "reveal" && isPicked -> "✕"
                    isPicked -> "✓ Đã chọn"
                    else -> ""
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = bg,
                    border = BorderStroke(if (isPicked || (status == "reveal" && isCorrect)) 1.5.dp else 1.dp, brd),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = status == "question" && !hasAnswered) {
                            localPick = i
                            onAction("answer", JSONObject().put("optionIndex", i))
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${"ABCD"[i]}. ${opts.optString(i)}",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (badge.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                badge,
                                color = when {
                                    status == "reveal" && isCorrect -> Color(0xFF4ADE80)
                                    status == "reveal" && isPicked -> Color(0xFFFDA4AF)
                                    else -> Color(0xFF22D3EE)
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
        if (status == "question" && hasAnswered) {
            Text(
                text = if (effectivePick in 0..3) {
                    "✓ Bạn đã chọn ${"ABCD"[effectivePick]} — đang chờ đối thủ ($answeredCount/$totalPlayers)..."
                } else {
                    "✓ Đã ghi nhận câu trả lời — đang chờ đối thủ ($answeredCount/$totalPlayers)..."
                },
                color = Color(0xFF22D3EE),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (status == "reveal") {
            val resultMsg = when {
                effectivePick == correctAns && correctAns >= 0 -> "🎉 Chính xác!"
                effectivePick in 0..3 && correctAns in 0..3 -> "❌ Chưa đúng — đáp án là ${"ABCD"[correctAns]}"
                else -> "Hết giờ!"
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    resultMsg,
                    color = if (effectivePick == correctAns && correctAns >= 0) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                Button(onClick = { onAction("next", JSONObject()) }) {
                    Text(if (curIdx + 1 >= totalQ) "Xem kết quả" else "Câu tiếp →")
                }
            }
        }
    }
}
