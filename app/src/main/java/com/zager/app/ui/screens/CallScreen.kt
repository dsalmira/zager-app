package com.zager.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import org.json.JSONObject
import java.util.Locale

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CallScreen(
    peerName: String,
    peerAvatarUrl: String? = null,
    callId: String,
    isVideo: Boolean,
    isCaller: Boolean,
    callConnected: Boolean,
    isInPip: Boolean = false,
    remoteSignals: SharedFlow<Pair<String, String>>,
    onSendSignal: (String) -> Unit,
    onEndCall: (durationSeconds: Int) -> Unit
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    var isMuted by remember { mutableStateOf(false) }
    var isSpeakerOn by remember { mutableStateOf(isVideo) }
    var isCamEnabled by remember { mutableStateOf(isVideo) }
    var hasLocalVideo by remember { mutableStateOf(false) }
    var hasRemoteVideo by remember { mutableStateOf(false) }
    var pendingEnableCamera by remember { mutableStateOf(false) }
    var callErrorText by remember { mutableStateOf<String?>(null) }
    var networkBars by remember { mutableIntStateOf(0) } // 0 = unknown, 1..4
    var networkRttMs by remember { mutableIntStateOf(-1) }
    var elapsedSeconds by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var webPageReady by remember { mutableStateOf(false) }
    var iceStateText by remember { mutableStateOf<String?>(null) }
    val pendingSignals = remember(callId) { mutableListOf<String>() }

    fun applySpeakerMode(speaker: Boolean) {
        runCatching {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val targetType = if (speaker) AudioDeviceInfo.TYPE_BUILTIN_SPEAKER else AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                val dev = audioManager.availableCommunicationDevices.firstOrNull { it.type == targetType }
                if (dev != null) audioManager.setCommunicationDevice(dev)
                else audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = speaker
            }
        }
    }

    LaunchedEffect(isSpeakerOn) { applySpeakerMode(isSpeakerOn) }
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audioManager.clearCommunicationDevice()
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
                audioManager.mode = AudioManager.MODE_NORMAL
            }
        }
    }

    var hasAudio by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasAudio = result[Manifest.permission.RECORD_AUDIO] ?: hasAudio
        val camGranted = result[Manifest.permission.CAMERA] ?: hasCamera
        hasCamera = camGranted
        if (pendingEnableCamera) {
            pendingEnableCamera = false
            if (camGranted) {
                isCamEnabled = true
                callErrorText = null
                webViewRef?.evaluateJavascript("window.setVideoEnabled && window.setVideoEnabled(true);", null)
            } else {
                isCamEnabled = false
                callErrorText = "Bạn cần cấp quyền Camera để bật hình ảnh"
            }
        }
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (!hasAudio) add(Manifest.permission.RECORD_AUDIO)
            if (isVideo && !hasCamera) add(Manifest.permission.CAMERA)
        }
        if (needed.isNotEmpty()) permLauncher.launch(needed.toTypedArray())
    }

    LaunchedEffect(callConnected) {
        if (callConnected) {
            while (true) {
                delay(1_000L)
                elapsedSeconds += 1
            }
        }
    }

    LaunchedEffect(callErrorText) {
        if (callErrorText != null) {
            delay(4_500L)
            callErrorText = null
        }
    }

    // Flush queued signals and kick off offer once WebView JS is ready
    LaunchedEffect(webPageReady, callConnected, webViewRef) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!webPageReady) return@LaunchedEffect

        if (pendingSignals.isNotEmpty()) {
            val copy = pendingSignals.toList()
            pendingSignals.clear()
            copy.forEach { sig ->
                val escaped = JSONObject.quote(sig)
                wv.evaluateJavascript("window.onRemoteSignal && window.onRemoteSignal($escaped);", null)
            }
        }

        if (callConnected) {
            if (isCaller) {
                wv.evaluateJavascript("window.startWebRtcOffer && window.startWebRtcOffer();", null)
            } else {
                wv.evaluateJavascript("window.notifyPeerReady && window.notifyPeerReady();", null)
            }
        }
    }

    // Collect incoming WebRTC signals for this callId without ever dropping early offers
    LaunchedEffect(callId, remoteSignals) {
        remoteSignals.collect { (sigCallId, signalJson) ->
            if (sigCallId != callId) return@collect
            val wv = webViewRef
            if (wv != null && webPageReady) {
                val escaped = JSONObject.quote(signalJson)
                mainHandler.post {
                    wv.evaluateJavascript("window.onRemoteSignal && window.onRemoteSignal($escaped);", null)
                }
            } else {
                pendingSignals.add(signalJson)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.evaluateJavascript("window.closeCall && window.closeCall();", null)
            webViewRef?.destroy()
        }
    }

    val durationText = remember(elapsedSeconds) {
        String.format(Locale.US, "%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)
    }

    val readyForWebRtc = hasAudio && (!isVideo || hasCamera)

    val infiniteTransition = rememberInfiniteTransition(label = "call_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(
            animation = tween(1150),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0F172A), Color(0xFF070B14), Color(0xFF0B192C))
                )
            )
    ) {
        if (readyForWebRtc) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        settings.javaScriptEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.domStorageEnabled = true
                        settings.allowContentAccess = true
                        settings.allowFileAccess = true
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        val emptyPoster = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                        webChromeClient = object : WebChromeClient() {
                            override fun getDefaultVideoPoster(): Bitmap = emptyPoster

                            override fun onPermissionRequest(request: PermissionRequest) {
                                mainHandler.post {
                                    runCatching { request.grant(request.resources) }
                                }
                            }
                        }
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun sendSignal(json: String) {
                                    mainHandler.post { onSendSignal(json) }
                                }

                                @JavascriptInterface
                                fun onPageReady() {
                                    mainHandler.post { webPageReady = true }
                                }

                                @JavascriptInterface
                                fun onStateChange(stateText: String) {
                                    mainHandler.post { iceStateText = stateText }
                                }

                                @JavascriptInterface
                                fun onLocalVideoState(active: Boolean) {
                                    mainHandler.post {
                                        hasLocalVideo = active
                                        if (active) isCamEnabled = true
                                    }
                                }

                                @JavascriptInterface
                                fun onRemoteVideoState(active: Boolean) {
                                    mainHandler.post { hasRemoteVideo = active }
                                }

                                @JavascriptInterface
                                fun onNetworkQuality(level: Int, rttMs: Int) {
                                    mainHandler.post {
                                        networkBars = level.coerceIn(0, 4)
                                        networkRttMs = rttMs
                                    }
                                }

                                @JavascriptInterface
                                fun onError(msg: String) {
                                    mainHandler.post {
                                        callErrorText = msg
                                        if (msg.contains("camera", ignoreCase = true) && !hasLocalVideo) {
                                            isCamEnabled = false
                                        }
                                    }
                                }
                            },
                            "ZagerBridge"
                        )
                        loadDataWithBaseURL(
                            "https://zager-server.24hpage.workers.dev/",
                            buildWebRtcHtml(isVideo, isCaller),
                            "text/html",
                            "UTF-8",
                            null
                        )
                        webViewRef = this
                    }
                }
            )
        }

        // Clean avatar backdrop whenever remote video is not active (voice call / waiting / remote cam off)
        if (!hasRemoteVideo) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size((144 * pulseScale).dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (callConnected) 0.14f else 0.22f))
                    )
                    if (!peerAvatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = peerAvatarUrl,
                            contentDescription = peerName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(116.dp)
                                .clip(CircleShape)
                                .border(2.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        )
                    } else {
                        AvatarBadge(name = peerName, color = MaterialTheme.colorScheme.primary, sizeDp = 116)
                    }
                }
            }
        }

        if (!isInPip) Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = 34.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = peerName, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = when {
                        !callConnected && isCaller -> "Đang đổ chuông..."
                        iceStateText != null && callConnected -> "$iceStateText • $durationText"
                        !callConnected -> "Đang kết nối WebRTC..."
                        else -> "Đang gọi • $durationText"
                    },
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (callConnected && networkBars > 0) {
                    val barColor = when {
                        networkBars >= 3 -> Color(0xFF22C55E)
                        networkBars == 2 -> Color(0xFFF59E0B)
                        else -> Color(0xFFEF4444)
                    }
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.height(14.dp)
                    ) {
                        for (i in 1..4) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height((4 + i * 2.5f).dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (i <= networkBars) barColor else Color.White.copy(alpha = 0.25f))
                            )
                        }
                    }
                    if (networkRttMs >= 0) {
                        Text("${networkRttMs}ms", color = barColor, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            callErrorText?.let { err ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = err,
                    color = Color(0xFFFFD1D1),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF7F1D1D).copy(alpha = 0.78f))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }

            if (!readyForWebRtc) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Cần cấp quyền Micro & Camera để gọi trực tuyến",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            permLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA))
                        }
                    ) { Text("Cấp quyền") }
                }
            }
        }

        if (!isInPip) Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                CallButton(
                    icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                    label = if (isMuted) "Tắt mic" else "Micro",
                    active = !isMuted,
                    onClick = {
                        isMuted = !isMuted
                        webViewRef?.evaluateJavascript("window.setAudioEnabled && window.setAudioEnabled(${!isMuted});", null)
                    }
                )
                CallButton(
                    icon = if (isSpeakerOn) Icons.Rounded.VolumeUp else Icons.Rounded.PhoneInTalk,
                    label = if (isSpeakerOn) "Loa ngoài" else "Loa trong",
                    active = isSpeakerOn,
                    onClick = { isSpeakerOn = !isSpeakerOn }
                )
                CallButton(
                    icon = if (isCamEnabled) Icons.Rounded.Videocam else Icons.Rounded.VideocamOff,
                    label = if (isCamEnabled) "Camera bật" else "Camera tắt",
                    active = isCamEnabled,
                    onClick = {
                        if (!isCamEnabled) {
                            if (!hasCamera) {
                                pendingEnableCamera = true
                                permLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                            } else {
                                isCamEnabled = true
                                callErrorText = null
                                webViewRef?.evaluateJavascript("window.setVideoEnabled && window.setVideoEnabled(true);", null)
                            }
                        } else {
                            isCamEnabled = false
                            webViewRef?.evaluateJavascript("window.setVideoEnabled && window.setVideoEnabled(false);", null)
                        }
                    }
                )
                if (isVideo || isCamEnabled || hasLocalVideo) {
                    CallButton(
                        icon = Icons.Rounded.Cameraswitch,
                        label = "Đổi cam",
                        active = true,
                        onClick = {
                            webViewRef?.evaluateJavascript("window.switchCamera && window.switchCamera();", null)
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEF4444))
                    .clickable { onEndCall(elapsedSeconds) },
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = Icons.Rounded.CallEnd, contentDescription = "Kết thúc", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }
    }
}

