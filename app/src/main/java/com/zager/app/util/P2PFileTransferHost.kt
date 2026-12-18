package com.zager.app.util

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.OutputStream

data class P2PTransferSession(
    val transferId: String,
    val peerId: String,
    val isSender: Boolean,
    val fileUri: Uri? = null,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun P2PFileTransferHost(
    context: Context,
    session: P2PTransferSession,
    peerAccepted: Boolean,
    remoteSignals: SharedFlow<Pair<String, String>>,
    onSendSignal: (transferId: String, peerId: String, signalJson: String) -> Unit,
    onProgress: (Float, String) -> Unit,
    onCompleted: (success: Boolean, message: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val streamLock = remember { Any() }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var outStream by remember { mutableStateOf<OutputStream?>(null) }
    var receivedBytes by remember { mutableStateOf(0L) }

    LaunchedEffect(peerAccepted, webViewRef) {
        if (peerAccepted && session.isSender && webViewRef != null) {
            webViewRef?.evaluateJavascript("window.startP2POffer && window.startP2POffer();", null)
        }
    }

    LaunchedEffect(webViewRef) {
        remoteSignals.collect { (tid, signalJson) ->
            if (tid == session.transferId) {
                val quoted = JSONObject.quote(signalJson)
                webViewRef?.evaluateJavascript("window.onP2PSignal && window.onP2PSignal($quoted);", null)
            }
        }
    }

    DisposableEffect(session.transferId) {
        onDispose {
            runCatching { outStream?.close() }
            webViewRef?.evaluateJavascript("window.closeP2P && window.closeP2P();", null)
            webViewRef?.destroy()
        }
    }

    AndroidView(
        modifier = Modifier.size(1.dp),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun sendSignal(json: String) {
                            mainHandler.post {
                                onSendSignal(session.transferId, session.peerId, json)
                            }
                        }

                        @JavascriptInterface
                        fun onChannelReady() {
                            if (!session.isSender || session.fileUri == null) return
                            scope.launch(Dispatchers.IO) {
                                runCatching {
                                    val buffer = ByteArray(24 * 1024)
                                    var sent = 0L
                                    context.contentResolver.openInputStream(session.fileUri)?.use { input ->
                                        while (true) {
                                            val read = input.read(buffer)
                                            if (read <= 0) break
                                            val b64 = Base64.encodeToString(buffer, 0, read, Base64.NO_WRAP)
                                            val quoted = JSONObject.quote(b64)
                                            webViewRef?.post {
                                                webViewRef?.evaluateJavascript("window.sendP2PChunk($quoted);", null)
                                            }
                                            sent += read
                                            val p = if (session.fileSizeBytes > 0L) {
                                                (sent.toFloat() / session.fileSizeBytes.toFloat()).coerceIn(0f, 1f)
                                            } else 0.5f
                                            val label = "Đang truyền P2P: ${FileUtils.formatFileSize(sent)}"
                                            mainHandler.post { onProgress(p, label) }
                                            kotlinx.coroutines.delay(6)
                                        }
                                    } ?: error("Không thể đọc tệp từ thiết bị")
                                    webViewRef?.post {
                                        webViewRef?.evaluateJavascript("window.sendP2PDone();", null)
                                    }
                                    mainHandler.post {
                                        onCompleted(true, "Đã truyền xong ${session.fileName} trực tiếp P2P!")
                                    }
                                }.onFailure { err ->
                                    mainHandler.post {
                                        onCompleted(false, "Lỗi truyền P2P: ${err.message}")
                                    }
                                }
                            }
                        }

                        @JavascriptInterface
                        fun onReceiveChunk(b64: String) {
                            runCatching {
                                val bytes = Base64.decode(b64, Base64.NO_WRAP)
                                val currentReceived: Long
                                synchronized(streamLock) {
                                    if (outStream == null) {
                                        outStream = FileUtils.openDownloadsOutputStream(
                                            context,
                                            session.fileName,
                                            session.mimeType
                                        )
                                    }
                                    outStream?.write(bytes)
                                    receivedBytes += bytes.size
                                    currentReceived = receivedBytes
                                }
                                val p = if (session.fileSizeBytes > 0L) {
                                    (currentReceived.toFloat() / session.fileSizeBytes.toFloat()).coerceIn(0f, 1f)
                                } else 0.5f
                                val label = "Đang nhận P2P: ${FileUtils.formatFileSize(currentReceived)}"
                                mainHandler.post { onProgress(p, label) }
                            }
                        }

                        @JavascriptInterface
                        fun onReceiveDone() {
                            runCatching {
                                synchronized(streamLock) {
                                    outStream?.flush()
                                    outStream?.close()
                                    outStream = null
                                }
                            }
                            mainHandler.post {
                                onCompleted(true, "Đã lưu ${session.fileName} vào Downloads/Zager")
                            }
                        }
                    },
                    "ZagerP2P"
                )
                loadDataWithBaseURL("https://zager.local/", buildP2PHtml(), "text/html", "UTF-8", null)
                webViewRef = this
            }
        }
    )
}

