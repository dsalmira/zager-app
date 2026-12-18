package com.zager.app.util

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
        val authToken = prefs.getAuthToken() ?: return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            ZagerApp.api.registerPushToken(ZagerPreferences.DEFAULT_SERVER_URL, authToken, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val friendId = data["friendId"] ?: return
        val prefs = ZagerPreferences(applicationContext)
        if (prefs.isChatMuted(friendId)) return
        val title = data["title"] ?: "Tin nhắn Zager"
        val body = if (prefs.shouldHideChatPreview(friendId)) "Bạn có tin nhắn mới" else data["body"] ?: "Bạn có tin nhắn mới"
        NotificationHelper.showMessageNotification(applicationContext, title, body, friendId)
    }
}
