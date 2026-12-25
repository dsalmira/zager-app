package com.zager.app.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.zager.app.data.ListenPlaylist
import com.zager.app.data.ListenTogetherState
import com.zager.app.data.LyricsResult
import com.zager.app.data.MusicTrack
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

fun formatListenTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60L
    val s = totalSec % 60L
    return "%02d:%02d".format(m, s)
}

fun extractYoutubeVideoId(raw: String): String {
    val s = raw.trim()
    if (Regex("^[a-zA-Z0-9_-]{11}$").matches(s)) return s
    val m = Regex(
        "(?:youtube\\.com/(?:watch\\?v=|shorts/|embed/|live/)|youtu\\.be/)([a-zA-Z0-9_-]{11})",
        RegexOption.IGNORE_CASE
    ).find(s)
    return m?.groupValues?.getOrNull(1).orEmpty()
}

private fun sourceBadgeMeta(sourceType: String): Pair<String, Color> = when (sourceType) {
    "youtube" -> "YT" to Color(0xFFEF4444)
    "file" -> "FILE" to Color(0xFF10B981)
    else -> "30s" to Color(0xFFF59E0B)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeSyncedPlayer(
    youtubeId: String,
    isPlaying: Boolean,
    initialPositionMs: Long,
    seekRequest: Pair<Long, Long>?,
    volume: Float,
    showMv: Boolean,
    onTimeUpdate: (posMs: Long, durMs: Long) -> Unit,
    onEnded: () -> Unit,
    modifier: Modifier = Modifier,
    embedOrigin: String = "https://zager-server.24hpage.workers.dev"
) {
    val latestOnTime by rememberUpdatedState(onTimeUpdate)
    val latestOnEnded by rememberUpdatedState(onEnded)
    val latestPlaying by rememberUpdatedState(isPlaying)
    val latestVol by rememberUpdatedState(volume)
    val latestInitPos by rememberUpdatedState(initialPositionMs)

    val safeOrigin = embedOrigin.trimEnd('/')
    val initialVid = remember { youtubeId }
    val initialStartSec = remember { (initialPositionMs / 1000L).coerceAtLeast(0L) }
    val initialAutoplay = remember { if (isPlaying) 1 else 0 }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var playerReady by remember { mutableStateOf(false) }
    var loadedVid by remember { mutableStateOf(initialVid) }

    val htmlContent = remember(initialVid) {
        val encOrigin = Uri.encode(safeOrigin)
        val src = "https://www.youtube.com/embed/$initialVid" +
            "?enablejsapi=1&autoplay=$initialAutoplay&playsinline=1&controls=1&rel=0" +
            "&start=$initialStartSec&origin=$encOrigin&widget_referrer=$encOrigin"
        """
        <!doctype html><html><head>
        <meta name="viewport" content="width=device-width,initial-scale=1.0,maximum-scale=1.0">
        <meta name="referrer" content="strict-origin-when-cross-origin">
        <style>html,body,iframe{margin:0;padding:0;width:100%;height:100%;border:0;background:#000;overflow:hidden;}</style>
        </head>
        <body>
        <iframe id="p" width="100%" height="100%" src="$src"
          frameborder="0"
          referrerpolicy="strict-origin-when-cross-origin"
          allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
          allowfullscreen></iframe>
        <script>
          var player=null,ready=false,pending=null,timer=null,curVol=${latestVol.coerceIn(0f, 1f)};
          function sendState(){
            if(!ready||!player||!window.ZagerYT)return;
            try{
              var c=Math.max(0,Math.round((player.getCurrentTime()||0)*1000));
              var d=Math.max(0,Math.round((player.getDuration()||0)*1000));
              window.ZagerYT.onTime(c,d);
            }catch(e){}
          }
          function applyAudio(vol){
            if(typeof vol==='number') curVol=Math.max(0,Math.min(1,vol));
            if(!player)return;
            try{
              if(typeof player.unMute==='function') player.unMute();
              if(typeof player.setVolume==='function') player.setVolume(Math.round(curVol*100));
            }catch(e){}
          }
          function loadVid(id,sec,play,vol){
            if(typeof vol==='number') curVol=Math.max(0,Math.min(1,vol));
            if(!ready||!player){pending={id:id,sec:sec,play:play,vol:curVol};return;}
            try{
              applyAudio(curVol);
              if(play) player.loadVideoById({videoId:id,startSeconds:sec||0});
              else player.cueVideoById({videoId:id,startSeconds:sec||0});
            }catch(e){}
          }
          function setPlay(p){
            if(!ready||!player)return;
            try{
              if(p){ applyAudio(curVol); player.playVideo(); }
              else player.pauseVideo();
            }catch(e){}
          }
          function seekMs(ms){if(!ready||!player)return;try{player.seekTo(Math.max(0,ms/1000),true);}catch(e){}}
          function setVol(v){applyAudio(v);}
          function onYouTubeIframeAPIReady(){
            try{
              player=new YT.Player('p',{
                events:{
                  onReady:function(){
                    ready=true;
                    applyAudio(curVol);
                    if(window.ZagerYT)window.ZagerYT.onReady();
                    if(pending){var x=pending;pending=null;loadVid(x.id,x.sec,x.play,x.vol);}
                    else if($initialAutoplay===1){try{player.playVideo();}catch(e){}}
                    if(timer)clearInterval(timer);
                    timer=setInterval(sendState,500);
                  },
                  onStateChange:function(ev){
                    if(ev.data===1) applyAudio(curVol);
                    if(ev.data===0&&window.ZagerYT)window.ZagerYT.onEnded();
                  },
                  onError:function(ev){
                    if(window.ZagerYT)window.ZagerYT.onError(Number(ev&&ev.data||-1));
                  }
                }
              });
            }catch(e){
              if(window.ZagerYT)window.ZagerYT.onError(-99);
            }
          }
        </script>
        <script src="https://www.youtube.com/iframe_api"></script>
        </body></html>
        """.trimIndent()
    }

    LaunchedEffect(playerReady, youtubeId) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (playerReady && youtubeId.isNotBlank() && loadedVid != youtubeId) {
            loadedVid = youtubeId
            val startSec = (latestInitPos / 1000.0).coerceAtLeast(0.0)
            wv.evaluateJavascript("loadVid('$youtubeId',$startSec,$latestPlaying,$latestVol);", null)
        }
    }
    LaunchedEffect(playerReady, isPlaying) {
        if (playerReady) webViewRef?.evaluateJavascript("setPlay($isPlaying);", null)
    }
    LaunchedEffect(playerReady, volume) {
        if (playerReady) webViewRef?.evaluateJavascript("setVol(${volume.coerceIn(0f, 1f)});", null)
    }
    LaunchedEffect(playerReady, seekRequest?.first) {
        val req = seekRequest ?: return@LaunchedEffect
        if (playerReady) webViewRef?.evaluateJavascript("seekMs(${req.second.coerceAtLeast(0L)});", null)
    }

    val boxModifier = if (showMv) {
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black)
    } else {
        // Keep >=200px viewport so YouTube IFrame & Chromium media engine don't throttle/block audio
        modifier
            .width(240.dp)
            .height(135.dp)
            .offset(x = (-1000).dp)
            .alpha(0.02f)
    }

    Box(modifier = boxModifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.javaScriptCanOpenWindowsAutomatically = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                            Log.d("ZagerYT", "JS[${msg.messageLevel()}]: ${msg.message()}")
                            return true
                        }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            Log.w("ZagerYT", "WebErr ${error?.errorCode}: ${error?.description} url=${request?.url}")
                        }
                    }
                    addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onReady() {
                                Log.d("ZagerYT", "Player ready vid=$loadedVid")
                                post { playerReady = true }
                            }

                            @JavascriptInterface
                            fun onTime(posMs: Long, durMs: Long) {
                                post { latestOnTime(posMs, durMs) }
                            }

                            @JavascriptInterface
                            fun onEnded() {
                                post { latestOnEnded() }
                            }

                            @JavascriptInterface
                            fun onError(code: Int) {
                                Log.e("ZagerYT", "YouTube Player Error code=$code vid=$loadedVid")
                                val reason = when (code) {
                                    2 -> "ID video không hợp lệ"
                                    5 -> "Lỗi trình phát HTML5"
                                    100 -> "Video không tồn tại hoặc bị ẩn"
                                    101, 150 -> "Chủ kênh chặn phát nhúng — thử bài khác hoặc tab File MP3"
                                    153 -> "YouTube từ chối nhúng (lỗi Referer 153)"
                                    else -> "Không phát được video (mã $code)"
                                }
                                post { Toast.makeText(ctx, "YouTube: $reason", Toast.LENGTH_LONG).show() }
                            }
                        },
                        "ZagerYT"
                    )
                    loadDataWithBaseURL("$safeOrigin/", htmlContent, "text/html", "UTF-8", null)
                    webViewRef = this
                }
            }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.apply {
                stopLoading()
                destroy()
            }
            webViewRef = null
        }
    }
}