private fun buildP2PHtml(): String = """
<!DOCTYPE html>
<html>
<body>
<script>
  let pc = null;
  let dc = null;
  const pendingIce = [];
  const sendQueue = [];
  let draining = false;

  function b64ToBytes(b64) {
    const bin = atob(b64);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }

  function bytesToB64(buf) {
    const bytes = new Uint8Array(buf);
    let bin = '';
    const step = 0x8000;
    for (let i = 0; i < bytes.length; i += step) {
      bin += String.fromCharCode.apply(null, bytes.subarray(i, i + step));
    }
    return btoa(bin);
  }

  function drainSendQueue() {
    if (draining || !dc || dc.readyState !== 'open') return;
    draining = true;
    while (sendQueue.length > 0 && dc && dc.readyState === 'open') {
      if (dc.bufferedAmount > 4 * 1024 * 1024) {
        draining = false;
        setTimeout(drainSendQueue, 30);
        return;
      }
      const next = sendQueue.shift();
      dc.send(next);
    }
    draining = false;
  }

  function ensurePc() {
    if (pc) return pc;
    pc = new RTCPeerConnection({
      iceServers: [
        { urls: 'stun:stun.l.google.com:19302' },
        { urls: 'stun:stun1.l.google.com:19302' }
      ]
    });
    pc.onicecandidate = (ev) => {
      if (ev.candidate && window.ZagerP2P) {
        window.ZagerP2P.sendSignal(JSON.stringify({ type: 'ice', candidate: ev.candidate }));
      }
    };
    pc.ondatachannel = (ev) => {
      setupChannel(ev.channel);
    };
    return pc;
  }

  function setupChannel(channel) {
    dc = channel;
    dc.binaryType = 'arraybuffer';
    dc.bufferedAmountLowThreshold = 1024 * 1024;
    dc.onbufferedamountlow = drainSendQueue;
    dc.onopen = () => {
      if (window.ZagerP2P) window.ZagerP2P.onChannelReady();
    };
    dc.onmessage = (ev) => {
      if (ev.data === '__DONE__') {
        if (window.ZagerP2P) window.ZagerP2P.onReceiveDone();
      } else if (ev.data instanceof ArrayBuffer) {
        if (window.ZagerP2P) window.ZagerP2P.onReceiveChunk(bytesToB64(ev.data));
      } else if (typeof ev.data === 'string') {
        if (window.ZagerP2P) window.ZagerP2P.onReceiveChunk(ev.data);
      }
    };
  }

  window.startP2POffer = async function() {
    const conn = ensurePc();
    setupChannel(conn.createDataChannel('zager_file', { ordered: true }));
    const offer = await conn.createOffer();
    await conn.setLocalDescription(offer);
    if (window.ZagerP2P) {
      window.ZagerP2P.sendSignal(JSON.stringify({ type: 'offer', sdp: offer }));
    }
  };

  window.onP2PSignal = async function(raw) {
    const msg = JSON.parse(raw);
    const conn = ensurePc();
    if (msg.type === 'offer') {
      await conn.setRemoteDescription(new RTCSessionDescription(msg.sdp));
      const ans = await conn.createAnswer();
      await conn.setLocalDescription(ans);
      if (window.ZagerP2P) {
        window.ZagerP2P.sendSignal(JSON.stringify({ type: 'answer', sdp: ans }));
      }
      while (pendingIce.length) {
        await conn.addIceCandidate(new RTCIceCandidate(pendingIce.shift()));
      }
    } else if (msg.type === 'answer') {
      await conn.setRemoteDescription(new RTCSessionDescription(msg.sdp));
      while (pendingIce.length) {
        await conn.addIceCandidate(new RTCIceCandidate(pendingIce.shift()));
      }
    } else if (msg.type === 'ice' && msg.candidate) {
      if (conn.remoteDescription) {
        await conn.addIceCandidate(new RTCIceCandidate(msg.candidate));
      } else {
        pendingIce.push(msg.candidate);
      }
    }
  };

  window.sendP2PChunk = function(b64) {
    if (dc && dc.readyState === 'open') {
      sendQueue.push(b64ToBytes(b64).buffer);
      drainSendQueue();
    }
  };

  window.sendP2PDone = function() {
    if (dc && dc.readyState === 'open') {
      sendQueue.push('__DONE__');
      drainSendQueue();
    }
  };

  window.closeP2P = function() {
    if (dc) { dc.close(); dc = null; }
    if (pc) { pc.close(); pc = null; }
  };
</script>
</body>
</html>
""".trimIndent()