@Composable
private fun CallButton(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(if (active) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Icon(imageVector = icon, contentDescription = label, tint = Color.White) }
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = label, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall)
    }
}

private fun buildWebRtcHtml(isVideo: Boolean, isCaller: Boolean): String = """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<style>
  html, body { margin:0; padding:0; width:100%; height:100%; background:transparent; overflow:hidden; }
  #remoteVideo {
    position:fixed; inset:0; width:100%; height:100%; object-fit:cover;
    background:transparent; opacity:0; transition:opacity 0.22s ease; pointer-events:none;
  }
  #remoteVideo.active { opacity:1; }
  #localVideo {
    position:fixed; right:16px; top:112px; width:112px; height:156px;
    border-radius:16px; object-fit:cover; background:#111827;
    border:1.5px solid rgba(255,255,255,0.32); z-index:10; transform:scaleX(-1);
    box-shadow:0 8px 24px rgba(0,0,0,0.45);
    opacity:0; pointer-events:none; transition:opacity 0.22s ease;
  }
  #localVideo.active { opacity:1; }
</style>
</head>
<body>
  <video id="remoteVideo" autoplay playsinline poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"></video>
  <video id="localVideo" autoplay playsinline muted poster="data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7"></video>
<script>
  const wantsVideo = $isVideo;
  const amCaller = $isCaller;
  const ICE_CONFIG = {
    iceServers: [
      { urls: 'stun:stun.cloudflare.com:3478' },
      { urls: 'stun:stun.l.google.com:19302' },
      { urls: 'stun:stun1.l.google.com:19302' },
      {
        urls: [
          'turn:openrelay.metered.ca:80',
          'turn:openrelay.metered.ca:443',
          'turn:openrelay.metered.ca:443?transport=tcp'
        ],
        username: 'openrelayproject',
        credential: 'openrelayproject'
      }
    ],
    iceCandidatePoolSize: 6
  };

  let localStream = null;
  let remoteStream = new MediaStream();
  let pc = null;
  let facingMode = 'user';
  let hasReceivedAnswer = false;
  let offerSent = false;
  let retryTimer = null;
  let remoteVideoActive = false;
  let localVideoActive = false;
  const pendingIce = [];

  const remoteVideo = document.getElementById('remoteVideo');
  const localVideo = document.getElementById('localVideo');
  remoteVideo.srcObject = remoteStream;

  function reportState(txt) {
    if (window.ZagerBridge && window.ZagerBridge.onStateChange) {
      window.ZagerBridge.onStateChange(txt);
    }
  }

  function reportError(txt) {
    if (window.ZagerBridge && window.ZagerBridge.onError) {
      window.ZagerBridge.onError(txt);
    }
  }

  function setLocalVideoVisible(active) {
    if (localVideoActive === active) return;
    localVideoActive = active;
    localVideo.classList.toggle('active', active);
    if (window.ZagerBridge && window.ZagerBridge.onLocalVideoState) {
      window.ZagerBridge.onLocalVideoState(active);
    }
  }

  function setRemoteVideoVisible(active) {
    if (remoteVideoActive === active) return;
    remoteVideoActive = active;
    remoteVideo.classList.toggle('active', active);
    if (window.ZagerBridge && window.ZagerBridge.onRemoteVideoState) {
      window.ZagerBridge.onRemoteVideoState(active);
    }
  }

  function refreshRemoteVideoState() {
    const hasLiveVideo = remoteStream.getVideoTracks().some(t => t.readyState === 'live' && !t.muted);
    const hasSize = remoteVideo.videoWidth > 0 && remoteVideo.videoHeight > 0;
    setRemoteVideoVisible(hasLiveVideo && hasSize);
  }

  remoteVideo.addEventListener('loadedmetadata', () => { remoteVideo.play().catch(() => {}); refreshRemoteVideoState(); });
  remoteVideo.addEventListener('playing', refreshRemoteVideoState);
  remoteVideo.addEventListener('resize', refreshRemoteVideoState);
  setInterval(refreshRemoteVideoState, 1000);

  async function captureVideoTrack() {
    try {
      const vs = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: facingMode, width: { ideal: 720 }, height: { ideal: 1280 } },
        audio: false
      });
      return vs.getVideoTracks()[0] || null;
    } catch (e) {
      const vs = await navigator.mediaDevices.getUserMedia({ video: true, audio: false });
      return vs.getVideoTracks()[0] || null;
    }
  }

  async function initMedia() {
    if (localStream) return localStream;
    try {
      localStream = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
        video: wantsVideo ? { facingMode: facingMode, width: { ideal: 720 }, height: { ideal: 1280 } } : false
      });
    } catch (e) {
      if (wantsVideo) {
        try {
          localStream = await navigator.mediaDevices.getUserMedia({ audio: true, video: true });
        } catch (e2) {
          localStream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
          reportError('Không mở được camera, tiếp tục bằng gọi thoại');
        }
      } else {
        localStream = await navigator.mediaDevices.getUserMedia({ audio: true, video: false });
      }
    }
    localVideo.srcObject = localStream;
    localVideo.play().catch(() => {});
    const vTrack = localStream.getVideoTracks()[0];
    setLocalVideoVisible(!!(vTrack && vTrack.enabled && vTrack.readyState === 'live'));
    return localStream;
  }

  async function sendRenegotiationOffer() {
    if (!pc) return;
    try {
      if (pc.signalingState !== 'stable') return;
      const offer = await pc.createOffer({ offerToReceiveAudio: true, offerToReceiveVideo: true });
      await pc.setLocalDescription(offer);
      if (window.ZagerBridge) {
        window.ZagerBridge.sendSignal(JSON.stringify({ type: 'offer', sdp: offer }));
      }
    } catch (e) {
      console.error('Renegotiate error', e);
    }
  }

  async function ensurePc() {
    if (pc) return pc;
    await initMedia();
    pc = new RTCPeerConnection(ICE_CONFIG);
    localStream.getTracks().forEach(t => pc.addTrack(t, localStream));

    pc.ontrack = (ev) => {
      const tracks = (ev.streams && ev.streams[0]) ? ev.streams[0].getTracks() : (ev.track ? [ev.track] : []);
      tracks.forEach(t => {
        if (!remoteStream.getTracks().some(x => x.id === t.id)) {
          remoteStream.addTrack(t);
          if (t.kind === 'video') {
            t.onunmute = refreshRemoteVideoState;
            t.onmute = () => setRemoteVideoVisible(false);
            t.onended = () => setRemoteVideoVisible(false);
          }
        }
      });
      remoteVideo.srcObject = remoteStream;
      remoteVideo.play().catch(() => {});
      refreshRemoteVideoState();
    };

    pc.onicecandidate = (ev) => {
      if (ev.candidate && window.ZagerBridge) {
        window.ZagerBridge.sendSignal(JSON.stringify({ type: 'ice', candidate: ev.candidate }));
      }
    };

    pc.oniceconnectionstatechange = () => {
      const s = pc.iceConnectionState;
      if (s === 'connected' || s === 'completed') {
        reportState(remoteVideoActive ? 'Đã kết nối HD' : 'Đã kết nối');
        remoteVideo.play().catch(() => {});
        refreshRemoteVideoState();
      } else if (s === 'checking') {
        reportState('Đang thiết lập kết nối...');
      } else if (s === 'disconnected' || s === 'failed') {
        reportState('Đang kết nối lại...');
        if (amCaller && pc.restartIce) {
          try { pc.restartIce(); } catch {}
        }
      }
    };

    if (window.__statsTimer) clearInterval(window.__statsTimer);
    window.__statsTimer = setInterval(async () => {
      if (!pc || pc.connectionState === 'closed') return;
      try {
        const stats = await pc.getStats();
        let rtt = -1;
        stats.forEach(rep => {
          if (rep.type === 'candidate-pair' && rep.state === 'succeeded' && typeof rep.currentRoundTripTime === 'number') {
            rtt = Math.round(rep.currentRoundTripTime * 1000);
          }
        });
        if (rtt >= 0 && window.ZagerBridge && window.ZagerBridge.onNetworkQuality) {
          const bars = rtt < 120 ? 4 : (rtt < 240 ? 3 : (rtt < 420 ? 2 : 1));
          window.ZagerBridge.onNetworkQuality(bars, rtt);
        }
      } catch (e) {}
    }, 2000);

    return pc;
  }

  window.notifyPeerReady = async function() {
    await ensurePc();
    if (window.ZagerBridge) {
      window.ZagerBridge.sendSignal(JSON.stringify({ type: 'ready' }));
    }
  };

  window.startWebRtcOffer = async function(force) {
    if (!amCaller) return;
    if (hasReceivedAnswer && !force) return;
    const conn = await ensurePc();
    if (offerSent && !force && conn.signalingState === 'have-local-offer') {
      if (conn.localDescription && window.ZagerBridge) {
        window.ZagerBridge.sendSignal(JSON.stringify({ type: 'offer', sdp: conn.localDescription }));
      }
      return;
    }
    offerSent = true;
    reportState(wantsVideo ? 'Đang kết nối hình ảnh...' : 'Đang kết nối...');
    const offer = await conn.createOffer({ offerToReceiveAudio: true, offerToReceiveVideo: true });
    await conn.setLocalDescription(offer);
    if (window.ZagerBridge) {
      window.ZagerBridge.sendSignal(JSON.stringify({ type: 'offer', sdp: offer }));
    }
    if (retryTimer) clearTimeout(retryTimer);
    retryTimer = setTimeout(() => {
      if (!hasReceivedAnswer && pc && pc.localDescription && window.ZagerBridge) {
        window.ZagerBridge.sendSignal(JSON.stringify({ type: 'offer', sdp: pc.localDescription }));
      }
    }, 2200);
  };

  window.onRemoteSignal = async function(raw) {
    try {
      const msg = typeof raw === 'string' ? JSON.parse(raw) : raw;
      if (msg.type === 'ready') {
        if (amCaller && !hasReceivedAnswer) {
          await window.startWebRtcOffer(true);
        }
        return;
      }
      const conn = await ensurePc();
      if (msg.type === 'offer') {
        if (conn.signalingState !== 'stable') {
          await conn.setLocalDescription({ type: 'rollback' }).catch(() => {});
        }
        await conn.setRemoteDescription(new RTCSessionDescription(msg.sdp));
        const ans = await conn.createAnswer();
        await conn.setLocalDescription(ans);
        if (window.ZagerBridge) {
          window.ZagerBridge.sendSignal(JSON.stringify({ type: 'answer', sdp: ans }));
        }
        while (pendingIce.length) {
          await conn.addIceCandidate(new RTCIceCandidate(pendingIce.shift())).catch(() => {});
        }
        refreshRemoteVideoState();
      } else if (msg.type === 'answer') {
        hasReceivedAnswer = true;
        if (retryTimer) { clearTimeout(retryTimer); retryTimer = null; }
        if (conn.signalingState === 'have-local-offer') {
          await conn.setRemoteDescription(new RTCSessionDescription(msg.sdp));
          while (pendingIce.length) {
            await conn.addIceCandidate(new RTCIceCandidate(pendingIce.shift())).catch(() => {});
          }
          refreshRemoteVideoState();
        }
      } else if (msg.type === 'ice' && msg.candidate) {
        if (conn.remoteDescription) {
          await conn.addIceCandidate(new RTCIceCandidate(msg.candidate)).catch(() => {});
        } else {
          pendingIce.push(msg.candidate);
        }
      }
    } catch (e) {
      console.error('Signal error', e);
    }
  };

  window.setAudioEnabled = function(enabled) {
    if (localStream) localStream.getAudioTracks().forEach(t => t.enabled = enabled);
  };

  window.setVideoEnabled = async function(enabled) {
    try {
      await initMedia();
      const existing = localStream.getVideoTracks().filter(t => t.readyState === 'live');
      if (!enabled) {
        existing.forEach(t => t.enabled = false);
        setLocalVideoVisible(false);
        return;
      }
      if (existing.length > 0) {
        existing.forEach(t => t.enabled = true);
        localVideo.srcObject = localStream;
        localVideo.play().catch(() => {});
        setLocalVideoVisible(true);
        return;
      }
      const newTrack = await captureVideoTrack();
      if (!newTrack) {
        reportError('Không tìm thấy camera trên thiết bị');
        return;
      }
      localStream.addTrack(newTrack);
      localVideo.srcObject = localStream;
      localVideo.style.transform = facingMode === 'user' ? 'scaleX(-1)' : 'none';
      localVideo.play().catch(() => {});
      setLocalVideoVisible(true);
      if (pc) {
        const sender = pc.getSenders().find(s => s.track && s.track.kind === 'video');
        if (sender) {
          await sender.replaceTrack(newTrack);
        } else {
          pc.addTrack(newTrack, localStream);
          await sendRenegotiationOffer();
        }
      }
    } catch (e) {
      setLocalVideoVisible(false);
      reportError('Không mở được camera (hãy kiểm tra quyền hoặc ứng dụng khác đang dùng)');
    }
  };

  window.switchCamera = async function() {
    if (!localStream || localStream.getVideoTracks().length === 0) {
      await window.setVideoEnabled(true);
      return;
    }
    facingMode = facingMode === 'user' ? 'environment' : 'user';
    localVideo.style.transform = facingMode === 'user' ? 'scaleX(-1)' : 'none';
    try {
      const newTrack = await captureVideoTrack();
      const oldTrack = localStream.getVideoTracks()[0];
      if (pc && newTrack) {
        const sender = pc.getSenders().find(s => s.track && s.track.kind === 'video');
        if (sender) await sender.replaceTrack(newTrack);
      }
      if (oldTrack) {
        localStream.removeTrack(oldTrack);
        oldTrack.stop();
      }
      if (newTrack) localStream.addTrack(newTrack);
      localVideo.srcObject = localStream;
      localVideo.play().catch(() => {});
      setLocalVideoVisible(!!newTrack);
    } catch (e) {
      reportError('Không đổi được camera');
    }
  };

  window.closeCall = function() {
    if (retryTimer) { clearTimeout(retryTimer); retryTimer = null; }
    if (window.__statsTimer) { clearInterval(window.__statsTimer); window.__statsTimer = null; }
    if (pc) { pc.close(); pc = null; }
    if (localStream) { localStream.getTracks().forEach(t => t.stop()); localStream = null; }
  };

  initMedia()
    .then(() => {
      if (window.ZagerBridge && window.ZagerBridge.onPageReady) {
        window.ZagerBridge.onPageReady();
      }
    })
    .catch((e) => {
      reportError('Không thể truy cập micro/camera');
      if (window.ZagerBridge && window.ZagerBridge.onPageReady) {
        window.ZagerBridge.onPageReady();
      }
    });
</script>
</body>
</html>
""".trimIndent()
