package com.zager.app.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.zager.app.ZagerApp
import com.zager.app.data.MessageType
import com.zager.app.data.ZagerPreferences
import kotlinx.coroutines.runBlocking

class ReplyMessageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val friendId = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_FRIEND_ID).orEmpty()
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(NotificationHelper.EXTRA_REPLY_TEXT)?.toString()?.trim().orEmpty()
        if (friendId.isBlank() || reply.isBlank()) return
        val pending = goAsync()
        Thread {
            try {
                val token = ZagerPreferences(context).getAuthToken() ?: return@Thread
                val result = runBlocking {
                    ZagerApp.api.sendMessage(ZagerPreferences.DEFAULT_SERVER_URL, token, friendId, MessageType.TEXT, reply)
                }
                result.onSuccess {
                    val id = (friendId.hashCode() and 0x7FFFFFFF) % 50000 + 2000
                    NotificationManagerCompat.from(context).cancel(id)
                }.onFailure {
                    Handler(Looper.getMainLooper()).post {
                        Toast.makeText(context.applicationContext, "Không gửi được trả lời. Mở Zager để thử lại.", Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