@Composable
fun YouTubeMvHost(
    webView: WebView?,
    showMv: Boolean,
    modifier: Modifier = Modifier
) {
    if (webView == null) return
    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    val hostModifier = if (showMv) {
        modifier
            .offset { IntOffset(dragX.roundToInt(), dragY.roundToInt()) }
            .width(296.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xE60F172A))
    } else {
        // Keep WebView attached & >=200px so closing mini MV never fires onDetachedFromWindow or freezes audio
        modifier
            .width(240.dp)
            .height(135.dp)
            .offset(x = (-1000).dp)
            .alpha(0.02f)
    }
    Column(modifier = hostModifier) {
        if (showMv) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .background(Color(0xFF0F172A))
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            dragX = (dragX + dragAmount.x).coerceIn(-650f, 120f)
                            dragY = (dragY + dragAmount.y).coerceIn(-360f, 1100f)
                        }
                    }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.DragIndicator, contentDescription = "Kéo để di chuyển", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Kéo di chuyển MV", color = Color(0xFF94A3B8), fontSize = 10.sp)
            }
        }
        Box(
            modifier = if (showMv) Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
            else Modifier.fillMaxSize()
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    android.widget.FrameLayout(ctx).apply {
                        layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { holder ->
                    val parent = webView.parent as? android.view.ViewGroup
                    if (parent !== holder) {
                        parent?.removeView(webView)
                        holder.removeAllViews()
                        holder.addView(
                            webView,
                            android.widget.FrameLayout.LayoutParams(
                                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                            )
                        )
                    }
                }
            )
        }
    }
    DisposableEffect(webView) {
        onDispose {
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.layout(0, 0, 480, 270)
            com.zager.app.util.ListenTogetherService.onWebViewDetached()
        }
    }
}

