package com.zager.app.util

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.View
import android.view.ViewGroup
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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zager.app.MainActivity
import com.zager.app.ZagerApp
import com.zager.app.data.ListenTogetherState
import com.zager.app.data.MusicTrack
import com.zager.app.data.RealtimeEvent
import com.zager.app.data.ZagerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.abs

class BackgroundAudioWebView(context: Context) : WebView(context) {
    override fun onWindowVisibilityChanged(visibility: Int) {
        // Keep Chromium treating the WebView as visible while background music is active
        super.onWindowVisibilityChanged(
            if (ListenTogetherService.keepWebViewAlive) View.VISIBLE else visibility
        )
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(
            changedView,
            if (ListenTogetherService.keepWebViewAlive) View.VISIBLE else visibility
        )
    }
}

class ListenTogetherService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var collectorStarted = false
    private var tickerJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var mediaPlayer: MediaPlayer? = null
    private var loadedAudioKey: String = ""
    private var ytWebView: BackgroundAudioWebView? = null
    private var ytReady = false
    private var ytLoadedVid = ""
    private var lastYtCheckMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        isRunning = true
        ensureChannel(this)
        val prefs = getSharedPreferences("zager_lt", Context.MODE_PRIVATE)
        _volume.value = prefs.getFloat("vol", 0.85f).coerceIn(0f, 1f)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_TOGGLE -> {
                val cur = _roomState.value
                if (cur != null && cur.joined) {
                    val myId = ZagerApp.prefs.getSavedUserId()
                    if (!cur.hostOnly || cur.hostUserId == myId) {
                        sendAction(
                            applicationContext,
                            cur.friendId,
                            cur.groupId,
                            if (cur.isPlaying) "pause" else "resume",
                            cur.currentTrack,
                            _positionMs.value,
                            null
                        )
                    }
                }
            }
            ACTION_SKIP -> {
                val cur = _roomState.value
                if (cur != null && cur.joined) {
                    val myId = ZagerApp.prefs.getSavedUserId()
                    if (!cur.hostOnly || cur.hostUserId == myId) {
                        sendAction(applicationContext, cur.friendId, cur.groupId, "skip", null, 0L, null)
                    }
                }
            }
            ACTION_CLOSE -> {
                val cur = _roomState.value
                if (cur != null) {
                    val myId = ZagerApp.prefs.getSavedUserId()
                    val canClose = !cur.hostOnly || cur.hostUserId == myId
                    sendAction(applicationContext, cur.friendId, cur.groupId, if (canClose) "close" else "leave", null, 0L, null)
                } else {
                    stopPlaybackAndSelf()
                }
                return START_NOT_STICKY
            }
        }

        val room = _roomState.value
        if (room == null || !room.joined) {
            stopPlaybackAndSelf()
            return START_NOT_STICKY
        }

        startAsForeground(buildNotification(room))
        if (!collectorStarted) {
            collectorStarted = true
            startEventCollector()
            startTicker()
        }
        syncPlayback(forceSeek = action == ACTION_SYNC_SEEK)
        return START_STICKY
    }

    private fun startAsForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notification)
            }
        } catch (e: Throwable) {
            Log.e(TAG, "startForeground failed: ${e.message}")
        }
    }

    private fun updateNotification() {
        val room = _roomState.value ?: return
        if (!room.joined) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIF_ID, buildNotification(room))
    }

    private fun buildNotification(room: ListenTogetherState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this, 4001, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val togglePi = PendingIntent.getService(
            this, 4002, Intent(this, ListenTogetherService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val skipPi = PendingIntent.getService(
            this, 4003, Intent(this, ListenTogetherService::class.java).setAction(ACTION_SKIP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val closePi = PendingIntent.getService(
            this, 4004, Intent(this, ListenTogetherService::class.java).setAction(ACTION_CLOSE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val track = room.currentTrack
        val sub = buildString {
            append(track.artist.ifBlank { "Zager Listen Together" })
            if (room.hostName.isNotBlank()) append(" • ${room.hostName}")
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(track.title.ifBlank { "Nghe nhạc chung" })
            .setContentText(sub)
            .setOngoing(room.isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentPi)
            .addAction(
                if (room.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (room.isPlaying) "Tạm dừng" else "Phát",
                togglePi
            )
            .addAction(android.R.drawable.ic_media_next, "Tiếp", skipPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Đóng", closePi)
            .build()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "zager:listen_together").apply {
            setReferenceCounted(false)
            acquire(6 * 3600 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun startEventCollector() {
        serviceScope.launch {
            ZagerApp.api.events.collect { event ->
                if (event !is RealtimeEvent.ListenTogether) return@collect
                handleWsEvent(applicationContext, event)
            }
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive) {
                delay(500L)
                val now = System.currentTimeMillis()
                val endAt = sleepTimerEndAt
                if (endAt > 0L) {
                    if (now >= endAt) {
                        sleepTimerEndAt = 0L
                        sleepAfterTrack = false
                        _sleepTimerLabel.value = ""
                        val cur = _roomState.value
                        if (cur != null && cur.joined && cur.isPlaying) {
                            _roomState.value = cur.copy(isPlaying = false, positionMs = _positionMs.value, updatedAt = now)
                            mainHandler.post {
                                syncPlayback(false)
                                Toast.makeText(applicationContext, "⏱ Đã tự tắt nhạc theo hẹn giờ", Toast.LENGTH_SHORT).show()
                            }
                        }
                    } else {
                        val mins = ((endAt - now + 59_999L) / 60_000L).coerceAtLeast(1L)
                        _sleepTimerLabel.value = "${mins}p"
                    }
                } else if (sleepAfterTrack) {
                    _sleepTimerLabel.value = "Hết"
                } else if (_sleepTimerLabel.value.isNotEmpty()) {
                    _sleepTimerLabel.value = ""
                }
                val room = _roomState.value
                if (room != null && room.joined && room.currentTrack.sourceType != "youtube") {
                    val mp = mediaPlayer
                    if (mp != null) {
                        runCatching {
                            _positionMs.value = mp.currentPosition.toLong().coerceAtLeast(0L)
                            if (mp.duration > 0) _durationMs.value = mp.duration.toLong()
                        }
                    }
                }
            }
        }
    }

    private fun syncPlayback(forceSeek: Boolean) {
        val room = _roomState.value
        if (room == null || !room.joined) {
            keepWebViewAlive = false
            releaseWakeLock()
            stopMediaPlayer()
            destroyWebView()
            return
        }
        if (room.isPlaying) acquireWakeLock() else releaseWakeLock()
        updateNotification()

        val track = room.currentTrack
        val targetMs = (room.positionMs + if (room.isPlaying) (System.currentTimeMillis() - room.updatedAt).coerceAtLeast(0L) else 0L).coerceAtLeast(0L)
        if (track.sourceType == "youtube" && track.youtubeId.isNotBlank()) {
            keepWebViewAlive = room.isPlaying
            stopMediaPlayer()
            mainHandler.post { syncYouTube(track.youtubeId, targetMs, room.isPlaying, _volume.value, forceSeek) }
        } else {
            keepWebViewAlive = false
            destroyWebView()
            val token = ZagerApp.prefs.getAuthToken()
            val url = when {
                track.sourceType == "file" && track.fileId.isNotBlank() && !token.isNullOrBlank() ->
                    ZagerApp.api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, track.fileId, token)
                else -> track.previewUrl
            }
            if (url.startsWith("http://") || url.startsWith("https://")) {
                syncMediaPlayer(room.roomKey + "|" + url, url, targetMs, room.isPlaying, forceSeek)
            }
        }
    }

    private fun stopMediaPlayer() {
        loadedAudioKey = ""
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
    }

    private fun syncMediaPlayer(key: String, url: String, targetMs: Long, isPlaying: Boolean, forceSeek: Boolean) {
        val vol = _volume.value
        if (key == loadedAudioKey && mediaPlayer != null) {
            val mp = mediaPlayer!!
            runCatching {
                mp.setVolume(vol, vol)
                if ((forceSeek || abs(mp.currentPosition.toLong() - targetMs) > 3200L) && targetMs < mp.duration) {
                    mp.seekTo(targetMs.toInt())
                }
                if (isPlaying && !mp.isPlaying) mp.start()
                else if (!isPlaying && mp.isPlaying) mp.pause()
            }
            return
        }
        stopMediaPlayer()
        loadedAudioKey = key
        mediaPlayer = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(url)
                setVolume(vol, vol)
                setOnPreparedListener { ready ->
                    _durationMs.value = ready.duration.toLong().coerceAtLeast(0L)
                    val cur = _roomState.value
                    if (cur != null && cur.joined) {
                        val offset = (cur.positionMs + if (cur.isPlaying) (System.currentTimeMillis() - cur.updatedAt).coerceAtLeast(0L) else 0L).toInt()
                        if (offset > 500 && offset < ready.duration - 500) runCatching { ready.seekTo(offset) }
                        if (cur.isPlaying) ready.start()
                    }
                }
                setOnCompletionListener {
                    val cur = _roomState.value ?: return@setOnCompletionListener
                    if (sleepAfterTrack) {
                        sleepAfterTrack = false
                        sleepTimerEndAt = 0L
                        _sleepTimerLabel.value = ""
                        _roomState.value = cur.copy(isPlaying = false, positionMs = 0L, updatedAt = System.currentTimeMillis())
                        syncPlayback(false)
                        Toast.makeText(applicationContext, "⏱ Đã dừng nhạc khi hết bài", Toast.LENGTH_SHORT).show()
                        return@setOnCompletionListener
                    }
                    val myId = ZagerApp.prefs.getSavedUserId()
                    if (cur.loopMode == "one" || (cur.currentTrack.sourceType == "itunes" && cur.queue.isEmpty() && cur.loopMode != "all")) {
                        runCatching { seekTo(0); start() }
                    } else if (cur.hostUserId == myId || !cur.hostOnly) {
                        sendAction(applicationContext, cur.friendId, cur.groupId, "skip", null, 0L, null)
                    }
                }
                prepareAsync()
            }
        }.getOrNull()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(initialVid: String, startSec: Long, autoPlay: Boolean): BackgroundAudioWebView {
        ytWebView?.let { return it }
        val safeOrigin = ZagerPreferences.DEFAULT_SERVER_URL.trimEnd('/')
        val encOrigin = Uri.encode(safeOrigin)
        val ap = if (autoPlay) 1 else 0
        val src = "https://www.youtube.com/embed/$initialVid" +
            "?enablejsapi=1&autoplay=$ap&playsinline=1&controls=1&rel=0" +
            "&start=$startSec&origin=$encOrigin&widget_referrer=$encOrigin"
        val curVol = _volume.value.coerceIn(0f, 1f)
        val html = """
            <!doctype html><html><head>
            <meta name="viewport" content="width=device-width,initial-scale=1.0,maximum-scale=1.0">
            <meta name="referrer" content="strict-origin-when-cross-origin">
            <style>html,body,iframe{margin:0;padding:0;width:100%;height:100%;border:0;background:#000;overflow:hidden;}</style>
            </head><body>
            <iframe id="p" width="100%" height="100%" src="$src"
              frameborder="0"
              referrerpolicy="strict-origin-when-cross-origin"
              allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
              allowfullscreen></iframe>
            <script>
              var player=null,ready=false,pending=null,timer=null,curVol=$curVol;
              function sendState(){
                if(!ready||!player||!window.ZagerYT)return;
                try{
                  var c=Math.max(0,Math.round((player.getCurrentTime()||0)*1000));
                  var d=Math.max(0,Math.round((player.getDuration()||0)*1000));
                  window.ZagerYT.onTime(c,d);
                }catch(e){}
              }
              function applyAudio(v){
                if(typeof v==='number') curVol=Math.max(0,Math.min(1,v));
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
                        else if($ap===1){try{player.playVideo();}catch(e){}}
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

        ytReady = false
        ytLoadedVid = initialVid
        val wv = BackgroundAudioWebView(applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                    Log.d(TAG, "JS[${msg.messageLevel()}]: ${msg.message()}")
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    Log.w(TAG, "WebErr ${error?.errorCode}: ${error?.description}")
                }
            }
            addJavascriptInterface(
                object {
                    @JavascriptInterface
                    fun onReady() {
                        mainHandler.post {
                            ytReady = true
                            val cur = _roomState.value
                            if (cur != null && cur.joined && cur.currentTrack.sourceType == "youtube") {
                                if (cur.currentTrack.youtubeId != ytLoadedVid) {
                                    ytLoadedVid = cur.currentTrack.youtubeId
                                    val sec = (cur.positionMs / 1000.0).coerceAtLeast(0.0)
                                    evaluateJavascript("loadVid('$ytLoadedVid',$sec,${cur.isPlaying},${_volume.value});", null)
                                } else {
                                    evaluateJavascript("setPlay(${cur.isPlaying});", null)
                                }
                            }
                        }
                    }

                    @JavascriptInterface
                    fun onTime(posMs: Long, durMs: Long) {
                        lastYtCheckMs = System.currentTimeMillis()
                        _positionMs.value = posMs
                        if (durMs > 0L) _durationMs.value = durMs
                    }

                    @JavascriptInterface
                    fun onEnded() {
                        mainHandler.post {
                            val cur = _roomState.value ?: return@post
                            if (sleepAfterTrack) {
                                sleepAfterTrack = false
                                sleepTimerEndAt = 0L
                                _sleepTimerLabel.value = ""
                                _roomState.value = cur.copy(isPlaying = false, positionMs = 0L, updatedAt = System.currentTimeMillis())
                                syncPlayback(false)
                                Toast.makeText(applicationContext, "⏱ Đã dừng nhạc khi hết bài", Toast.LENGTH_SHORT).show()
                                return@post
                            }
                            val myId = ZagerApp.prefs.getSavedUserId()
                            if (cur.loopMode == "one") {
                                ytWebView?.evaluateJavascript("seekMs(0);setPlay(true);", null)
                            } else if (cur.hostUserId == myId || !cur.hostOnly) {
                                sendAction(applicationContext, cur.friendId, cur.groupId, "skip", null, 0L, null)
                            }
                        }
                    }

                    @JavascriptInterface
                    fun onError(code: Int) {
                        Log.e(TAG, "YouTube Player Error code=$code vid=$ytLoadedVid")
                        val reason = when (code) {
                            2 -> "ID video không hợp lệ"
                            5 -> "Lỗi trình phát HTML5"
                            100 -> "Video không tồn tại hoặc bị ẩn"
                            101, 150 -> "Chủ kênh chặn phát nhúng — thử bài khác hoặc tab File MP3"
                            153 -> "YouTube từ chối nhúng (lỗi Referer 153)"
                            else -> "Không phát được video (mã $code)"
                        }
                        mainHandler.post { Toast.makeText(applicationContext, "YouTube: $reason", Toast.LENGTH_LONG).show() }
                    }
                },
                "ZagerYT"
            )
            // Measure/layout >=200px so Chromium initializes video/audio pipeline even before MV is attached
            layout(0, 0, 480, 270)
            loadDataWithBaseURL("$safeOrigin/", html, "text/html", "UTF-8", null)
        }
        ytWebView = wv
        _liveWebView.value = wv
        return wv
    }

    private fun syncYouTube(youtubeId: String, targetMs: Long, isPlaying: Boolean, vol: Float, forceSeek: Boolean) {
        val startSec = (targetMs / 1000L).coerceAtLeast(0L)
        val existed = ytWebView != null
        val wv = ensureWebView(youtubeId, startSec, isPlaying)
        wv.onResume()
        wv.resumeTimers()
        if (!existed) return
        if (!ytReady) return
        if (ytLoadedVid != youtubeId) {
            ytLoadedVid = youtubeId
            wv.evaluateJavascript("loadVid('$youtubeId',${targetMs / 1000.0},$isPlaying,$vol);", null)
        } else {
            if (forceSeek) wv.evaluateJavascript("seekMs($targetMs);", null)
            wv.evaluateJavascript("setVol($vol);setPlay($isPlaying);", null)
        }
    }

    private fun applyVolumeToEngines(vol: Float) {
        runCatching { mediaPlayer?.setVolume(vol, vol) }
        mainHandler.post {
            if (ytReady) ytWebView?.evaluateJavascript("setVol($vol);", null)
        }
    }

    private fun reviveYouTubeIfNeeded() {
        val room = _roomState.value ?: return
        if (!room.joined || room.currentTrack.sourceType != "youtube") return
        mainHandler.post {
            val wv = ytWebView ?: return@post
            wv.onResume()
            wv.resumeTimers()
            if (ytReady && room.isPlaying) {
                wv.evaluateJavascript("setVol(${_volume.value});setPlay(true);", null)
                // If JS timer went completely silent for >4s, reload cleanly at current projected timestamp
                if (lastYtCheckMs > 0L && System.currentTimeMillis() - lastYtCheckMs > 4000L) {
                    val elapsed = (System.currentTimeMillis() - room.updatedAt).coerceAtLeast(0L)
                    val targetMs = (room.positionMs + elapsed).coerceAtLeast(0L)
                    Log.w(TAG, "WebView stalled — recreating at ${targetMs}ms")
                    destroyWebView()
                    syncYouTube(room.currentTrack.youtubeId, targetMs, true, _volume.value, false)
                }
            }
        }
    }

    private fun destroyWebView() {
        ytReady = false
        ytLoadedVid = ""
        lastYtCheckMs = 0L
        val wv = ytWebView
        ytWebView = null
        _liveWebView.value = null
        if (wv != null) {
            mainHandler.post {
                runCatching { (wv.parent as? ViewGroup)?.removeView(wv) }
                runCatching { wv.stopLoading() }
                runCatching { wv.destroy() }
            }
        }
    }

    private fun stopPlaybackAndSelf() {
        keepWebViewAlive = false
        releaseWakeLock()
        stopMediaPlayer()
        destroyWebView()
        _positionMs.value = 0L
        _durationMs.value = 0L
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // User explicitly swiped app away from Recents: stop local playback/service cleanly
        // without sending "close" to the server, so reopening the app can rejoin immediately.
        _roomState.value = null
        stopPlaybackAndSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        keepWebViewAlive = false
        releaseWakeLock()
        tickerJob?.cancel()
        serviceScope.cancel()
        stopMediaPlayer()
        destroyWebView()
        if (instance === this) instance = null
        isRunning = false
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ZagerYT"
        private const val CHANNEL_ID = "zager_listen_v1"
        private const val NOTIF_ID = 7701
        private const val ACTION_SYNC = "com.zager.app.lt.SYNC"
        private const val ACTION_SYNC_SEEK = "com.zager.app.lt.SYNC_SEEK"
        private const val ACTION_TOGGLE = "com.zager.app.lt.TOGGLE"
        private const val ACTION_SKIP = "com.zager.app.lt.SKIP"
        private const val ACTION_CLOSE = "com.zager.app.lt.CLOSE"

        @Volatile var isRunning = false
        @Volatile var keepWebViewAlive = false
        @Volatile private var instance: ListenTogetherService? = null

        private val _roomState = MutableStateFlow<ListenTogetherState?>(null)
        val roomState: StateFlow<ListenTogetherState?> = _roomState.asStateFlow()

        private val _positionMs = MutableStateFlow(0L)
        val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

        private val _durationMs = MutableStateFlow(0L)
        val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

        private val _volume = MutableStateFlow(0.85f)
        val volume: StateFlow<Float> = _volume.asStateFlow()

        private val _reactions = MutableStateFlow<List<Pair<Long, String>>>(emptyList())
        val reactions: StateFlow<List<Pair<Long, String>>> = _reactions.asStateFlow()

        private val _liveWebView = MutableStateFlow<WebView?>(null)
        val liveWebView: StateFlow<WebView?> = _liveWebView.asStateFlow()

        private val _sleepTimerLabel = MutableStateFlow("")
        val sleepTimerLabel: StateFlow<String> = _sleepTimerLabel.asStateFlow()

        @Volatile private var sleepTimerEndAt = 0L
        @Volatile private var sleepAfterTrack = false
        @Volatile private var lastReactMs = 0L

        private val reactionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Nghe nhạc chung", NotificationManager.IMPORTANCE_LOW).apply {
                        setShowBadge(false)
                        setSound(null, null)
                        enableVibration(false)
                    }
                )
            }
        }

        fun setSleepTimerMinutes(minutes: Int?) {
            if (minutes == null || minutes <= 0) {
                sleepTimerEndAt = 0L
                sleepAfterTrack = false
                _sleepTimerLabel.value = ""
            } else {
                sleepAfterTrack = false
                sleepTimerEndAt = System.currentTimeMillis() + minutes * 60_000L
                _sleepTimerLabel.value = "${minutes}p"
            }
        }

        fun setSleepAfterTrack() {
            sleepTimerEndAt = 0L
            sleepAfterTrack = true
            _sleepTimerLabel.value = "Hết"
        }

        fun setVolume(context: Context, v: Float) {
            val clamped = v.coerceIn(0f, 1f)
            _volume.value = clamped
            context.getSharedPreferences("zager_lt", Context.MODE_PRIVATE).edit().putFloat("vol", clamped).apply()
            instance?.applyVolumeToEngines(clamped)
        }

        fun pushReaction(emoji: String) {
            val id = System.nanoTime()
            _reactions.value = (_reactions.value + (id to emoji)).takeLast(12)
            reactionScope.launch {
                delay(1700L)
                _reactions.value = _reactions.value.filterNot { it.first == id }
            }
        }

        fun onDiscoveredRoom(room: ListenTogetherState) {
            if (_roomState.value?.roomKey != room.roomKey) {
                _roomState.value = room.copy(joined = false)
            }
        }

        fun onActivityResumed() {
            instance?.reviveYouTubeIfNeeded()
        }

        fun onWebViewDetached() {
            val svc = instance ?: return
            if (!keepWebViewAlive) return
            svc.mainHandler.postDelayed({
                if (keepWebViewAlive) svc.reviveYouTubeIfNeeded()
            }, 300L)
        }

        fun musicTrackToJson(t: MusicTrack): JSONObject = JSONObject().apply {
            put("id", t.id)
            put("title", t.title)
            put("artist", t.artist)
            put("artworkUrl", t.artworkUrl)
            put("previewUrl", t.previewUrl)
            put("sourceType", t.sourceType)
            put("youtubeId", t.youtubeId)
            put("fileId", t.fileId)
            put("durationSec", t.durationSec)
            put("addedBy", t.addedBy)
            put("votes", org.json.JSONArray().apply { t.votes.forEach { put(it) } })
        }

        fun sendLoadPlaylist(friendId: String?, groupId: String?, tracks: List<MusicTrack>, replace: Boolean) {
            if (tracks.isEmpty()) return
            ZagerApp.api.sendWsPayload(JSONObject().apply {
                put("type", "listen_together")
                if (!groupId.isNullOrBlank()) put("groupId", groupId) else if (!friendId.isNullOrBlank()) put("toUserId", friendId)
                put("action", "load_playlist")
                put("replace", replace)
                put("tracks", org.json.JSONArray().apply { tracks.take(30).forEach { put(musicTrackToJson(it)) } })
            })
        }

        private fun startServiceAction(context: Context, action: String) {
            val intent = Intent(context, ListenTogetherService::class.java).setAction(action)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { Log.w(TAG, "Cannot start ListenTogetherService: ${it.message}") }
        }

        fun sendAction(
            context: Context,
            friendId: String?,
            groupId: String?,
            action: String,
            track: MusicTrack?,
            posMs: Long,
            extra: String?
        ) {
            val cur = _roomState.value
            when (action) {
                "join" -> {
                    if (cur != null) {
                        val now = System.currentTimeMillis()
                        val elapsed = if (cur.isPlaying) (now - cur.updatedAt).coerceAtLeast(0L) else 0L
                        _roomState.value = cur.copy(
                            joined = true,
                            positionMs = (cur.positionMs + elapsed).coerceAtLeast(0L),
                            updatedAt = now
                        )
                        startServiceAction(context, ACTION_SYNC_SEEK)
                        ZagerApp.api.sendWsPayload(JSONObject().apply {
                            put("type", "listen_together")
                            if (!groupId.isNullOrBlank()) put("groupId", groupId) else if (!friendId.isNullOrBlank()) put("toUserId", friendId)
                            put("action", "join_presence")
                        })
                    }
                    return
                }
                "dismiss", "leave" -> {
                    if (action == "leave") {
                        ZagerApp.api.sendWsPayload(JSONObject().apply {
                            put("type", "listen_together")
                            if (!groupId.isNullOrBlank()) put("groupId", groupId) else if (!friendId.isNullOrBlank()) put("toUserId", friendId)
                            put("action", "leave_presence")
                        })
                    }
                    sleepTimerEndAt = 0L
                    sleepAfterTrack = false
                    _sleepTimerLabel.value = ""
                    _roomState.value = null
                    _positionMs.value = 0L
                    _durationMs.value = 0L
                    instance?.stopPlaybackAndSelf()
                    return
                }
                "toggle_mv" -> {
                    if (cur != null) _roomState.value = cur.copy(showMv = !cur.showMv)
                    return
                }
                "react" -> {
                    val now = System.currentTimeMillis()
                    if (now - lastReactMs < 250L) return
                    lastReactMs = now
                    val em = extra ?: "❤️"
                    pushReaction(em)
                    ZagerApp.api.sendWsPayload(JSONObject().apply {
                        put("type", "listen_together")
                        if (!groupId.isNullOrBlank()) put("groupId", groupId) else if (!friendId.isNullOrBlank()) put("toUserId", friendId)
                        put("action", "react")
                        put("emoji", em)
                    })
                    return
                }
                "close" -> {
                    sleepTimerEndAt = 0L
                    sleepAfterTrack = false
                    _sleepTimerLabel.value = ""
                    _roomState.value = null
                    _positionMs.value = 0L
                    _durationMs.value = 0L
                    ZagerApp.api.sendWsPayload(JSONObject().apply {
                        put("type", "listen_together")
                        if (!groupId.isNullOrBlank()) put("groupId", groupId) else if (!friendId.isNullOrBlank()) put("toUserId", friendId)
                        put("action", "close")
                    })
                    instance?.stopPlaybackAndSelf()
                    return
                }
                "seek" -> {
                    if (cur != null) {
                        _roomState.value = cur.copy(positionMs = posMs, updatedAt = System.currentTimeMillis())
                        _positionMs.value = posMs
                        startServiceAction(context, ACTION_SYNC_SEEK)
                    }
                }
                "pause", "resume" -> {
                    if (cur != null) {
                        _roomState.value = cur.copy(isPlaying = action == "resume", positionMs = posMs, updatedAt = System.currentTimeMillis())
                        startServiceAction(context, ACTION_SYNC)
                    }
                }
            }
            ZagerApp.api.sendWsPayload(JSONObject().apply {
                put("type", "listen_together")
                if (!groupId.isNullOrBlank()) put("groupId", groupId) else if (!friendId.isNullOrBlank()) put("toUserId", friendId)
                put("action", action)
                if (track != null) put("track", musicTrackToJson(track))
                if ((action == "queue_remove" || action == "vote_track") && !extra.isNullOrBlank()) put("trackId", extra)
                if (action == "move_track" && !extra.isNullOrBlank()) {
                    val parts = extra.split("|")
                    put("trackId", parts.getOrNull(0).orEmpty())
                    put("dir", parts.getOrNull(1).orEmpty().ifBlank { "up" })
                }
                if (action == "skip" && extra == "force") put("forceNext", true)
                if (action in listOf("play", "pause", "resume", "seek", "resync")) put("positionMs", posMs.coerceAtLeast(0L))
            })
        }

        fun handleWsEvent(
            context: Context,
            event: RealtimeEvent.ListenTogether,
            openFriendId: String? = null,
            openGroupId: String? = null,
            notifyInvite: ((String) -> Unit)? = null
        ) {
            val myId = ZagerApp.prefs.getSavedUserId()
            val cur = _roomState.value
            if (event.action == "react") {
                if (cur?.roomKey == event.roomKey && event.emoji.isNotBlank()) pushReaction(event.emoji)
                return
            }
            if (event.action == "close") {
                if (cur == null ||
                    (event.roomKey.isNotBlank() && cur.roomKey == event.roomKey) ||
                    (event.roomKey.isBlank() && cur.friendId == event.fromUserId)
                ) {
                    _roomState.value = null
                    _positionMs.value = 0L
                    _durationMs.value = 0L
                    instance?.stopPlaybackAndSelf()
                }
                return
            }
            val r = event.room
            if (r != null) {
                val dmFriendId = if (r.groupId == null && r.roomKey.startsWith("dm:") && !myId.isNullOrBlank()) {
                    r.roomKey.removePrefix("dm:").split(":").firstOrNull { it != myId }
                } else null
                val isMine = !myId.isNullOrBlank() && event.fromUserId == myId
                val sameRoom = cur?.roomKey == r.roomKey
                val matchesOpen = (r.groupId != null && openGroupId == r.groupId) || (dmFriendId != null && openFriendId == dmFriendId)
                if (sameRoom || matchesOpen || isMine) {
                    val prevJoined = if (sameRoom) cur?.joined == true else false
                    val prevMv = if (sameRoom) cur?.showMv == true else false
                    val joined = if (isMine) true else prevJoined
                    _roomState.value = r.copy(
                        friendId = dmFriendId,
                        updatedAt = System.currentTimeMillis(),
                        joined = joined,
                        showMv = if (r.currentTrack.sourceType == "youtube") prevMv else false
                    )
                    if (joined) {
                        val force = event.action in listOf("seek", "resync", "play", "skip")
                        startServiceAction(context, if (force) ACTION_SYNC_SEEK else ACTION_SYNC)
                    }
                } else {
                    notifyInvite?.invoke("🎧 ${event.fromDisplayName} đang phát: ${r.currentTrack.title}")
                }
            }
        }
    }
}
