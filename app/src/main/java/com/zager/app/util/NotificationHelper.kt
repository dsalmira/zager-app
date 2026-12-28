package com.zager.app.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.app.NotificationCompat.Action
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.zager.app.MainActivity
import com.zager.app.R
import com.zager.app.data.ZagerPreferences
import java.util.concurrent.TimeUnit

object NotificationHelper {
    const val CHANNEL_MESSAGES = "zager_messages_v2"
    const val CHANNEL_CALLS = "zager_calls_v2"
    const val CHANNEL_ACTIVITY = "zager_activity_v1"
    const val CHANNEL_SERVICE = "zager_background_service"
    const val EXTRA_OPEN_FRIEND_ID = "open_friend_id"
    const val EXTRA_OPEN_GROUP_ID = "open_group_id"
    const val EXTRA_REPLY_TEXT = "zager_reply_text"

    private const val LEGACY_CHANNEL_CALLS = "zager_calls"
    private const val MSG_NOTIF_ID_MIN = 2000
    private const val MSG_NOTIF_ID_MAX = 51999
    private const val ACTIVITY_NOTIF_ID_MIN = 52000
    private const val CALL_NOTIF_ID_BASE = 60000

    private val dedupLock = Any()
    private val seenKeys = object : LinkedHashMap<String, Long>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 300
    }

    /** Returns true only the first time [key] is seen within [ttlMs], preventing FCM + WS double alerts. */
    fun markAndShouldNotify(key: String, ttlMs: Long = 120_000L): Boolean {
        if (key.isBlank()) return true
        val now = System.currentTimeMillis()
        synchronized(dedupLock) {
            val prev = seenKeys[key]
            if (prev != null && now - prev < ttlMs) return false
            seenKeys[key] = now
            return true
        }
    }

    private fun callNotifId(callId: String): Int =
        (callId.hashCode() and 0x7FFFFFFF) % 35000 + CALL_NOTIF_ID_BASE

    private fun defaultRingtoneUri(): Uri? =
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Clean legacy channels
        runCatching { manager.deleteNotificationChannel(LEGACY_CHANNEL_CALLS) }
        runCatching { manager.deleteNotificationChannel("zager_reminders") }

        val messageChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "Tin nhắn & Bóng chat Zager",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Thông báo tin nhắn mới và bong bóng chat nổi từ bạn bè"
            enableVibration(true)
            enableLights(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setAllowBubbles(true)
            }
        }

        val activityChannel = NotificationChannel(
            CHANNEL_ACTIVITY,
            "Hoạt động Zager",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Lượt thích, bình luận, lời mời kết bạn và cảm xúc tin/ghi chú"
            enableVibration(true)
            setShowBadge(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setAllowBubbles(false)
            }
        }

        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            "Cuộc gọi đến Zager",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Chuông báo cuộc gọi thoại và video trực tuyến"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 700, 500, 700, 1100)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
            setSound(
                defaultRingtoneUri(),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }

        val serviceChannel = NotificationChannel(
            CHANNEL_SERVICE,
            "Kết nối chạy nền Zager",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "Giữ kết nối thời gian thực để nhận tin nhắn mọi lúc"
            setShowBadge(false)
        }

        manager.createNotificationChannel(messageChannel)
        manager.createNotificationChannel(activityChannel)
        manager.createNotificationChannel(callChannel)
        manager.createNotificationChannel(serviceChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun buildServiceNotification(context: Context): Notification {
        ensureChannels(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            9999,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_zager_notification)
            .setContentTitle("Zager đang hoạt động")
            .setContentText("Sẵn sàng nhận tin nhắn & cuộc gọi mọi lúc")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pi)
            .build()
    }

    private fun toCenterCroppedSquare(src: Bitmap, size: Int): Bitmap {
        val side = minOf(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val square = Bitmap.createBitmap(src, x, y, side, side)
        return if (side == size) square else Bitmap.createScaledBitmap(square, size, size, true)
    }

    private fun toCircularBitmap(square: Bitmap): Bitmap {
        val size = square.width
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(square, 0f, 0f, paint)
        return out
    }

    private fun createInitialBitmap(name: String, colorHex: Long, size: Int = 192): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorHex.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, bgPaint)

        val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "Z"
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = size * 0.45f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val fm = textPaint.fontMetrics
        val baseline = size / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(initial, size / 2f, baseline, textPaint)
        return bitmap
    }

    private fun loadAvatarBitmap(
        context: Context,
        friendId: String,
        avatarFileId: String?
    ): Bitmap? {
        val prefs = ZagerPreferences(context)
        val cleanArg = avatarFileId?.takeIf { it.isNotBlank() && it != "null" }
        if (cleanArg != null && friendId.isNotBlank() && friendId != "zager_general") {
            prefs.saveFriendAvatarFileId(friendId, cleanArg)
        }
        val resolvedId = cleanArg ?: prefs.getFriendAvatarFileId(friendId) ?: return null
        val safeFriend = friendId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)
        val safeFile = resolvedId.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40)
        val dir = java.io.File(context.cacheDir, "notif_avatars").apply { mkdirs() }
        val cacheFile = java.io.File(dir, "${safeFriend}_${safeFile}.png")

        if (cacheFile.exists() && cacheFile.length() > 0L) {
            android.graphics.BitmapFactory.decodeFile(cacheFile.absolutePath)?.let { return it }
        }

        // Never block the Main thread with network I/O
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return null

        val token = prefs.getAuthToken() ?: return null
        return runCatching {
            val url = com.zager.app.ZagerApp.api.fileUrl(ZagerPreferences.DEFAULT_SERVER_URL, resolvedId, token)
            val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
            }
            conn.inputStream.use { input ->
                val raw = android.graphics.BitmapFactory.decodeStream(input) ?: return null
                val square = toCenterCroppedSquare(raw, 256)
                dir.listFiles()?.filter { it.name.startsWith("${safeFriend}_") && it != cacheFile }?.forEach { it.delete() }
                cacheFile.outputStream().use { out -> square.compress(Bitmap.CompressFormat.PNG, 92, out) }
                square
            }
        }.getOrNull()
    }

    private fun conversationChannel(context: Context, friendId: String, title: String): String {
        val sound = ZagerPreferences(context).getChatNotificationSound(friendId)
        val prefix = "zager_chat_${friendId.hashCode()}_"
        val channelId = "$prefix${sound.hashCode()}"
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Remove stale sound channels for this friend whenever custom sound changes
        runCatching {
            manager.notificationChannels
                .filter { it.id.startsWith(prefix) && it.id != channelId }
                .forEach { manager.deleteNotificationChannel(it.id) }
        }
        if (manager.getNotificationChannel(channelId) == null) {
            val channel = NotificationChannel(channelId, "Tin nhắn • ${title.take(40)}", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Thông báo riêng cho cuộc trò chuyện với $title"
                enableVibration(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setAllowBubbles(true)
                val soundUri = if (sound == "default") {
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                } else {
                    runCatching { Uri.parse(sound) }.getOrNull()?.takeIf { it.scheme != null }
                        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                }
                setSound(soundUri, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            }
            manager.createNotificationChannel(channel)
        }
        return channelId
    }

    fun dmNotifTag(friendId: String): String = "zager_dm_$friendId"
    fun groupNotifTag(groupId: String): String = "zager_grp_$groupId"
    fun activityNotifTag(friendId: String): String = "zager_act_${friendId.ifBlank { "sys" }}"

    fun clearMessageNotifications(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            manager.activeNotifications
                .filter { it.id in MSG_NOTIF_ID_MIN..MSG_NOTIF_ID_MAX || it.tag?.startsWith("zager_") == true }
                .forEach {
                    if (it.tag != null) manager.cancel(it.tag, it.id) else manager.cancel(it.id)
                }
        }
    }

    fun showMessageNotification(
        context: Context,
        title: String,
        messagePreview: String,
        friendId: String = "zager_general",
        avatarColor: Long = 0xFF22D3EE,
        timestamp: Long = System.currentTimeMillis(),
        avatarFileId: String? = null,
        messageId: String? = null,
        groupId: String? = null,
        hideReply: Boolean = false
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return
        if (!messageId.isNullOrBlank() && !markAndShouldNotify("msg:$messageId")) return

        val isGroup = !groupId.isNullOrBlank()
        val channelKey = if (isGroup) "group_$groupId" else friendId
        val messageChannel = conversationChannel(context, channelKey, title)
        val notifId = (channelKey.hashCode() and 0x7FFFFFFF) % 50000 + MSG_NOTIF_ID_MIN
        val shortcutId = "chat_$channelKey"
        val photoSquare = if (isGroup) null else loadAvatarBitmap(context, friendId, avatarFileId)
        val avatarIcon = if (photoSquare != null) {
            IconCompat.createWithAdaptiveBitmap(photoSquare)
        } else {
            IconCompat.createWithAdaptiveBitmap(createInitialBitmap(title, avatarColor))
        }
        val largeIconBitmap = if (photoSquare != null) {
            toCircularBitmap(photoSquare)
        } else {
            createInitialBitmap(title, avatarColor)
        }

        val conversationIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(if (isGroup) "zager://group/$groupId" else "zager://chat/$friendId")
            if (isGroup) putExtra(EXTRA_OPEN_GROUP_ID, groupId) else putExtra(EXTRA_OPEN_FRIEND_ID, friendId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val senderPerson = Person.Builder()
            .setKey(channelKey)
            .setName(title)
            .setIcon(if (photoSquare != null) IconCompat.createWithBitmap(largeIconBitmap) else avatarIcon)
            .setImportant(!isGroup)
            .build()

        val mePerson = Person.Builder()
            .setKey("me")
            .setName("Bạn")
            .build()

        if (!isGroup) {
            runCatching {
                val shortcut = ShortcutInfoCompat.Builder(context, shortcutId)
                    .setShortLabel(title.take(24))
                    .setLongLabel(title)
                    .setIcon(avatarIcon)
                    .setPerson(senderPerson)
                    .setLongLived(true)
                    .setIntent(conversationIntent)
                    .build()
                ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
            }
        }

        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            conversationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val messagingStyle = NotificationCompat.MessagingStyle(mePerson)
            .addMessage(messagePreview, timestamp, senderPerson)

        val builder = NotificationCompat.Builder(context, messageChannel)
            .setSmallIcon(R.drawable.ic_zager_notification)
            .setLargeIcon(largeIconBitmap)
            .setContentTitle(title)
            .setContentText(messagePreview)
            .setStyle(messagingStyle)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .addPerson(senderPerson)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)

        if (!isGroup && !hideReply) {
            builder.setShortcutId(shortcutId)
            val replyIntent = Intent(context, ReplyMessageReceiver::class.java).apply { putExtra(EXTRA_OPEN_FRIEND_ID, friendId) }
            val replyPendingIntent = PendingIntent.getBroadcast(
                context, notifId + 50000, replyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            val remoteInput = RemoteInput.Builder(EXTRA_REPLY_TEXT).setLabel("Trả lời tin nhắn").build()
            builder.addAction(Action.Builder(R.drawable.ic_zager_notification, "Trả lời", replyPendingIntent).addRemoteInput(remoteInput).setAllowGeneratedReplies(true).build())

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bubbleMetadata = NotificationCompat.BubbleMetadata.Builder(shortcutId)
                    .setDesiredHeight(600)
                    .setAutoExpandBubble(false)
                    .setSuppressNotification(false)
                    .build()
                builder.setBubbleMetadata(bubbleMetadata)
            }
        }

        val fcmTag = if (isGroup) groupNotifTag(groupId!!) else dmNotifTag(friendId)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            manager.cancel(fcmTag, 0)
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        }
    }

    /** Quieter non-bubble notification for likes, comments, friend requests, and note reactions. */
    fun showActivityNotification(
        context: Context,
        title: String,
        body: String,
        friendId: String = "",
        avatarFileId: String? = null,
        avatarColor: Long = 0xFF22D3EE,
        dedupKey: String? = null
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return
        val key = dedupKey ?: "act:${friendId}:${body.trim().hashCode()}"
        if (!markAndShouldNotify(key, 30_000L)) return

        val photoSquare = if (friendId.isNotBlank()) loadAvatarBitmap(context, friendId, avatarFileId) else null
        val largeIconBitmap = if (photoSquare != null) {
            toCircularBitmap(photoSquare)
        } else {
            createInitialBitmap(title, avatarColor)
        }
        val notifId = (("${friendId}_$body".hashCode()) and 0x7FFFFFFF) % 7999 + ACTIVITY_NOTIF_ID_MIN
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ACTIVITY)
            .setSmallIcon(R.drawable.ic_zager_notification)
            .setLargeIcon(largeIconBitmap)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            manager.cancel(activityNotifTag(friendId), 0)
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    fun showIncomingCallNotification(
        context: Context,
        callId: String,
        callerId: String,
        callerName: String,
        isVideo: Boolean,
        avatarFileId: String? = null
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return
        if (!markAndShouldNotify("call:$callId", 60_000L)) return

        val notifId = callNotifId(callId)
        val photoSquare = loadAvatarBitmap(context, callerId, avatarFileId)
        val largeIconBitmap = if (photoSquare != null) {
            toCircularBitmap(photoSquare)
        } else {
            createInitialBitmap(callerName, 0xFF0EA5E9)
        }
        val avatarIcon = IconCompat.createWithBitmap(largeIconBitmap)

        val fullScreenIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(CallActionReceiver.EXTRA_CALL_ID, callId)
            putExtra(CallActionReceiver.EXTRA_CALLER_ID, callerId)
            putExtra(CallActionReceiver.EXTRA_CALLER_NAME, callerName)
            putExtra(CallActionReceiver.EXTRA_CALL_IS_VIDEO, isVideo)
            putExtra(CallActionReceiver.EXTRA_CALL_AUTO_ANSWER, false)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            notifId,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(CallActionReceiver.EXTRA_CALL_ID, callId)
            putExtra(CallActionReceiver.EXTRA_CALLER_ID, callerId)
            putExtra(CallActionReceiver.EXTRA_CALLER_NAME, callerName)
            putExtra(CallActionReceiver.EXTRA_CALL_IS_VIDEO, isVideo)
            putExtra(CallActionReceiver.EXTRA_CALL_AUTO_ANSWER, true)
        }
        val answerPi = PendingIntent.getActivity(
            context,
            notifId + 10000,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, CallActionReceiver::class.java).apply {
            action = CallActionReceiver.ACTION_DECLINE
            putExtra(CallActionReceiver.EXTRA_CALL_ID, callId)
            putExtra(CallActionReceiver.EXTRA_CALLER_ID, callerId)
        }
        val declinePi = PendingIntent.getBroadcast(
            context,
            notifId + 20000,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerPerson = Person.Builder()
            .setKey(callerId.ifBlank { callId })
            .setName(callerName)
            .setIcon(avatarIcon)
            .setImportant(true)
            .build()

        val kind = if (isVideo) "Cuộc gọi video đến trên Zager" else "Cuộc gọi thoại đến trên Zager"
        val builder = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_zager_notification)
            .setLargeIcon(largeIconBitmap)
            .setContentTitle(callerName)
            .setContentText(kind)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(45_000L)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .setStyle(
                NotificationCompat.CallStyle.forIncomingCall(callerPerson, declinePi, answerPi)
                    .setIsVideo(isVideo)
            )

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            defaultRingtoneUri()?.let { builder.setSound(it) }
        }

        val notification = builder.build().apply {
            flags = flags or Notification.FLAG_INSISTENT
        }

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, notification)
        }
    }

    fun cancelIncomingCallNotification(context: Context, callId: String) {
        if (callId.isBlank()) return
        runCatching {
            NotificationManagerCompat.from(context).cancel(callNotifId(callId))
        }
    }

    fun isCallNotificationActive(context: Context, callId: String): Boolean {
        if (callId.isBlank()) return false
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val targetId = callNotifId(callId)
        return runCatching {
            manager.activeNotifications.any { it.id == targetId }
        }.getOrDefault(false)
    }
}
