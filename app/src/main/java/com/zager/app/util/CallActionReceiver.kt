package com.zager.app.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zager.app.ZagerApp
import org.json.JSONObject

class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val callId = intent.getStringExtra(EXTRA_CALL_ID).orEmpty()
        val callerId = intent.getStringExtra(EXTRA_CALLER_ID).orEmpty()
        val action = intent.action.orEmpty()

        CallAudioHelper.stopAll()
        if (callId.isNotBlank()) {
            NotificationHelper.cancelIncomingCallNotification(context, callId)
        }

        if (action == ACTION_DECLINE && callId.isNotBlank() && callerId.isNotBlank()) {
            ZagerApp.api.sendWsPayload(
                JSONObject().apply {
                    put("type", "call_reject")
                    put("toUserId", callerId)
                    put("callId", callId)
                }
            )
            ZagerApp.pendingIncomingCallDismiss.value = callId
        }
    }

    companion object {
        const val ACTION_DECLINE = "com.zager.app.ACTION_CALL_DECLINE"
        const val EXTRA_CALL_ID = "extra_call_id"
        const val EXTRA_CALLER_ID = "extra_caller_id"
        const val EXTRA_CALLER_NAME = "extra_caller_name"
        const val EXTRA_CALL_IS_VIDEO = "extra_call_is_video"
        const val EXTRA_CALL_AUTO_ANSWER = "extra_call_auto_answer"
    }
}
