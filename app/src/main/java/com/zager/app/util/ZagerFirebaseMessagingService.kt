package com.zager.app.util

import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.zager.app.ZagerApp
import com.zager.app.data.ZagerPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ZagerFirebaseMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val prefs = ZagerPreferences(applicationContext)
        prefs.savePushToken(token)
        if (!prefs.settings.value.notificationsEnabled) return
        val authToken = prefs.getAuthToken() ?: return
        val deviceId = prefs.getOrCreateDevicePushId()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            ZagerApp.api.registerPushToken(ZagerPreferences.DEFAULT_SERVER_URL, authToken, token, deviceId)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val prefs = ZagerPreferences(applicationContext)
        val kind = data["kind"] ?: "message"
        val avatarFileId = data["avatarFileId"]?.takeIf { it.isNotBlank() && it != "null" }

        // Guard against stray FCM pushes meant for another account previously on this phone,
        // and never pop a notification/bubble of the currently signed-in user themselves.
        if (kind != "test") {
            val meId = prefs.getSavedUserId()
            if (meId.isNullOrBlank()) return
            val recipientId = data["recipientId"]?.takeIf { it.isNotBlank() && it != "null" }
            if (recipientId != null && recipientId != meId) {
                val authToken = prefs.getAuthToken()
                if (!authToken.isNullOrBlank() && prefs.settings.value.notificationsEnabled) {
                    val deviceId = prefs.getOrCreateDevicePushId()
                    runCatching {
                        FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener {
                            runCatching {
                                FirebaseMessaging.getInstance().token.addOnSuccessListener { fresh ->
                                    prefs.savePushToken(fresh)
                                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                                        ZagerApp.api.registerPushToken(
                                            ZagerPreferences.DEFAULT_SERVER_URL,
                                            authToken,
                                            fresh,
                                            deviceId
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                return
            }
            val senderId = data["senderId"]?.takeIf { it.isNotBlank() && it != "null" }
                ?: data["friendId"]?.takeIf { it.isNotBlank() && it != "null" }
            if (senderId != null && senderId == meId && kind != "call_end") return
        }

        when (kind) {
            "call_invite" -> {
                val callId = data["callId"].orEmpty()
                if (callId.isBlank()) return
                val callerId = data["callerId"] ?: data["friendId"].orEmpty()
                val callerName = data["callerName"] ?: data["title"] ?: "Cuộc gọi Zager"
                val isVideo = data["isVideo"] == "1" || data["isVideo"].equals("true", ignoreCase = true)
                if (NotificationHelper.hasNotificationPermission(applicationContext)) {
                    NotificationHelper.showIncomingCallNotification(
                        context = applicationContext,
                        callId = callId,
                        callerId = callerId,
                        callerName = callerName,
                        isVideo = isVideo,
                        avatarFileId = avatarFileId
                    )
                } else {
                    CallAudioHelper.startIncomingRing(applicationContext)
                }
            }

            "call_end" -> {
                val callId = data["callId"].orEmpty()
                CallAudioHelper.stopAll()
                if (callId.isNotBlank()) {
                    NotificationHelper.cancelIncomingCallNotification(applicationContext, callId)
                    ZagerApp.pendingIncomingCallDismiss.value = callId
                }
            }

            "test" -> {
                val title = data["title"] ?: "Zager • Kiểm tra thông báo"
                val body = data["body"] ?: "Thông báo đẩy hoạt động bình thường!"
                NotificationHelper.showActivityNotification(
                    context = applicationContext,
                    title = title,
                    body = body,
                    friendId = "test",
                    dedupKey = "test:${data["testId"] ?: System.currentTimeMillis()}"
                )
            }

            "activity" -> {
                if (!prefs.settings.value.notificationsEnabled) return
                if (ZagerApp.isAppInForeground) return
                val friendId = data["friendId"].orEmpty()
                if (friendId.isNotBlank() && prefs.isChatMuted(friendId)) return
                val title = data["title"] ?: "Hoạt động Zager"
                val body = data["body"] ?: "Có hoạt động mới trên Zager"
                NotificationHelper.showActivityNotification(
                    context = applicationContext,
                    title = title,
                    body = body,
                    friendId = friendId,
                    avatarFileId = avatarFileId
                )
            }

            else -> {
                if (!prefs.settings.value.notificationsEnabled) return
                val groupId = data["groupId"]?.takeIf { it.isNotBlank() && it != "null" }
                val rawFriendId = data["friendId"]?.takeIf { it.isNotBlank() && it != "null" }
                if (groupId == null) {
                    val friendId = rawFriendId ?: return
                    if (prefs.isChatMuted(friendId)) return
                    if (ZagerApp.isAppInForeground && ZagerApp.activeChatFriendId == friendId) return
                    val isLocked = prefs.isChatLocked("dm:$friendId")
                    val title = data["title"] ?: "Tin nhắn Zager"
                    val body = when {
                        isLocked -> "🔒 Tin nhắn đã khóa"
                        prefs.shouldHideChatPreview(friendId) -> "Bạn có tin nhắn mới"
                        else -> data["body"] ?: "Bạn có tin nhắn mới"
                    }
                    val messageId = data["messageId"]?.takeIf { it.isNotBlank() && it != "null" }
                    NotificationHelper.showMessageNotification(
                        context = applicationContext,
                        title = title,
                        messagePreview = body,
                        friendId = friendId,
                        avatarFileId = avatarFileId,
                        messageId = messageId,
                        hideReply = isLocked
                    )
                } else {
                    if (ZagerApp.isAppInForeground && ZagerApp.activeGroupId == groupId) return
                    val isLocked = prefs.isChatLocked("group:$groupId")
                    val title = data["title"] ?: "Tin nhắn nhóm Zager"
                    val body = if (isLocked) "🔒 Tin nhắn nhóm đã khóa" else data["body"] ?: "Bạn có tin nhắn nhóm mới"
                    val messageId = data["messageId"]?.takeIf { it.isNotBlank() && it != "null" }
                    NotificationHelper.showMessageNotification(
                        context = applicationContext,
                        title = title,
                        messagePreview = body,
                        friendId = "group_$groupId",
                        avatarFileId = avatarFileId,
                        messageId = messageId,
                        groupId = groupId,
                        hideReply = isLocked
                    )
                }
            }
        }
    }
}
