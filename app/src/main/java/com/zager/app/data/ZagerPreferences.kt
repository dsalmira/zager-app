package com.zager.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

data class AppSettings(
    val darkMode: Boolean = true,
    val themeMode: ZagerThemeMode = ZagerThemeMode.DARK_NAVY,
    val accentPreset: AccentPreset = AccentPreset.CYAN,
    val notificationsEnabled: Boolean = true,
    val keepBackgroundService: Boolean = false,
    val serverUrl: String = ZagerPreferences.DEFAULT_SERVER_URL,
    val chatFontSize: String = "medium"
)

class ZagerPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("zager_cf_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadSettings(): AppSettings {
        val fallbackDark = prefs.getBoolean(KEY_DARK_MODE, true)
        val mode = ZagerThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null), fallbackDark)
        return AppSettings(
            darkMode = mode.isDark,
            themeMode = mode,
            accentPreset = AccentPreset.fromKey(prefs.getString(KEY_ACCENT, AccentPreset.CYAN.key)),
            notificationsEnabled = prefs.getBoolean(KEY_NOTIFICATIONS, true),
            keepBackgroundService = prefs.getBoolean(KEY_KEEP_BG_SERVICE, false),
            serverUrl = DEFAULT_SERVER_URL,
            chatFontSize = prefs.getString("chat_font_size", "medium") ?: "medium"
        )
    }

    fun setThemeMode(mode: ZagerThemeMode) {
        prefs.edit()
            .putString(KEY_THEME_MODE, mode.key)
            .putBoolean(KEY_DARK_MODE, mode.isDark)
            .apply()
        _settings.value = _settings.value.copy(themeMode = mode, darkMode = mode.isDark)
    }

    fun setDarkMode(enabled: Boolean) {
        val nextMode = if (enabled) {
            if (_settings.value.themeMode == ZagerThemeMode.OLED_BLACK) ZagerThemeMode.OLED_BLACK else ZagerThemeMode.DARK_NAVY
        } else {
            ZagerThemeMode.LIGHT
        }
        setThemeMode(nextMode)
    }

    fun setAccentPreset(preset: AccentPreset) {
        prefs.edit().putString(KEY_ACCENT, preset.key).apply()
        _settings.value = _settings.value.copy(accentPreset = preset)
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NOTIFICATIONS, enabled).apply()
        _settings.value = _settings.value.copy(notificationsEnabled = enabled)
    }

    fun setKeepBackgroundService(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_KEEP_BG_SERVICE, enabled).apply()
        _settings.value = _settings.value.copy(keepBackgroundService = enabled)
    }

    fun hasSyncedLockedChatsV145(): Boolean = prefs.getBoolean(KEY_LOCKED_CHATS_SYNCED_V145, false)

    fun markSyncedLockedChatsV145() {
        prefs.edit().putBoolean(KEY_LOCKED_CHATS_SYNCED_V145, true).apply()
    }

    fun setChatFontSize(size: String) {
        val clean = if (size in listOf("small", "medium", "large")) size else "medium"
        prefs.edit().putString("chat_font_size", clean).apply()
        _settings.value = _settings.value.copy(chatFontSize = clean)
    }

    fun saveAuthToken(token: String) {
        prefs.edit().putString(KEY_AUTH_TOKEN, token).apply()
    }

    fun getAuthToken(): String? = prefs.getString(KEY_AUTH_TOKEN, null)

    fun saveUserIdentity(userId: String, displayName: String) {
        prefs.edit()
            .putString(KEY_USER_ID, userId)
            .putString(KEY_USER_NAME, displayName)
            .apply()
    }

    fun getSavedUserId(): String? = prefs.getString(KEY_USER_ID, null)

    fun getSavedUserName(): String = prefs.getString(KEY_USER_NAME, "Tôi") ?: "Tôi"
    fun savePushToken(token: String) { prefs.edit().putString(KEY_PUSH_TOKEN, token).apply() }
    fun getPushToken(): String? = prefs.getString(KEY_PUSH_TOKEN, null)?.takeIf { it.isNotBlank() }

    fun getOrCreateDevicePushId(): String {
        val existing = prefs.getString(KEY_DEVICE_PUSH_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = java.util.UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_PUSH_ID, created).apply()
        return created
    }

    fun isAppLockEnabled(): Boolean = !prefs.getString(KEY_APP_PIN_HASH, null).isNullOrBlank()

    fun setAppPin(pin: String) {
        val editor = prefs.edit()
        if (pin.isBlank()) editor.remove(KEY_APP_PIN_HASH).remove(KEY_APP_PIN_SALT)
        else {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            editor.putString(KEY_APP_PIN_SALT, salt).putString(KEY_APP_PIN_HASH, pinHash(pin, salt))
        }
        editor.apply()
    }

    fun verifyAppPin(pin: String): Boolean {
        val stored = prefs.getString(KEY_APP_PIN_HASH, null) ?: return false
        val salt = prefs.getString(KEY_APP_PIN_SALT, null)
        val candidate = if (salt == null) legacyPinHash(pin) else pinHash(pin, salt)
        val valid = MessageDigest.isEqual(stored.toByteArray(), candidate.toByteArray())
        if (valid && salt == null) setAppPin(pin)
        return valid
    }

    private fun legacyPinHash(pin: String): String = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun pinHash(pin: String, salt: String): String = MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

    fun loadDraft(userId: String, friendId: String): String =
        prefs.getString(draftKey(userId, friendId), "") ?: ""

    fun saveDraft(userId: String, friendId: String, draft: String) {
        prefs.edit().putString(draftKey(userId, friendId), draft).apply()
    }

    fun queueTextMessage(userId: String, localId: String, friendId: String, text: String, replyToId: String?) {
        val queue = runCatching { JSONArray(prefs.getString(offlineQueueKey(userId), "[]")) }.getOrElse { JSONArray() }
        queue.put(JSONObject().apply {
            put("localId", localId); put("friendId", friendId); put("text", text); put("kind", "TEXT")
            if (replyToId != null) put("replyToId", replyToId)
        })
        prefs.edit().putString(offlineQueueKey(userId), queue.toString()).apply()
    }

    fun queueMediaMessage(userId: String, localId: String, friendId: String, type: MessageType, uri: String, fileName: String, sizeBytes: Long) {
        val queue = runCatching { JSONArray(prefs.getString(offlineQueueKey(userId), "[]")) }.getOrElse { JSONArray() }
        queue.put(JSONObject().put("localId", localId).put("friendId", friendId).put("kind", "MEDIA").put("type", type.name).put("uri", uri).put("fileName", fileName).put("sizeBytes", sizeBytes))
        prefs.edit().putString(offlineQueueKey(userId), queue.toString()).apply()
    }

    fun queuedMessages(userId: String): List<JSONObject> {
        val queue = runCatching { JSONArray(prefs.getString(offlineQueueKey(userId), "[]")) }.getOrElse { JSONArray() }
        return (0 until queue.length()).mapNotNull { queue.optJSONObject(it) }
    }

    fun removeQueuedTextMessage(userId: String, localId: String) {
        val remaining = queuedMessages(userId).filterNot { it.optString("localId") == localId }
        val queue = JSONArray().apply { remaining.forEach(::put) }
        prefs.edit().putString(offlineQueueKey(userId), queue.toString()).apply()
    }

    fun loadUploadSession(key: String): String? = prefs.getString("upload_$key", null)
    fun saveUploadSession(key: String, fileId: String) { prefs.edit().putString("upload_$key", fileId).apply() }
    fun clearUploadSession(key: String) { prefs.edit().remove("upload_$key").apply() }

    private fun sanitizeSoundUri(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty() || s == "default") return "default"
        if (s.startsWith("content://settings/system/notification_s") && s.length < 44) return "default"
        if (s.startsWith("content://settings/system/ringtone") && s.length < 34) return "default"
        return s
    }

    fun saveChatNotificationPreferences(userId: String, friendId: String, muted: Boolean, hidePreview: Boolean, sound: String = "default") {
        prefs.edit().putBoolean("chat_muted_${userId}_$friendId", muted).putBoolean("chat_hide_preview_${userId}_$friendId", hidePreview).putString("chat_sound_${userId}_$friendId", sanitizeSoundUri(sound)).apply()
    }

    fun isChatMuted(friendId: String): Boolean {
        val userId = getSavedUserId() ?: return false
        return prefs.getBoolean("chat_muted_${userId}_$friendId", false)
    }

    fun shouldHideChatPreview(friendId: String): Boolean {
        val userId = getSavedUserId() ?: return false
        return prefs.getBoolean("chat_hide_preview_${userId}_$friendId", false)
    }

    fun getChatNotificationSound(friendId: String): String {
        val userId = getSavedUserId() ?: return "default"
        return sanitizeSoundUri(prefs.getString("chat_sound_${userId}_$friendId", "default"))
    }

    fun loadCachedMessages(userId: String, friendId: String): List<ChatMessage> {
        val raw = prefs.getString(chatCacheKey(userId, friendId), null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val type = runCatching { MessageType.valueOf(o.optString("type", "TEXT")) }
                    .getOrDefault(MessageType.TEXT)
                add(ChatMessage(
                    id = o.optString("id"), fromUserId = o.optString("from"), toUserId = o.optString("to"),
                    type = type, content = o.optString("content"),
                    fileId = o.optString("fileId").takeIf { it.isNotEmpty() },
                    fileName = o.optString("fileName").takeIf { it.isNotEmpty() },
                    fileSizeBytes = o.optLong("fileSize"), mimeType = o.optString("mimeType").takeIf { it.isNotEmpty() },
                    timestamp = o.optLong("timestamp"), status = o.optString("status", "SENT"),
                    replyToMessageId = o.optString("replyToId").takeIf { it.isNotEmpty() },
                    editedAt = if (o.isNull("editedAt")) null else o.optLong("editedAt"),
                    isDeleted = o.optBoolean("deleted", false), isPinned = o.optBoolean("pinned"),
                    reactions = o.optJSONArray("reactions")?.let { arr ->
                        (0 until arr.length()).mapNotNull { idx ->
                            val obj = arr.optJSONObject(idx)
                            if (obj != null) {
                                val emoji = obj.optString("emoji")
                                if (emoji.isNotBlank()) MessageReaction(obj.optString("userId"), emoji) else null
                            } else {
                                arr.optString(idx).takeIf { it.isNotBlank() }?.let { MessageReaction("", it) }
                            }
                        }
                    } ?: emptyList()
                ))
            }
        }
    }

    fun saveCachedMessages(userId: String, friendId: String, messages: List<ChatMessage>) {
        val array = JSONArray()
        messages.takeLast(100).forEach { m ->
            array.put(JSONObject().apply {
                put("id", m.id); put("from", m.fromUserId); put("to", m.toUserId); put("type", m.type.name)
                put("content", m.content); put("fileId", m.fileId); put("fileName", m.fileName)
                put("fileSize", m.fileSizeBytes); put("mimeType", m.mimeType); put("timestamp", m.timestamp)
                put("status", m.status); put("replyToId", m.replyToMessageId); put("editedAt", m.editedAt); put("deleted", m.isDeleted)
                put("pinned", m.isPinned)
                put("reactions", JSONArray().apply {
                    m.reactions.forEach { r -> put(JSONObject().put("userId", r.userId).put("emoji", r.emoji)) }
                })
            })
        }
        prefs.edit().putString(chatCacheKey(userId, friendId), array.toString()).apply()
    }

    fun clearCachedMessages(userId: String, friendId: String) {
        prefs.edit().remove(chatCacheKey(userId, friendId)).apply()
    }

    fun getLastNotificationMessageTime(userId: String, friendId: String): Long =
        prefs.getLong(lastNotificationMessageKey(userId, friendId), 0L)

    fun saveLastNotificationMessageTime(userId: String, friendId: String, timestamp: Long) {
        prefs.edit().putLong(lastNotificationMessageKey(userId, friendId), timestamp).apply()
    }

    fun clearAuthToken() {
        prefs.edit()
            .remove(KEY_AUTH_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_NAME)
            .apply()
    }

    fun getLockedChatKeys(): Set<String> = prefs.getStringSet(KEY_LOCKED_CHATS, emptySet())?.toSet() ?: emptySet()

    fun isChatLocked(chatKey: String): Boolean = chatKey in getLockedChatKeys()

    fun toggleChatLocked(chatKey: String): Boolean {
        val next = getLockedChatKeys().toMutableSet()
        val nowLocked = if (chatKey in next) { next.remove(chatKey); false } else { next.add(chatKey); true }
        prefs.edit().putStringSet(KEY_LOCKED_CHATS, next).apply()
        return nowLocked
    }

    fun hasChatLockPin(): Boolean =
        !prefs.getString(KEY_CHAT_LOCK_PIN_HASH, null).isNullOrBlank() ||
            !prefs.getString(KEY_CHAT_LOCK_PIN, null).isNullOrBlank()

    fun setChatLockPin(pin: String) {
        val clean = pin.trim()
        val editor = prefs.edit().remove(KEY_CHAT_LOCK_PIN)
        if (clean.isBlank()) {
            editor.remove(KEY_CHAT_LOCK_PIN_HASH).remove(KEY_CHAT_LOCK_PIN_SALT)
        } else {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            editor.putString(KEY_CHAT_LOCK_PIN_SALT, salt).putString(KEY_CHAT_LOCK_PIN_HASH, pinHash(clean, salt))
        }
        editor.apply()
    }

    fun verifyChatLockPin(pin: String): Boolean {
        val clean = pin.trim()
        val storedHash = prefs.getString(KEY_CHAT_LOCK_PIN_HASH, null)
        val salt = prefs.getString(KEY_CHAT_LOCK_PIN_SALT, null)
        if (!storedHash.isNullOrBlank() && !salt.isNullOrBlank()) {
            val candidate = pinHash(clean, salt)
            return MessageDigest.isEqual(storedHash.toByteArray(), candidate.toByteArray())
        }
        val legacyPlain = prefs.getString(KEY_CHAT_LOCK_PIN, null) ?: return false
        val valid = MessageDigest.isEqual(legacyPlain.toByteArray(), clean.toByteArray())
        if (valid) setChatLockPin(clean)
        return valid
    }

    fun saveFriendAvatarFileId(friendId: String, avatarFileId: String?) {
        if (friendId.isBlank()) return
        val key = friendAvatarKey(friendId)
        val clean = avatarFileId?.takeIf { it.isNotBlank() && it != "null" }
        val editor = prefs.edit()
        if (clean == null) editor.remove(key) else editor.putString(key, clean)
        editor.apply()
    }

    fun getFriendAvatarFileId(friendId: String): String? {
        if (friendId.isBlank()) return null
        return prefs.getString(friendAvatarKey(friendId), null)?.takeIf { it.isNotBlank() && it != "null" }
    }

    fun getDismissedUpdateVersion(): Int = prefs.getInt(KEY_DISMISSED_UPDATE_VERSION, 0)

    fun setDismissedUpdateVersion(versionCode: Int) {
        prefs.edit().putInt(KEY_DISMISSED_UPDATE_VERSION, versionCode).apply()
    }

    companion object {
        const val DEFAULT_SERVER_URL = "https://zager-server.24hpage.workers.dev"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_ACCENT = "accent_key"
        private const val KEY_NOTIFICATIONS = "notifications_enabled"
        private const val KEY_KEEP_BG_SERVICE = "keep_bg_service"
        private const val KEY_LOCKED_CHATS_SYNCED_V145 = "locked_chats_synced_v145"
        private const val KEY_AUTH_TOKEN = "auth_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_NAME = "user_display_name"
        private const val KEY_PUSH_TOKEN = "fcm_push_token"
        private const val KEY_DEVICE_PUSH_ID = "device_push_id"
        private const val KEY_APP_PIN_HASH = "app_pin_sha256"
        private const val KEY_APP_PIN_SALT = "app_pin_salt"
        private const val KEY_LOCKED_CHATS = "locked_chat_keys"
        private const val KEY_CHAT_LOCK_PIN = "chat_lock_pin"
        private const val KEY_CHAT_LOCK_PIN_HASH = "chat_lock_pin_sha256"
        private const val KEY_CHAT_LOCK_PIN_SALT = "chat_lock_pin_salt"
        private const val KEY_DISMISSED_UPDATE_VERSION = "dismissed_update_version"

        private fun lastNotificationMessageKey(userId: String, friendId: String) =
            "last_notification_message_${userId}_$friendId"
        private fun draftKey(userId: String, friendId: String) = "draft_${userId}_$friendId"
        private fun offlineQueueKey(userId: String) = "offline_queue_$userId"
        private fun chatCacheKey(userId: String, friendId: String) = "chat_cache_${userId}_$friendId"
        private fun friendAvatarKey(friendId: String) = "friend_avatar_$friendId"
    }
}