@Composable
fun FloatingListenReactions(
    reactions: List<Pair<Long, String>>,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        reactions.forEachIndexed { idx, (id, emoji) ->
            val progress = remember(id) { Animatable(0f) }
            LaunchedEffect(id) {
                progress.animateTo(1f, animationSpec = tween(durationMillis = 1600))
            }
            val xOff = -28 - ((idx % 4) * 26)
            val yOff = -40 - (progress.value * 165f).roundToInt()
            Text(
                text = emoji,
                fontSize = 28.sp,
                modifier = Modifier
                    .offset { IntOffset(xOff, yOff) }
                    .alpha((1f - progress.value).coerceIn(0f, 1f))
            )
        }
    }
}

@Composable
fun ListenTogetherBanner(
    state: ListenTogetherState,
    currentUserId: String,
    positionMs: Long,
    durationMs: Long,
    volume: Float,
    onJoin: () -> Unit,
    onDismissInvite: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onSkip: () -> Unit,
    onResync: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddSong: () -> Unit,
    onToggleMv: () -> Unit,
    onToggleHostOnly: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onReact: (String) -> Unit,
    onCloseOrLeave: () -> Unit,
    sleepTimerLabel: String = "",
    onOpenLyrics: () -> Unit = {},
    onToggleLoop: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onSaveTrack: () -> Unit = {},
    onOpenSleepTimer: () -> Unit = {}
) {
    val track = state.currentTrack
    val isHost = state.hostUserId == currentUserId
    val canControl = !state.hostOnly || isHost
    val (badgeText, badgeColor) = sourceBadgeMeta(track.sourceType)
    var showVolumeRow by remember { mutableStateOf(false) }
    var draggingSeek by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val effectiveDurMs = if (durationMs > 0L) durationMs else (track.durationSec * 1000L)
    val sliderFraction = if (draggingSeek) {
        dragFraction
    } else if (effectiveDurMs > 0L) {
        (positionMs.toFloat() / effectiveDurMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.94f),
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (!state.joined) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("🎧", fontSize = 18.sp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${state.hostName.ifBlank { "Thành viên" }} đang phát: ${track.title}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(color = badgeColor, shape = RoundedCornerShape(4.dp)) {
                            Text(badgeText, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                        }
                    }
                    Text(
                        track.artist.ifBlank { "Bấm Tham gia để đồng bộ nhạc" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(onClick = onJoin, modifier = Modifier.height(32.dp)) {
                    Text("Tham gia", fontSize = 12.sp)
                }
                IconButton(onClick = onDismissInvite, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Ẩn", modifier = Modifier.size(16.dp))
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (track.artworkUrl.startsWith("https://")) {
                        AsyncImage(
                            model = track.artworkUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeColor.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("🎧", fontSize = 17.sp)
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(color = badgeColor, shape = RoundedCornerShape(4.dp)) {
                                Text(badgeText, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                            }
                            Text(
                                track.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (state.hostOnly) {
                                Icon(Icons.Rounded.Lock, contentDescription = "Chỉ chủ phòng", modifier = Modifier.size(12.dp))
                            }
                        }
                        Text(
                            buildString {
                                append(track.artist.ifBlank { "Nhạc chung" })
                                if (state.hostName.isNotBlank()) append(" • 👑 ${state.hostName}")
                                if (state.listeners.isNotEmpty()) {
                                    append(" • 👥 ${state.listeners.size}")
                                    val names = state.listeners.take(3).joinToString(", ") { it.displayName }
                                    if (names.isNotBlank()) append(" ($names)")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onTogglePlay, enabled = canControl, modifier = Modifier.size(28.dp)) {
                        Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Phát/Dừng", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onSkip, enabled = canControl, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Bài tiếp", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onResync, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Refresh, "Đồng bộ", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onCloseOrLeave, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, if (canControl) "Đóng" else "Rời phòng", modifier = Modifier.size(18.dp))
                    }
                }

                // Seekbar + time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Slider(
                        value = sliderFraction,
                        onValueChange = {
                            if (canControl && effectiveDurMs > 0L) {
                                draggingSeek = true
                                dragFraction = it
                            }
                        },
                        onValueChangeFinished = {
                            if (draggingSeek && canControl && effectiveDurMs > 0L) {
                                onSeek((dragFraction * effectiveDurMs).toLong())
                            }
                            draggingSeek = false
                        },
                        enabled = canControl && effectiveDurMs > 0L,
                        modifier = Modifier
                            .weight(1f)
                            .height(22.dp)
                    )
                    Text(
                        "${formatListenTime(if (draggingSeek) (dragFraction * effectiveDurMs).toLong() else positionMs)} / ${formatListenTime(effectiveDurMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp
                    )
                }

                // Action strip: Queue, Add, MV toggle, Host Lock, Volume, Reactions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            modifier = Modifier.clickable { onOpenQueue() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Rounded.QueueMusic, null, modifier = Modifier.size(14.dp))
                                Text("${state.queue.size}", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        IconButton(onClick = onOpenLyrics, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Lyrics, "Lyrics Karaoke", modifier = Modifier.size(17.dp))
                        }
                        IconButton(onClick = onToggleLoop, enabled = canControl, modifier = Modifier.size(28.dp)) {
                            Icon(
                                if (state.loopMode == "one") Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                "Lặp",
                                tint = if (state.loopMode != "off") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        IconButton(onClick = onToggleShuffle, enabled = canControl, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                "Ngẫu nhiên",
                                tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(onClick = onSaveTrack, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.BookmarkAdd, "Lưu vào Playlist", modifier = Modifier.size(16.dp))
                        }
                        if (sleepTimerLabel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                modifier = Modifier.clickable { onOpenSleepTimer() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(Icons.Rounded.Timer, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                                    Text(sleepTimerLabel, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        } else {
                            IconButton(onClick = onOpenSleepTimer, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Timer, "Hẹn giờ tắt", modifier = Modifier.size(16.dp))
                            }
                        }
                        IconButton(onClick = onAddSong, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Add, "Thêm bài", modifier = Modifier.size(17.dp))
                        }
                        if (track.sourceType == "youtube") {
                            IconButton(onClick = onToggleMv, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    Icons.Rounded.Videocam,
                                    "MV",
                                    tint = if (state.showMv) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        if (isHost) {
                            IconButton(onClick = onToggleHostOnly, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    if (state.hostOnly) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    "Khóa quyền điều khiển",
                                    tint = if (state.hostOnly) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        IconButton(onClick = { showVolumeRow = !showVolumeRow }, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Rounded.VolumeUp,
                                "Âm lượng",
                                tint = if (showVolumeRow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("❤️", "🔥", "🎶").forEach { emoji ->
                            Text(
                                text = emoji,
                                fontSize = 15.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onReact(emoji) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showVolumeRow) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Âm lượng riêng", style = MaterialTheme.typography.labelSmall)
                        Slider(
                            value = volume.coerceIn(0f, 1f),
                            onValueChange = onVolumeChange,
                            modifier = Modifier
                                .weight(1f)
                                .height(20.dp)
                        )
                        Text("${(volume * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
fun ListenQueueDialog(
    queue: List<MusicTrack>,
    canControl: Boolean,
    onAddSong: () -> Unit,
    onRemove: (String) -> Unit,
    onDismiss: () -> Unit,
    currentUserId: String = "",
    onVote: (String) -> Unit = {},
    onMove: (String, String) -> Unit = { _, _ -> },
    onSaveTrack: (MusicTrack) -> Unit = {}
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("📋 Hàng chờ (${queue.size})", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                TextButton(onClick = { onDismiss(); onAddSong() }) { Text("+ Thêm bài") }
            }
        },
        text = {
            if (queue.isEmpty()) {
                Text(
                    "Hàng chờ trống. Nhấn \"+ Thêm bài\" để xếp nhạc nghe tiếp!",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(queue, key = { idx, it -> "${it.id}_$idx" }) { idx, t ->
                        val (badge, bColor) = sourceBadgeMeta(t.sourceType)
                        val voted = currentUserId.isNotBlank() && currentUserId in t.votes
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                .padding(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (t.artworkUrl.startsWith("https://")) {
                                AsyncImage(
                                    model = t.artworkUrl,
                                    contentDescription = t.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(34.dp).clip(RoundedCornerShape(6.dp))
                                )
                            } else {
                                Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(24.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Surface(color = bColor, shape = RoundedCornerShape(4.dp)) {
                                        Text(badge, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp))
                                    }
                                    Text(
                                        buildString {
                                            append(t.artist)
                                            if (t.addedBy.isNotBlank()) append(" • ${t.addedBy}")
                                        },
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (voted) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                modifier = Modifier.clickable { onVote(t.id) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(Icons.Rounded.ThumbUp, "Vote", tint = if (voted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                                    if (t.votes.isNotEmpty()) Text("${t.votes.size}", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (canControl) {
                                if (idx > 0) {
                                    IconButton(onClick = { onMove(t.id, "up") }, modifier = Modifier.size(22.dp)) {
                                        Icon(Icons.Rounded.ArrowUpward, "Lên", modifier = Modifier.size(14.dp))
                                    }
                                }
                                if (idx < queue.lastIndex) {
                                    IconButton(onClick = { onMove(t.id, "down") }, modifier = Modifier.size(22.dp)) {
                                        Icon(Icons.Rounded.ArrowDownward, "Xuống", modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            IconButton(onClick = { onSaveTrack(t) }, modifier = Modifier.size(22.dp)) {
                                Icon(Icons.Rounded.BookmarkAdd, "Lưu", modifier = Modifier.size(14.dp))
                            }
                            if (canControl) {
                                IconButton(onClick = { onRemove(t.id) }, modifier = Modifier.size(22.dp)) {
                                    Icon(Icons.Rounded.Delete, "Xóa", modifier = Modifier.size(14.dp))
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

@Composable
fun MultiSourceMusicPickerDialog(
    title: String = "🎧 Nghe nhạc chung (Full bài)",
    onSearchYoutube: suspend (String) -> Result<List<MusicTrack>>,
    onSearchQuick30s: suspend (String) -> Result<List<MusicTrack>>,
    onUploadAudioFile: suspend (Uri, String) -> Result<MusicTrack>,
    hasActiveRoom: Boolean = false,
    onPlayNow: (MusicTrack) -> Unit,
    onAddToQueue: (MusicTrack) -> Unit,
    onDismiss: () -> Unit,
    onLoadPlaylists: suspend () -> Result<List<ListenPlaylist>> = { Result.success(emptyList()) },
    onLoadPlaylistIntoRoom: (List<MusicTrack>, Boolean) -> Unit = { _, _ -> },
    onDeletePlaylist: suspend (String) -> Result<Unit> = { Result.success(Unit) },
    onUpdatePlaylistTracks: suspend (String, String, List<MusicTrack>) -> Result<ListenPlaylist> = { _, _, _ -> Result.failure(Exception("Chưa hỗ trợ")) }
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableIntStateOf(0) } // 0=YouTube, 1=File, 2=30s, 3=Playlist
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<ListenPlaylist>>(emptyList()) }
    var expandedPlaylistId by remember { mutableStateOf<String?>(null) }
    var confirmDeletePlaylist by remember { mutableStateOf<ListenPlaylist?>(null) }
    var pickedAudioUri by remember { mutableStateOf<Uri?>(null) }
    var fileCustomTitle by remember { mutableStateOf("") }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pickedAudioUri = uri
            errorMsg = null
        }
    }

    fun loadPlaylistsNow() {
        scope.launch {
            loading = true
            errorMsg = null
            onLoadPlaylists()
                .onSuccess { playlists = it }
                .onFailure { errorMsg = it.message ?: "Không tải được playlist" }
            loading = false
        }
    }

    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        scope.launch {
            loading = true
            errorMsg = null
            val res = if (activeTab == 0) onSearchYoutube(q) else onSearchQuick30s(q)
            loading = false
            res.onSuccess { list ->
                if (list.isEmpty() && activeTab == 0) {
                    val directVid = extractYoutubeVideoId(q)
                    if (directVid.isNotBlank()) {
                        results = listOf(
                            MusicTrack(
                                id = directVid,
                                title = "Video YouTube",
                                artist = "YouTube",
                                artworkUrl = "https://i.ytimg.com/vi/$directVid/hqdefault.jpg",
                                sourceType = "youtube",
                                youtubeId = directVid
                            )
                        )
                    } else {
                        results = emptyList()
                        errorMsg = "Không tìm thấy — thử dán trực tiếp link YouTube"
                    }
                } else {
                    results = list
                    if (list.isEmpty()) errorMsg = "Không tìm thấy bài hát phù hợp"
                }
            }.onFailure { err ->
                if (activeTab == 0) {
                    val directVid = extractYoutubeVideoId(q)
                    if (directVid.isNotBlank()) {
                        results = listOf(
                            MusicTrack(
                                id = directVid,
                                title = "Video YouTube",
                                artist = "YouTube",
                                artworkUrl = "https://i.ytimg.com/vi/$directVid/hqdefault.jpg",
                                sourceType = "youtube",
                                youtubeId = directVid
                            )
                        )
                    } else {
                        errorMsg = err.message ?: "Lỗi tìm nhạc"
                    }
                } else {
                    errorMsg = err.message ?: "Lỗi tìm nhạc"
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(selected = activeTab == 0, onClick = { activeTab = 0; results = emptyList(); errorMsg = null }, label = { Text("YouTube", fontSize = 11.sp) })
                    FilterChip(selected = activeTab == 1, onClick = { activeTab = 1; errorMsg = null }, label = { Text("File MP3", fontSize = 11.sp) })
                    FilterChip(selected = activeTab == 2, onClick = { activeTab = 2; results = emptyList(); errorMsg = null }, label = { Text("Nhanh 30s", fontSize = 11.sp) })
                    FilterChip(selected = activeTab == 3, onClick = { activeTab = 3; loadPlaylistsNow() }, label = { Text("Playlist", fontSize = 11.sp) })
                }

                if (activeTab == 3) {
                    if (loading) {
                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    } else if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    } else if (playlists.isEmpty()) {
                        Text(
                            "Chưa có playlist nào. Khi đang nghe nhạc, bấm nút lưu (bookmark) trên thanh nhạc để tạo playlist nhé!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 290.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            items(playlists, key = { it.id }) { pl ->
                                val isExpanded = expandedPlaylistId == pl.id
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable {
                                                    expandedPlaylistId = if (isExpanded) null else pl.id
                                                }
                                        ) {
                                            Text(
                                                "${if (isExpanded) "▾ " else "▸ "}${pl.name}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${pl.tracks.size} bài hát • bấm để ${if (isExpanded) "thu gọn" else "xem / xóa bài"}",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(
                                            enabled = pl.tracks.isNotEmpty(),
                                            onClick = { onLoadPlaylistIntoRoom(pl.tracks, true); onDismiss() },
                                            modifier = Modifier.size(28.dp)
                                        ) { Icon(Icons.Rounded.PlayArrow, "Phát cả playlist", modifier = Modifier.size(18.dp)) }
                                        IconButton(
                                            enabled = pl.tracks.isNotEmpty(),
                                            onClick = { onLoadPlaylistIntoRoom(pl.tracks, false); onDismiss() },
                                            modifier = Modifier.size(28.dp)
                                        ) { Icon(Icons.Rounded.Add, "Thêm vào hàng chờ", modifier = Modifier.size(18.dp)) }
                                        IconButton(
                                            onClick = { confirmDeletePlaylist = pl },
                                            modifier = Modifier.size(28.dp)
                                        ) { Icon(Icons.Rounded.Delete, "Xóa playlist", modifier = Modifier.size(16.dp)) }
                                    }
                                    if (isExpanded) {
                                        if (pl.tracks.isEmpty()) {
                                            Text(
                                                "Playlist trống.",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        } else {
                                            pl.tracks.forEachIndexed { tIdx, tr ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text("${tIdx + 1}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(tr.title, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(tr.artist, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    IconButton(
                                                        onClick = { onPlayNow(tr) },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Rounded.PlayArrow, "Phát bài này", modifier = Modifier.size(16.dp)) }
                                                    IconButton(
                                                        onClick = {
                                                            val nextTracks = pl.tracks.filterIndexed { i, _ -> i != tIdx }
                                                            scope.launch {
                                                                onUpdatePlaylistTracks(pl.id, pl.name, nextTracks)
                                                                    .onSuccess { updated ->
                                                                        playlists = playlists.map { if (it.id == pl.id) updated else it }
                                                                    }
                                                                    .onFailure { errorMsg = it.message ?: "Không xóa được bài" }
                                                            }
                                                        },
                                                        modifier = Modifier.size(24.dp)
                                                    ) { Icon(Icons.Rounded.Close, "Xóa bài khỏi playlist", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp)) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (confirmDeletePlaylist != null) {
                        val target = confirmDeletePlaylist!!
                        AlertDialog(
                            onDismissRequest = { confirmDeletePlaylist = null },
                            title = { Text("Xóa playlist?") },
                            text = { Text("Bạn muốn xóa toàn bộ playlist \"${target.name}\" (${target.tracks.size} bài)?") },
                            confirmButton = {
                                TextButton(onClick = {
                                    confirmDeletePlaylist = null
                                    scope.launch {
                                        onDeletePlaylist(target.id).onSuccess {
                                            playlists = playlists.filterNot { it.id == target.id }
                                            if (expandedPlaylistId == target.id) expandedPlaylistId = null
                                        }
                                    }
                                }) { Text("Xóa", color = MaterialTheme.colorScheme.error) }
                            },
                            dismissButton = {
                                TextButton(onClick = { confirmDeletePlaylist = null }) { Text("Hủy") }
                            }
                        )
                    }
                } else if (activeTab == 1) {
                    OutlinedButton(onClick = { audioPicker.launch("audio/*") }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.UploadFile, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (pickedAudioUri != null) "Đã chọn file — Bấm để đổi" else "Chọn file nhạc MP3 / M4A / WAV")
                    }
                    OutlinedTextField(
                        value = fileCustomTitle,
                        onValueChange = { fileCustomTitle = it },
                        label = { Text("Tên bài hát (tuỳ chọn)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (loading) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Đang tải nhạc lên...", fontSize = 12.sp)
                        }
                    }
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = pickedAudioUri != null && !loading,
                            onClick = {
                                val u = pickedAudioUri ?: return@Button
                                scope.launch {
                                    loading = true
                                    errorMsg = null
                                    onUploadAudioFile(u, fileCustomTitle.trim())
                                        .onSuccess { onPlayNow(it) }
                                        .onFailure { errorMsg = it.message ?: "Lỗi tải lên" }
                                    loading = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("Phát ngay", fontSize = 12.sp) }
                        OutlinedButton(
                            enabled = pickedAudioUri != null && !loading,
                            onClick = {
                                val u = pickedAudioUri ?: return@OutlinedButton
                                scope.launch {
                                    loading = true
                                    errorMsg = null
                                    onUploadAudioFile(u, fileCustomTitle.trim())
                                        .onSuccess { onAddToQueue(it) }
                                        .onFailure { errorMsg = it.message ?: "Lỗi tải lên" }
                                    loading = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("+ Hàng chờ", fontSize = 12.sp) }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text(if (activeTab == 0) "Tên bài hoặc link YouTube..." else "Tìm bài 30s...", fontSize = 12.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { runSearch() }) {
                            Icon(Icons.Rounded.Search, "Tìm")
                        }
                    }
                    if (loading) {
                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    } else if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(results, key = { "${it.sourceType}_${it.id}" }) { t ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                        .padding(7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    if (t.artworkUrl.startsWith("https://")) {
                                        AsyncImage(
                                            model = t.artworkUrl,
                                            contentDescription = t.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp))
                                        )
                                    } else {
                                        Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(28.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(t.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp)
                                        Text(
                                            buildString {
                                                append(t.artist)
                                                if (t.durationSec > 0) append(" • ${formatListenTime(t.durationSec * 1000L)}")
                                            },
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { onPlayNow(t) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.PlayArrow, "Phát ngay", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { onAddToQueue(t) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.Add, if (hasActiveRoom) "+ Hàng chờ" else "Thêm", modifier = Modifier.size(18.dp))
                                    }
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

@Composable
fun KaraokeLyricsDialog(
    track: MusicTrack,
    positionMs: Long,
    canSeek: Boolean,
    onFetchLyrics: suspend (MusicTrack) -> Result<LyricsResult>,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var loading by remember(track.id) { mutableStateOf(true) }
    var lyrics by remember(track.id) { mutableStateOf<LyricsResult?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(track.id, track.title, track.artist) {
        loading = true
        lyrics = onFetchLyrics(track).getOrNull()
        loading = false
    }

    val synced = lyrics?.syncedLines.orEmpty()
    val activeIdx = remember(synced, positionMs) {
        var idx = -1
        for (i in synced.indices) {
            if (synced[i].timeMs <= positionMs + 250L) idx = i else break
        }
        idx
    }

    LaunchedEffect(activeIdx) {
        if (activeIdx >= 0 && synced.isNotEmpty()) {
            runCatching { listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0)) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xF2020617),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "🎤 ${track.title}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            track.artist.ifBlank { "Lời bài hát" },
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = onDismiss) { Text("Đóng", color = Color(0xFF22D3EE)) }
                }
                when {
                    loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(color = Color(0xFF22D3EE))
                                Text("Đang tìm lời bài hát đồng bộ (LRCLIB)...", color = Color(0xFFCBD5E1), fontSize = 13.sp)
                            }
                        }
                    }
                    synced.isNotEmpty() -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            item { Spacer(Modifier.height(24.dp)) }
                            itemsIndexed(synced) { i, line ->
                                val isActive = i == activeIdx
                                Text(
                                    text = line.text,
                                    color = if (isActive) Color(0xFF22D3EE) else Color(0x88F8FAFC),
                                    fontSize = if (isActive) 22.sp else 17.sp,
                                    fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = canSeek) { onSeek(line.timeMs) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            item { Spacer(Modifier.height(100.dp)) }
                        }
                    }
                    !lyrics?.plainLyrics.isNullOrBlank() -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            item {
                                Text(
                                    lyrics!!.plainLyrics,
                                    color = Color(0xFFE2E8F0),
                                    fontSize = 16.sp,
                                    lineHeight = 26.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
                                )
                            }
                        }
                    }
                    else -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Không tìm thấy lời bài hát cho bài này trên LRCLIB.", color = Color(0xFF94A3B8))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SaveToPlaylistDialog(
    track: MusicTrack,
    onLoadPlaylists: suspend () -> Result<List<ListenPlaylist>>,
    onCreatePlaylist: suspend (String, List<MusicTrack>) -> Result<ListenPlaylist>,
    onAddToPlaylist: suspend (String, MusicTrack) -> Result<ListenPlaylist>,
    onDone: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var newName by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var playlists by remember { mutableStateOf<List<ListenPlaylist>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(track.id) {
        loading = true
        onLoadPlaylists().onSuccess { playlists = it }.onFailure { errorMsg = it.message }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("💾 Lưu vào Playlist", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("\"${track.title}\"", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("Tên playlist mới...", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = newName.trim().isNotEmpty(),
                        onClick = {
                            scope.launch {
                                onCreatePlaylist(newName.trim(), listOf(track))
                                    .onSuccess { onDone("Đã tạo \"${it.name}\" & lưu bài"); onDismiss() }
                                    .onFailure { errorMsg = it.message }
                            }
                        }
                    ) { Text("Tạo", fontSize = 12.sp) }
                }
                if (!errorMsg.isNullOrBlank()) Text(errorMsg!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                if (loading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                    }
                } else if (playlists.isEmpty()) {
                    Text("Chưa có playlist nào. Tạo mới ở trên nhé!", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(playlists, key = { it.id }) { pl ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            onAddToPlaylist(pl.id, track)
                                                .onSuccess { onDone("Đã lưu vào \"${it.name}\""); onDismiss() }
                                                .onFailure { errorMsg = it.message }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(pl.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text("${pl.tracks.size} bài", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
fun SleepTimerDialog(
    currentLabel: String,
    onSelectMinutes: (Int?) -> Unit,
    onAfterTrack: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⏱ Hẹn giờ tắt nhạc", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (currentLabel.isNotBlank()) "Đang hẹn: $currentLabel (riêng máy bạn)" else "Tự dừng nhạc riêng trên máy bạn.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf(15, 30, 45, 60).forEach { mins ->
                    OutlinedButton(onClick = { onSelectMinutes(mins); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Text("$mins phút")
                    }
                }
                OutlinedButton(onClick = { onAfterTrack(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Khi hết bài hiện tại")
                }
                if (currentLabel.isNotBlank()) {
                    TextButton(onClick = { onSelectMinutes(null); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Tắt hẹn giờ", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } }
    )
}
