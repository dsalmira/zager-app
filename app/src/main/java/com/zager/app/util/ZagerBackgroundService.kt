package com.zager.app.util

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.zager.app.ZagerApp
import com.zager.app.data.MessageType
import com.zager.app.data.RealtimeEvent
import com.zager.app.data.ZagerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class ZagerBackgroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val seenMessageIds = HashSet<String>()
    private var startedCollectors = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = NotificationHelper.buildServiceNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                FOREGROUND_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                FOREGROUND_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(FOREGROUND_ID, notification)
        }

        val token = ZagerApp.prefs.getAuthToken()
        if (token.isNullOrBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (!startedCollectors) {
            startedCollectors = true
            startEventCollector()
            startKeepAliveLoop()
        } else {
            ZagerApp.api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, token)
        }

        return START_STICKY
    }

    private fun startEventCollector() {
        serviceScope.launch {
            ZagerApp.api.events.collect { event ->
                val settings = ZagerApp.prefs.settings.value
                if (!settings.notificationsEnabled) return@collect
                val meId = ZagerApp.prefs.getSavedUserId()

                when (event) {
                    is RealtimeEvent.NewMessage -> {
                        val msg = event.message
                        val friendId = if (msg.fromUserId == meId) msg.toUserId else msg.fromUserId
                        if (!meId.isNullOrBlank()) {
                            ZagerApp.prefs.saveLastNotificationMessageTime(meId, friendId, msg.timestamp)
                        }
                        if (msg.fromUserId == meId) return@collect
                        if (!seenMessageIds.add(msg.id)) return@collect
                        if (ZagerApp.prefs.isChatMuted(friendId)) return@collect

                        val viewingSameChat = ZagerApp.isAppInForeground &&
                            ZagerApp.activeChatFriendId == msg.fromUserId
                        if (!viewingSameChat) {
                            val preview = if (ZagerApp.prefs.shouldHideChatPreview(friendId)) "Bạn có tin nhắn mới" else when (msg.type) {
                                MessageType.TEXT -> msg.content
                                MessageType.IMAGE -> "[Hình ảnh] ${msg.fileName ?: ""}"
                                MessageType.VIDEO -> "[Video] ${msg.fileName ?: ""}"
                                MessageType.AUDIO -> "[Tin thoại]"
                                MessageType.FILE -> "[Tệp] ${msg.fileName ?: ""}"
                                MessageType.CALL -> msg.content
                                MessageType.SYSTEM -> msg.content
                            }
                            NotificationHelper.showMessageNotification(
                                context = applicationContext,
                                title = event.senderName,
                                messagePreview = preview,
                                friendId = friendId,
                                timestamp = msg.timestamp
                            )
                        }
                    }

                    is RealtimeEvent.CallInvite -> {
                        if (!ZagerApp.isAppInForeground) {
                            NotificationHelper.showIncomingCallNotification(
                                context = applicationContext,
                                callId = event.offer.callId,
                                callerName = event.offer.fromDisplayName,
                                isVideo = event.offer.isVideo
                            )
                        }
                    }

                    else -> Unit
                }
            }
        }
    }

    private fun startKeepAliveLoop() {
        serviceScope.launch {
            var initializedSnapshot = false
            while (isActive) {
                val token = ZagerApp.prefs.getAuthToken()
                if (token.isNullOrBlank()) {
                    stopSelf()
                    return@launch
                }

                if (!ZagerApp.api.wsConnected.value) {
                    ZagerApp.api.ensureWebSocketConnected(ZagerPreferences.DEFAULT_SERVER_URL, token)
                }

                // Persisted timestamps let a restarted service report messages missed while
                // Xiaomi/Android had killed the app process.
                val notificationsEnabled = ZagerApp.prefs.settings.value.notificationsEnabled
                val mayNotify = notificationsEnabled && !ZagerApp.isAppInForeground
                val userId = ZagerApp.prefs.getSavedUserId()
                if (!userId.isNullOrBlank() && notificationsEnabled && (mayNotify || !initializedSnapshot)) {
                    ZagerApp.api.getFriends(ZagerPreferences.DEFAULT_SERVER_URL, token).onSuccess { list ->
                        for (friend in list) {
                            val previous = ZagerApp.prefs.getLastNotificationMessageTime(userId, friend.id)
                            val isNewIncomingMessage = friend.lastMessageTime > previous &&
                                !friend.lastMessage.startsWith("Bạn: ")

                            if (previous == 0L) {
                                // First run: remember the current state without notifying old messages.
                                ZagerApp.prefs.saveLastNotificationMessageTime(userId, friend.id, friend.lastMessageTime)
                            } else if (friend.lastMessageTime > previous) {
                                val muted = friend.muted || ZagerApp.prefs.isChatMuted(friend.id)
                                if (isNewIncomingMessage && mayNotify && !muted) {
                                    val preview = if (ZagerApp.prefs.shouldHideChatPreview(friend.id)) {
                                        "Bạn có tin nhắn mới"
                                    } else {
                                        friend.lastMessage
                                    }
                                    NotificationHelper.showMessageNotification(
                                        context = applicationContext,
                                        title = friend.displayName,
                                        messagePreview = preview,
                                        friendId = friend.id,
                                        avatarColor = friend.avatarColor,
                                        timestamp = friend.lastMessageTime
                                    )
                                }
                                ZagerApp.prefs.saveLastNotificationMessageTime(userId, friend.id, friend.lastMessageTime)
                            }
                        }
                        initializedSnapshot = true
                    }
                }

                delay(15_000L)
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val FOREGROUND_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, ZagerBackgroundService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ZagerBackgroundService::class.java))
            }
        }
    }
}
