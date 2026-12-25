package com.zager.app.data

import android.content.Context
import android.net.Uri
import android.os.Build
import com.zager.app.util.FileUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

sealed interface RealtimeEvent {
    data class NewMessage(val message: ChatMessage, val senderName: String, val senderAvatarFileId: String? = null) : RealtimeEvent
    data class FriendAdded(val friend: Friend) : RealtimeEvent
    data class FriendRemoved(val friendId: String) : RealtimeEvent
    data class FriendRequestReceived(val requestId: String, val fromUserId: String, val fromName: String) : RealtimeEvent
    data class NotificationNew(val notification: NotificationItem) : RealtimeEvent
    data class Presence(val userId: String, val isOnline: Boolean, val lastSeenAt: Long? = null) : RealtimeEvent
    data class Typing(val userId: String, val isTyping: Boolean, val mode: String = "typing") : RealtimeEvent
    data class PostActivity(val kind: String, val postId: String, val fromUserId: String, val fromName: String, val fromAvatarFileId: String?, val preview: String) : RealtimeEvent
    data object StoryUpdated : RealtimeEvent
    data object FeedUpdated : RealtimeEvent
    data class MessageStatus(val messageId: String, val status: String) : RealtimeEvent
    data class MessageMutation(val messageId: String, val event: String, val content: String) : RealtimeEvent
    data class MessageReactionEvent(val messageId: String, val userId: String, val emoji: String) : RealtimeEvent
    data class MessagePinChanged(val messageId: String, val pinned: Boolean) : RealtimeEvent
    data class GroupMessage(val message: GroupChatMessage, val senderName: String) : RealtimeEvent
    data class GroupMessageMutation(val groupId: String, val messageId: String, val action: String, val content: String) : RealtimeEvent
    data class GroupMessageReactionEvent(val groupId: String, val messageId: String, val userId: String, val emoji: String) : RealtimeEvent
    data class GroupMessagePinChanged(val groupId: String, val messageId: String, val pinned: Boolean) : RealtimeEvent
    data class ChatNicknameUpdated(val friendId: String, val targetUserId: String, val nickname: String) : RealtimeEvent
    data class UserUpdated(val user: UserAccount) : RealtimeEvent
    data object GroupsChanged : RealtimeEvent
    data class CallInvite(val offer: IncomingCallOffer) : RealtimeEvent
    data class CallAccept(val callId: String, val fromUserId: String) : RealtimeEvent
    data class CallReject(val callId: String, val fromUserId: String) : RealtimeEvent
    data class CallEnd(val callId: String, val fromUserId: String) : RealtimeEvent
    data class WebRtcSignal(val callId: String, val fromUserId: String, val signalJson: String) : RealtimeEvent
    data class P2PFileOffer(val offer: IncomingP2PFileOffer) : RealtimeEvent
    data class P2PFileAccept(val transferId: String, val fromUserId: String) : RealtimeEvent
    data class P2PFileReject(val transferId: String, val fromUserId: String) : RealtimeEvent
    data class P2PFileSignal(val transferId: String, val fromUserId: String, val signalJson: String) : RealtimeEvent
    data class ServerConfigUpdated(val config: ServerAppConfig) : RealtimeEvent
    data class SystemBroadcastEvent(val broadcast: SystemBroadcast) : RealtimeEvent
    data object SystemBroadcastCleared : RealtimeEvent
    data object NoteUpdated : RealtimeEvent
    data class GroupPollUpdated(val groupId: String) : RealtimeEvent
    data class GroupReadUpdated(val groupId: String) : RealtimeEvent
    data class ListenTogether(
        val fromUserId: String,
        val fromDisplayName: String,
        val action: String,
        val title: String = "",
        val artist: String = "",
        val previewUrl: String = "",
        val artworkUrl: String = "",
        val positionMs: Long = 0L,
        val sentAt: Long = System.currentTimeMillis(),
        val roomKey: String = "",
        val groupId: String? = null,
        val emoji: String = "",
        val room: ListenTogetherState? = null
    ) : RealtimeEvent
    data class ActivityEvent(
        val roomKey: String,
        val groupId: String?,
        val activity: String,
        val action: String,
        val fromUserId: String,
        val fromDisplayName: String,
        val stateJson: String? = null,
        val strokesJson: String? = null,
        val emoji: String? = null,
        val error: String? = null,
        val sentAt: Long = 0L
    ) : RealtimeEvent
}

data class UploadedFileResult(
    val fileId: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long
)

class ZagerApiClient {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val binMediaType = "application/octet-stream".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private var webSocket: WebSocket? = null

    private val _wsConnected = MutableStateFlow(false)
    val wsConnected: StateFlow<Boolean> = _wsConnected.asStateFlow()

    private val _events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<RealtimeEvent> = _events.asSharedFlow()

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isEmpty()) error("Vui lòng nhập địa chỉ Server Cloudflare")
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    suspend fun registerPushToken(baseUrl: String, authToken: String, pushToken: String) = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("token", pushToken).toString()
            val request = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/push/register")
                .header("Authorization", "Bearer $authToken")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("Không thể đăng ký thông báo đẩy")
            }
        }
    }

    fun fileUrl(baseUrl: String, fileId: String, token: String? = null): String {
        val base = "${normalizeBaseUrl(baseUrl)}/api/files/$fileId"
        return if (token.isNullOrBlank()) base else "$base?token=${URLEncoder.encode(token, "UTF-8")}"
    }

    suspend fun checkHealth(baseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/health")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Máy chủ phản hồi lỗi HTTP ${resp.code}")
                val json = JSONObject(body)
                val users = json.optInt("usersCount", 0)
                val online = json.optInt("onlineCount", 0)
                "Cloudflare Edge OK ($users tài khoản, $online đang trực tuyến)"
            }
        }
    }

    suspend fun register(
        baseUrl: String,
        username: String,
        displayName: String,
        password: String,
        bio: String,
        avatarColor: Long
    ): Result<Pair<String, UserAccount>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("username", username)
                put("displayName", displayName)
                put("password", password)
                put("bio", bio)
                put("avatarColor", avatarColor)
                put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            }.toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/register")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) {
                    error(json.optString("error", "Đăng ký thất bại (HTTP ${resp.code})"))
                }
                val token = json.getString("token")
                val user = parseUser(json.getJSONObject("user"))
                token to user
            }
        }
    }

    suspend fun login(
        baseUrl: String,
        username: String,
        password: String
    ): Result<Pair<String, UserAccount>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("username", username)
                put("password", password)
                put("deviceName", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            }.toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/login")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) {
                    error(json.optString("error", "Đăng nhập thất bại (HTTP ${resp.code})"))
                }
                val token = json.getString("token")
                val user = parseUser(json.getJSONObject("user"))
                token to user
            }
        }
    }

    suspend fun getMe(baseUrl: String, token: String): Result<UserAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/me")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Phiên đăng nhập đã hết hạn")
                parseUser(JSONObject(text).getJSONObject("user"))
            }
        }
    }

    suspend fun getFriends(baseUrl: String, token: String): Result<List<Friend>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/friends")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Không thể tải danh sách bạn bè")
                val arr = JSONObject(text).getJSONArray("friends")
                buildList {
                    for (i in 0 until arr.length()) add(parseFriend(arr.getJSONObject(i)))
                }
            }
        }
    }

    suspend fun getCallHistory(baseUrl: String, token: String): Result<List<CallHistoryItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/calls").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không tải được lịch sử gọi"))
                val arr = body.getJSONArray("calls")
                buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.getJSONObject(i)
                        add(CallHistoryItem(c.optString("id"), c.optString("peerId"), c.optString("peerUsername"), c.optString("peerName"), c.optBoolean("isVideo"), c.optString("direction"), c.optString("outcome"), c.optLong("durationSeconds"), c.optLong("startedAt"), c.optLong("endedAt")))
                    }
                }
            }
        }
    }

    suspend fun getDevices(baseUrl: String, token: String): Result<List<DeviceSession>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/devices").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không tải được thiết bị"))
                val arr = body.getJSONArray("devices")
                buildList { for (i in 0 until arr.length()) { val d = arr.getJSONObject(i); add(DeviceSession(d.optString("id"), d.optString("deviceName"), d.optLong("createdAt"), d.optLong("lastSeen"), d.optBoolean("current"))) } }
            }
        }
    }

    suspend fun revokeDevice(baseUrl: String, token: String, deviceId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/devices/$deviceId/revoke").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không thể đăng xuất thiết bị"))
                body.optBoolean("revokedCurrentDevice")
            }
        }
    }

    suspend fun getStoredFiles(baseUrl: String, token: String): Result<List<StoredFileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/files").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không tải được danh sách tệp"))
                val arr = body.getJSONArray("files")
                buildList { for (i in 0 until arr.length()) { val f = arr.getJSONObject(i); add(StoredFileItem(f.optString("id"), f.optString("fileName"), f.optString("mimeType"), f.optLong("sizeBytes"), f.optLong("createdAt"))) } }
            }
        }
    }

    suspend fun deleteStoredFile(baseUrl: String, token: String, fileId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("fileId", fileId).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/files/delete").header("Authorization", "Bearer $token").post(payload.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể xóa tệp") }
        }
    }

    suspend fun saveCallHistory(baseUrl: String, token: String, callId: String, peerId: String, isVideo: Boolean, direction: String, outcome: String, durationSeconds: Long, startedAt: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("callId", callId).put("peerId", peerId).put("isVideo", isVideo).put("direction", direction).put("outcome", outcome).put("durationSeconds", durationSeconds).put("startedAt", startedAt).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/calls").header("Authorization", "Bearer $token").post(payload.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không lưu được lịch sử gọi") }
        }
    }

    suspend fun getGroups(baseUrl: String, token: String): Result<List<GroupInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                val body = JSONObject(resp.body?.string().orEmpty())
                if (!resp.isSuccessful) error(body.optString("error", "Không thể tải nhóm"))
                val arr = body.getJSONArray("groups")
                buildList { for (i in 0 until arr.length()) add(parseGroup(arr.getJSONObject(i))) }
            }
        }
    }

    suspend fun createGroup(baseUrl: String, token: String, name: String, memberIds: List<String>): Result<GroupInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("name", name).put("memberIds", org.json.JSONArray(memberIds)).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                val response = JSONObject(resp.body?.string().orEmpty())
                if (!resp.isSuccessful) error(response.optString("error", "Không thể tạo nhóm"))
                parseGroup(response.getJSONObject("group"))
            }
        }
    }

    suspend fun updateMyAvatar(baseUrl: String, token: String, avatarFileId: String?): Result<UserAccount> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("avatarFileId", avatarFileId ?: JSONObject.NULL).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/me").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!resp.isSuccessful) error(json.optString("error", "Không thể cập nhật ảnh đại diện"))
                parseUser(json.getJSONObject("user"))
            }
        }
    }

    suspend fun clearChatHistory(baseUrl: String, token: String, kind: String, targetId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("kind", kind).put("targetId", targetId).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/chats/clear").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error(JSONObject(resp.body?.string().orEmpty()).optString("error", "Không thể xóa tin nhắn"))
            }
            Unit
        }
    }

    suspend fun updateGroupSettings(
        baseUrl: String,
        token: String,
        groupId: String,
        name: String? = null,
        avatarFileId: String? = null,
        updateAvatar: Boolean = false,
        allowMemberInfoEdit: Boolean? = null,
        infoEditUserIds: List<String>? = null
    ): Result<GroupInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                if (name != null) put("name", name)
                if (updateAvatar) put("avatarFileId", avatarFileId ?: JSONObject.NULL)
                if (allowMemberInfoEdit != null) put("allowMemberInfoEdit", allowMemberInfoEdit)
                if (infoEditUserIds != null) put("infoEditUserIds", org.json.JSONArray(infoEditUserIds))
            }.toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/settings").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!resp.isSuccessful) error(json.optString("error", "Không thể cập nhật nhóm"))
                parseGroup(json.getJSONObject("group"))
            }
        }
    }

    suspend fun updateGroupPreferences(
        baseUrl: String,
        token: String,
        groupId: String,
        muted: Boolean? = null,
        pinned: Boolean? = null,
        wallpaper: String? = null,
        accentColor: Long? = null,
        updateAccent: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                if (muted != null) put("muted", muted)
                if (pinned != null) put("pinned", pinned)
                if (wallpaper != null) put("wallpaper", wallpaper)
                if (updateAccent) put("accentColor", accentColor ?: JSONObject.NULL)
            }.toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/preferences").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error(JSONObject(resp.body?.string().orEmpty()).optString("error", "Không thể lưu tùy chọn nhóm"))
            }
            Unit
        }
    }

    suspend fun leaveGroup(baseUrl: String, token: String, groupId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/leave").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error(JSONObject(resp.body?.string().orEmpty()).optString("error", "Không thể rời nhóm"))
            }
            Unit
        }
    }

    suspend fun setGroupMember(baseUrl: String, token: String, groupId: String, userId: String, action: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("userId", userId).put("action", action).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/members").header("Authorization", "Bearer $token").post(payload.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { response -> if (!response.isSuccessful) error(JSONObject(response.body?.string().orEmpty()).optString("error", "Không thể cập nhật thành viên")) }
        }
    }

    suspend fun getGroupMessages(baseUrl: String, token: String, groupId: String, before: Long? = null): Result<List<GroupChatMessage>> = withContext(Dispatchers.IO) {
        runCatching {
            val cursor = before?.let { "&before=$it" }.orEmpty()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/messages?limit=50$cursor").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không thể tải tin nhóm"))
                val arr = body.getJSONArray("messages")
                buildList { for (i in 0 until arr.length()) add(parseGroupMessage(arr.getJSONObject(i), "")) }
            }
        }
    }

    suspend fun sendGroupMessage(
        baseUrl: String,
        token: String,
        groupId: String,
        content: String,
        type: MessageType = MessageType.TEXT,
        fileId: String? = null,
        fileName: String? = null,
        fileSizeBytes: Long = 0L,
        mimeType: String? = null,
        replyToId: String? = null
    ): Result<GroupChatMessage> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("type", type.name)
                put("content", content)
                if (fileId != null) put("fileId", fileId)
                if (fileName != null) put("fileName", fileName)
                put("fileSizeBytes", fileSizeBytes)
                if (mimeType != null) put("mimeType", mimeType)
                if (replyToId != null) put("replyToMessageId", replyToId)
            }.toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/messages").header("Authorization", "Bearer $token").post(payload.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không thể gửi tin nhóm"))
                parseGroupMessage(body.getJSONObject("message"), "Tôi")
            }
        }
    }

    suspend fun mutateGroupMessage(baseUrl: String, token: String, groupId: String, messageId: String, action: String, payload: JSONObject = JSONObject()): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/messages/$messageId/$action")
                .header("Authorization", "Bearer $token").post(payload.toString().toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use {
                if (!it.isSuccessful) error(JSONObject(it.body?.string().orEmpty()).optString("error", "Không thể cập nhật tin nhóm"))
            }
            Unit
        }
    }

    private fun parseGroup(o: JSONObject): GroupInfo {
        val members = o.optJSONArray("members") ?: org.json.JSONArray()
        val allowed = o.optJSONArray("infoEditUserIds") ?: org.json.JSONArray()
        return GroupInfo(
            id = o.getString("id"),
            name = o.optString("name"),
            ownerId = o.optString("ownerId"),
            createdAt = o.optLong("createdAt"),
            members = buildList {
                for (i in 0 until members.length()) {
                    val member = members.optJSONObject(i) ?: continue
                    add(
                        GroupMember(
                            id = member.optString("id"),
                            username = member.optString("username"),
                            displayName = member.optString("displayName"),
                            role = member.optString("role", "MEMBER"),
                            avatarFileId = member.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
            },
            avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
            allowMemberInfoEdit = o.optBoolean("allowMemberInfoEdit", true),
            infoEditUserIds = (0 until allowed.length()).mapNotNull { allowed.optString(it).takeIf(String::isNotBlank) },
            lastMessage = o.optString("lastMessage", ""),
            lastMessageTime = o.optLong("lastMessageTime", o.optLong("createdAt")),
            lastMessageType = runCatching { MessageType.valueOf(o.optString("lastMessageType", "TEXT")) }.getOrDefault(MessageType.TEXT),
            pinned = o.optBoolean("pinned", false),
            muted = o.optBoolean("muted", false),
            wallpaper = o.optString("wallpaper", ""),
            accentColor = if (o.isNull("accentColor")) null else o.optLong("accentColor")
        )
    }

    fun parseGroupMessage(o: JSONObject, fallbackSenderName: String): GroupChatMessage {
        val reactions = o.optJSONArray("reactions") ?: org.json.JSONArray()
        return GroupChatMessage(
            id = o.optString("id"),
            groupId = o.optString("groupId"),
            fromUserId = o.optString("fromUserId"),
            senderName = o.optString("senderName").takeIf { it.isNotBlank() } ?: fallbackSenderName,
            type = runCatching { MessageType.valueOf(o.optString("type", "TEXT")) }.getOrDefault(MessageType.TEXT),
            content = o.optString("content"),
            fileId = o.optString("fileId").takeIf { it.isNotBlank() && it != "null" },
            fileName = o.optString("fileName").takeIf { it.isNotBlank() && it != "null" },
            fileSizeBytes = o.optLong("fileSizeBytes"),
            mimeType = o.optString("mimeType").takeIf { it.isNotBlank() && it != "null" },
            timestamp = o.optLong("timestamp"),
            replyToMessageId = o.optString("replyToMessageId").takeIf { it.isNotBlank() && it != "null" },
            editedAt = if (o.isNull("editedAt")) null else o.optLong("editedAt"),
            isDeleted = o.optBoolean("isDeleted", false),
            reactions = (0 until reactions.length()).mapNotNull { idx ->
                val ro = reactions.optJSONObject(idx) ?: return@mapNotNull null
                val emoji = ro.optString("emoji")
                if (emoji.isBlank()) null else MessageReaction(ro.optString("userId"), emoji)
            },
            isPinned = o.optBoolean("isPinned", false),
            senderAvatarFileId = o.optString("senderAvatarFileId").takeIf { it.isNotBlank() && it != "null" }
        )
    }

    suspend fun searchUsers(
        baseUrl: String,
        token: String,
        query: String
    ): Result<List<SearchUserResult>> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/users/search?q=$encoded")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Không thể tìm người dùng")
                val arr = JSONObject(text).getJSONArray("users")
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(
                            SearchUserResult(
                                id = o.getString("id"),
                                username = o.getString("username"),
                                displayName = o.getString("displayName"),
                                bio = o.optString("bio", ""),
                                avatarColor = o.optLong("avatarColor", 0xFF22D3EE),
                                isOnline = o.optBoolean("isOnline", false),
                                isFriend = o.optBoolean("isFriend", false),
                                avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" }
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun getChatPreferences(baseUrl: String, token: String, friendId: String): Result<ChatPreferences> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/chat-preferences/$friendId").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val json = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(json.optString("error", "Không tải được tùy chọn chat"))
                ChatPreferences(
                    muted = json.optBoolean("muted"),
                    pinned = json.optBoolean("pinned"),
                    unread = json.optBoolean("unread"),
                    nickname = json.optString("nickname"),
                    myNickname = json.optString("myNickname"),
                    wallpaper = json.optString("wallpaper"),
                    accentColor = if (json.isNull("accentColor")) null else json.optLong("accentColor"),
                    notificationSound = json.optString("notificationSound", "default"),
                    hidePreview = json.optBoolean("hidePreview")
                )
            }
        }
    }

    suspend fun updateChatPreferences(baseUrl: String, token: String, friendId: String, preferences: ChatPreferences): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("muted", preferences.muted); put("pinned", preferences.pinned); put("unread", preferences.unread)
                put("nickname", preferences.nickname); put("myNickname", preferences.myNickname)
                put("wallpaper", preferences.wallpaper); put("accentColor", preferences.accentColor)
                put("notificationSound", preferences.notificationSound); put("hidePreview", preferences.hidePreview)
            }.toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/chat-preferences/$friendId").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { response -> if (!response.isSuccessful) error("Không lưu được tùy chọn chat") }
        }
    }

    suspend fun setBlocked(baseUrl: String, token: String, userId: String, blocked: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("blocked", blocked).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/users/block/$userId").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể cập nhật danh sách chặn") }
        }
    }

    suspend fun getBlockedUsers(baseUrl: String, token: String): Result<List<BlockedUser>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/users/blocked").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không tải được danh sách chặn"))
                val arr = body.getJSONArray("users")
                buildList { for (i in 0 until arr.length()) { val u = arr.getJSONObject(i); add(BlockedUser(u.optString("id"), u.optString("username"), u.optString("displayName"))) } }
            }
        }
    }

    suspend fun updatePrivacy(baseUrl: String, token: String, searchable: Boolean, allowFriendAdd: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("searchable", searchable).put("allowFriendAdd", allowFriendAdd).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/privacy").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể lưu cài đặt riêng tư") }
        }
    }

    suspend fun getPrivacy(baseUrl: String, token: String): Result<PrivacySettings> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/privacy").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không thể tải quyền riêng tư"))
                PrivacySettings(body.optBoolean("searchable", true), body.optBoolean("allowFriendAdd", true))
            }
        }
    }

    suspend fun exportBackup(baseUrl: String, token: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/backup").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) error("Không thể tạo bản sao lưu")
                body
            }
        }
    }

    suspend fun importBackup(baseUrl: String, token: String, json: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/backup").header("Authorization", "Bearer $token").post(json.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không thể khôi phục bản sao lưu"))
                body.optInt("importedMessages") + body.optInt("importedGroupMessages")
            }
        }
    }

    suspend fun searchMessages(baseUrl: String, token: String, query: String): Result<List<ChatMessage>> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/messages/search?q=$encoded").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { response ->
                val body = JSONObject(response.body?.string().orEmpty())
                if (!response.isSuccessful) error(body.optString("error", "Không thể tìm tin nhắn"))
                val arr = body.getJSONArray("messages")
                buildList { for (i in 0 until arr.length()) add(parseMessage(arr.getJSONObject(i))) }
            }
        }
    }

    suspend fun addFriend(
        baseUrl: String,
        token: String,
        username: String
    ): Result<AddFriendResult> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().put("username", username).toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/friends/add")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Không thể kết bạn"))
                val friendObj = json.optJSONObject("friend")
                val status = json.optString("status", if (friendObj != null) "FRIENDS" else "PENDING")
                AddFriendResult(
                    status = status,
                    friend = friendObj?.let { parseFriend(it) },
                    requestId = json.optString("requestId").takeIf { it.isNotBlank() && it != "null" },
                    message = json.optString("message", if (status == "PENDING") "Đã gửi lời mời kết bạn, đang chờ đồng ý" else "Đã trở thành bạn bè!")
                )
            }
        }
    }

    suspend fun getFriendRequests(
        baseUrl: String,
        token: String
    ): Result<Pair<List<FriendRequestItem>, List<FriendRequestItem>>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/friends/requests")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Không tải được lời mời kết bạn"))
                fun parseList(key: String, dir: String): List<FriendRequestItem> {
                    val arr = json.optJSONArray(key) ?: return emptyList()
                    return buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            add(
                                FriendRequestItem(
                                    id = o.optString("id"),
                                    userId = o.optString("userId"),
                                    username = o.optString("username"),
                                    displayName = o.optString("displayName"),
                                    avatarColor = o.optLong("avatarColor", 0xFF22D3EE),
                                    avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                    direction = o.optString("direction", dir),
                                    status = o.optString("status", "PENDING"),
                                    createdAt = o.optLong("createdAt")
                                )
                            )
                        }
                    }
                }
                parseList("incoming", "INCOMING") to parseList("outgoing", "OUTGOING")
            }
        }
    }

    suspend fun respondFriendRequest(
        baseUrl: String,
        token: String,
        requestId: String,
        accept: Boolean
    ): Result<Friend?> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("action", if (accept) "accept" else "decline").toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/friends/requests/$requestId/respond")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Không thể xử lý lời mời"))
                json.optJSONObject("friend")?.let { parseFriend(it) }
            }
        }
    }

    suspend fun cancelFriendRequest(
        baseUrl: String,
        token: String,
        requestId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/friends/requests/$requestId/cancel")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không thể hủy lời mời")
            }
        }
    }

    suspend fun unfriend(
        baseUrl: String,
        token: String,
        friendId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("friendId", friendId).toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/friends/unfriend")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Không thể hủy kết bạn"))
            }
        }
    }

    private fun parseNotification(o: JSONObject): NotificationItem = NotificationItem(
        id = o.optString("id"),
        type = o.optString("type"),
        targetId = o.optString("targetId").takeIf { it.isNotBlank() && it != "null" },
        body = o.optString("body"),
        isRead = o.optBoolean("isRead", false),
        createdAt = o.optLong("createdAt"),
        actorId = o.optString("actorId"),
        actorUsername = o.optString("actorUsername"),
        actorName = o.optString("actorName", "Người dùng"),
        actorAvatarColor = o.optLong("actorAvatarColor", 0xFF22D3EE),
        actorAvatarFileId = o.optString("actorAvatarFileId").takeIf { it.isNotBlank() && it != "null" },
        requestStatus = o.optString("requestStatus").takeIf { it.isNotBlank() && it != "null" }
    )

    suspend fun getNotifications(
        baseUrl: String,
        token: String,
        limit: Int = 60
    ): Result<Pair<List<NotificationItem>, Int>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/notifications?limit=$limit")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Không tải được thông báo"))
                val arr = json.optJSONArray("notifications") ?: org.json.JSONArray()
                val items = buildList {
                    for (i in 0 until arr.length()) add(parseNotification(arr.getJSONObject(i)))
                }
                items to json.optInt("unreadCount", items.count { !it.isRead })
            }
        }
    }

    suspend fun markNotificationsRead(
        baseUrl: String,
        token: String,
        ids: List<String> = emptyList()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("ids", org.json.JSONArray(ids)).toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/notifications/read")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { }
        }
    }

    suspend fun deleteNotification(
        baseUrl: String,
        token: String,
        id: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/notifications/$id/delete")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { }
        }
    }

    suspend fun getMessages(
        baseUrl: String,
        token: String,
        friendId: String,
        before: Long? = null,
        limit: Int = 50
    ): Result<List<ChatMessage>> = withContext(Dispatchers.IO) {
        runCatching {
            val cursor = before?.let { "&before=$it" }.orEmpty()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/messages/$friendId?limit=$limit$cursor")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Không thể tải tin nhắn")
                val arr = JSONObject(text).getJSONArray("messages")
                buildList {
                    for (i in 0 until arr.length()) add(parseMessage(arr.getJSONObject(i)))
                }
            }
        }
    }

    suspend fun sendMessage(
        baseUrl: String,
        token: String,
        toUserId: String,
        type: MessageType,
        content: String,
        fileId: String? = null,
        fileName: String? = null,
        fileSizeBytes: Long = 0L,
        mimeType: String? = null,
        replyToMessageId: String? = null,
        thumbFileId: String? = null
    ): Result<ChatMessage> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("toUserId", toUserId)
                put("type", type.name)
                put("content", content)
                if (fileId != null) put("fileId", fileId)
                if (thumbFileId != null) put("thumbFileId", thumbFileId)
                if (fileName != null) put("fileName", fileName)
                put("fileSizeBytes", fileSizeBytes)
                if (mimeType != null) put("mimeType", mimeType)
                if (replyToMessageId != null) put("replyToMessageId", replyToMessageId)
            }.toString()

            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/messages")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Không thể gửi tin nhắn"))
                parseMessage(json.getJSONObject("message"))
            }
        }
    }

    /**
     * Chunked upload (512KB/chunk) into Cloudflare Durable Object SQLite so offline friends can receive media/files.
     */
    suspend fun uploadFileChunked(
        context: Context,
        baseUrl: String,
        token: String,
        uri: Uri,
        onProgress: (Float) -> Unit
    ): Result<UploadedFileResult> = withContext(Dispatchers.IO) {
        runCatching {
            val base = normalizeBaseUrl(baseUrl)
            val meta = FileUtils.inspectUri(context, uri)
            val preferences = ZagerPreferences(context)
            val sessionKey = uri.toString().hashCode().toUInt().toString(16)
            var fileId = preferences.loadUploadSession(sessionKey)
            var uploadedChunks = emptySet<Int>()
            if (fileId != null) {
                val statusReq = Request.Builder().url("$base/api/files/status?fileId=$fileId").header("Authorization", "Bearer $token").get().build()
                val status = runCatching { client.newCall(statusReq).execute().use { response ->
                    if (!response.isSuccessful) null else JSONObject(response.body?.string().orEmpty())
                } }.getOrNull()
                if (status == null || status.optLong("sizeBytes", -1L) != meta.sizeBytes) {
                    fileId = null
                    preferences.clearUploadSession(sessionKey)
                } else {
                    val chunks = status.optJSONArray("uploadedChunks") ?: org.json.JSONArray()
                    uploadedChunks = (0 until chunks.length()).map { chunks.optInt(it) }.toSet()
                }
            }
            val initPayload = JSONObject().apply {
                put("fileName", meta.displayName)
                put("mimeType", meta.mimeType)
                put("sizeBytes", meta.sizeBytes)
            }.toString()

            val initReq = Request.Builder()
                .url("$base/api/files/init")
                .header("Authorization", "Bearer $token")
                .post(initPayload.toRequestBody(jsonMediaType))
                .build()
            if (fileId == null) {
                fileId = client.newCall(initReq).execute().use { resp ->
                    val txt = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Không thể khởi tạo tải lên")
                    JSONObject(txt).getString("fileId")
                }
                preferences.saveUploadSession(sessionKey, fileId)
            }
            val activeFileId = fileId

            val chunkSize = 512 * 1024
            val buffer = ByteArray(chunkSize)
            var chunkIndex = 0
            var totalUploaded = 0L

            context.contentResolver.openInputStream(uri)?.use { input ->
                while (true) {
                    var offset = 0
                    while (offset < chunkSize) {
                        val read = input.read(buffer, offset, chunkSize - offset)
                        if (read <= 0) break
                        offset += read
                    }
                    if (offset <= 0) break

                    if (chunkIndex !in uploadedChunks) {
                        val chunkBody = buffer.copyOf(offset).toRequestBody(binMediaType)
                        val chunkReq = Request.Builder()
                            .url("$base/api/files/chunk?fileId=$activeFileId&index=$chunkIndex")
                            .header("Authorization", "Bearer $token")
                            .post(chunkBody)
                            .build()
                        client.newCall(chunkReq).execute().use { resp ->
                            if (!resp.isSuccessful) error("Lỗi tải mảnh $chunkIndex (HTTP ${resp.code})")
                        }
                    }

                    chunkIndex++
                    totalUploaded += offset
                    if (meta.sizeBytes > 0L) {
                        onProgress((totalUploaded.toFloat() / meta.sizeBytes.toFloat()).coerceIn(0f, 0.98f))
                    }
                }
            } ?: error("Không thể đọc tệp từ thiết bị")

            val completePayload = JSONObject().apply {
                put("fileId", activeFileId)
                put("totalChunks", chunkIndex)
                put("sizeBytes", totalUploaded)
            }.toString()
            val completeReq = Request.Builder()
                .url("$base/api/files/complete")
                .header("Authorization", "Bearer $token")
                .post(completePayload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(completeReq).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("Không thể hoàn tất tải tệp")
                val json = JSONObject(txt)
                preferences.clearUploadSession(sessionKey)
                onProgress(1f)
                UploadedFileResult(
                    fileId = json.getString("fileId"),
                    fileName = json.optString("fileName", meta.displayName),
                    mimeType = json.optString("mimeType", meta.mimeType),
                    sizeBytes = json.optLong("sizeBytes", totalUploaded)
                )
            }
        }
    }

    @Volatile private var wsFailCount = 0
    @Volatile private var wsNextRetryAt = 0L
    @Volatile private var wsConnecting = false
    @Volatile private var quotaPausedUntil = 0L

    fun isQuotaPaused(): Boolean = System.currentTimeMillis() < quotaPausedUntil

    @Synchronized
    fun ensureWebSocketConnected(baseUrl: String, token: String) {
        if ((_wsConnected.value || wsConnecting) && webSocket != null) return
        if (System.currentTimeMillis() < wsNextRetryAt) return
        connectWebSocket(baseUrl, token, resetBackoff = false)
    }

    @Synchronized
    fun connectWebSocket(baseUrl: String, token: String, resetBackoff: Boolean = true) {
        if (resetBackoff) {
            wsFailCount = 0
            wsNextRetryAt = 0L
        }
        disconnectWebSocket()
        val normalized = normalizeBaseUrl(baseUrl)
        val wsBase = when {
            normalized.startsWith("https://") -> normalized.replaceFirst("https://", "wss://")
            normalized.startsWith("http://") -> normalized.replaceFirst("http://", "ws://")
            else -> "wss://$normalized"
        }
        val req = Request.Builder()
            .url("$wsBase/ws?token=${URLEncoder.encode(token, "UTF-8")}")
            .build()

        wsConnecting = true
        webSocket = client.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    if (ws !== webSocket) return
                    wsConnecting = false
                    wsFailCount = 0
                    wsNextRetryAt = 0L
                    quotaPausedUntil = 0L
                    _wsConnected.value = true
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    runCatching {
                        val json = JSONObject(text)
                        when (json.optString("event")) {
                            "message_status" -> _events.tryEmit(RealtimeEvent.MessageStatus(json.getString("messageId"), json.optString("status", "DELIVERED")))
                            "message_edited", "message_deleted" -> _events.tryEmit(RealtimeEvent.MessageMutation(json.getString("messageId"), json.optString("event"), json.optString("content")))
                            "message_reaction" -> _events.tryEmit(RealtimeEvent.MessageReactionEvent(json.getString("messageId"), json.optString("userId"), json.optString("emoji")))
                            "message_pinned" -> _events.tryEmit(RealtimeEvent.MessagePinChanged(json.getString("messageId"), true))
                            "message_unpinned" -> _events.tryEmit(RealtimeEvent.MessagePinChanged(json.getString("messageId"), false))
                            "new_message" -> {
                                val msg = parseMessage(json.getJSONObject("message"))
                                val senderAvatar = json.optString("senderAvatarFileId").takeIf { it.isNotBlank() && it != "null" }
                                _events.tryEmit(RealtimeEvent.NewMessage(msg, json.optString("senderName", "Zager"), senderAvatar))
                            }
                            "group_message" -> {
                                val senderName = json.optString("senderName", "Thành viên")
                                _events.tryEmit(RealtimeEvent.GroupMessage(parseGroupMessage(json.getJSONObject("message"), senderName), senderName))
                            }
                            "group_message_mutation" -> _events.tryEmit(
                                RealtimeEvent.GroupMessageMutation(
                                    json.getString("groupId"),
                                    json.getString("messageId"),
                                    json.optString("action"),
                                    json.optString("content")
                                )
                            )
                            "group_message_reaction" -> _events.tryEmit(
                                RealtimeEvent.GroupMessageReactionEvent(
                                    json.getString("groupId"),
                                    json.getString("messageId"),
                                    json.optString("userId"),
                                    json.optString("emoji")
                                )
                            )
                            "group_message_pinned" -> _events.tryEmit(
                                RealtimeEvent.GroupMessagePinChanged(json.getString("groupId"), json.getString("messageId"), true)
                            )
                            "group_message_unpinned" -> _events.tryEmit(
                                RealtimeEvent.GroupMessagePinChanged(json.getString("groupId"), json.getString("messageId"), false)
                            )
                            "chat_nickname_updated" -> _events.tryEmit(
                                RealtimeEvent.ChatNicknameUpdated(
                                    json.optString("friendId"),
                                    json.optString("targetUserId"),
                                    json.optString("nickname")
                                )
                            )
                            "user_updated" -> _events.tryEmit(
                                RealtimeEvent.UserUpdated(parseUser(json.getJSONObject("user")))
                            )
                            "group_added", "group_removed", "group_updated" -> _events.tryEmit(RealtimeEvent.GroupsChanged)
                            "friend_added" -> {
                                _events.tryEmit(RealtimeEvent.FriendAdded(parseFriend(json.getJSONObject("friend"))))
                            }
                            "friend_removed" -> {
                                val fid = json.optString("friendId")
                                if (fid.isNotBlank()) _events.tryEmit(RealtimeEvent.FriendRemoved(fid))
                            }
                            "friend_request_received" -> {
                                val r = json.optJSONObject("request")
                                if (r != null) {
                                    _events.tryEmit(
                                        RealtimeEvent.FriendRequestReceived(
                                            requestId = r.optString("id"),
                                            fromUserId = r.optString("fromUserId"),
                                            fromName = r.optString("fromName", "Người dùng")
                                        )
                                    )
                                }
                            }
                            "notification_new" -> {
                                val n = json.optJSONObject("notification")
                                if (n != null) {
                                    _events.tryEmit(RealtimeEvent.NotificationNew(parseNotification(n)))
                                }
                            }
                            "listen_together" -> {
                                val roomObj = json.optJSONObject("room")
                                _events.tryEmit(
                                    RealtimeEvent.ListenTogether(
                                        fromUserId = json.optString("fromUserId"),
                                        fromDisplayName = json.optString("fromDisplayName", "Bạn bè"),
                                        action = json.optString("action", "play"),
                                        title = json.optString("title"),
                                        artist = json.optString("artist"),
                                        previewUrl = json.optString("previewUrl"),
                                        artworkUrl = json.optString("artworkUrl"),
                                        positionMs = json.optLong("positionMs", 0L),
                                        sentAt = json.optLong("sentAt", System.currentTimeMillis()),
                                        roomKey = json.optString("roomKey"),
                                        groupId = if (json.isNull("groupId")) null else json.optString("groupId").takeIf { it.isNotBlank() },
                                        emoji = json.optString("emoji"),
                                        room = roomObj?.let { parseListenRoom(it) }
                                    )
                                )
                            }
                            "presence" -> {
                                _events.tryEmit(
                                    RealtimeEvent.Presence(
                                        json.getString("userId"),
                                        json.optBoolean("isOnline", false),
                                        if (json.isNull("lastSeenAt")) null else json.optLong("lastSeenAt").takeIf { it > 0 }
                                    )
                                )
                            }
                            "typing" -> _events.tryEmit(
                                RealtimeEvent.Typing(
                                    json.getString("userId"),
                                    json.optBoolean("isTyping"),
                                    json.optString("mode", "typing")
                                )
                            )
                            "post_activity" -> _events.tryEmit(
                                RealtimeEvent.PostActivity(
                                    kind = json.optString("kind", "like"),
                                    postId = json.optString("postId"),
                                    fromUserId = json.optString("fromUserId"),
                                    fromName = json.optString("fromName", "Ai đó"),
                                    fromAvatarFileId = json.optString("fromAvatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                    preview = json.optString("preview")
                                )
                            )
                            "story_updated" -> _events.tryEmit(RealtimeEvent.StoryUpdated)
                            "feed_updated" -> _events.tryEmit(RealtimeEvent.FeedUpdated)
                            "call_invite" -> {
                                _events.tryEmit(
                                    RealtimeEvent.CallInvite(
                                        IncomingCallOffer(
                                            callId = json.getString("callId"),
                                            fromUserId = json.getString("fromUserId"),
                                            fromDisplayName = json.optString("fromDisplayName", "Bạn bè"),
                                            isVideo = json.optBoolean("isVideo", false)
                                        )
                                    )
                                )
                            }
                            "call_accept" -> _events.tryEmit(RealtimeEvent.CallAccept(json.getString("callId"), json.getString("fromUserId")))
                            "call_reject" -> _events.tryEmit(RealtimeEvent.CallReject(json.getString("callId"), json.getString("fromUserId")))
                            "call_end" -> _events.tryEmit(RealtimeEvent.CallEnd(json.getString("callId"), json.getString("fromUserId")))
                            "webrtc_signal" -> _events.tryEmit(
                                RealtimeEvent.WebRtcSignal(json.getString("callId"), json.getString("fromUserId"), json.get("signal").toString())
                            )
                            "p2p_file_offer" -> _events.tryEmit(
                                RealtimeEvent.P2PFileOffer(
                                    IncomingP2PFileOffer(
                                        transferId = json.getString("transferId"),
                                        fromUserId = json.getString("fromUserId"),
                                        fromDisplayName = json.optString("fromDisplayName", "Bạn bè"),
                                        fileName = json.optString("fileName", "tep_p2p"),
                                        fileSizeBytes = json.optLong("fileSizeBytes", 0L),
                                        mimeType = json.optString("mimeType", "application/octet-stream")
                                    )
                                )
                            )
                            "p2p_file_accept" -> _events.tryEmit(
                                RealtimeEvent.P2PFileAccept(json.getString("transferId"), json.getString("fromUserId"))
                            )
                            "p2p_file_reject" -> _events.tryEmit(
                                RealtimeEvent.P2PFileReject(json.getString("transferId"), json.getString("fromUserId"))
                            )
                            "p2p_file_signal" -> _events.tryEmit(
                                RealtimeEvent.P2PFileSignal(json.getString("transferId"), json.getString("fromUserId"), json.get("signal").toString())
                            )
                            "server_config_updated" -> json.optJSONObject("config")?.let { cfg ->
                                _events.tryEmit(RealtimeEvent.ServerConfigUpdated(parseServerConfig(cfg)))
                            }
                            "system_broadcast" -> json.optJSONObject("broadcast")?.let { bc ->
                                _events.tryEmit(RealtimeEvent.SystemBroadcastEvent(parseSystemBroadcast(bc)))
                            }
                            "system_broadcast_cleared" -> _events.tryEmit(RealtimeEvent.SystemBroadcastCleared)
                            "note_updated" -> _events.tryEmit(RealtimeEvent.NoteUpdated)
                            "group_poll_updated" -> _events.tryEmit(RealtimeEvent.GroupPollUpdated(json.optString("groupId")))
                            "group_read_updated" -> _events.tryEmit(RealtimeEvent.GroupReadUpdated(json.optString("groupId")))
                            "activity" -> _events.tryEmit(
                                RealtimeEvent.ActivityEvent(
                                    roomKey = json.optString("roomKey"),
                                    groupId = if (json.isNull("groupId")) null else json.optString("groupId").takeIf { it.isNotBlank() },
                                    activity = json.optString("activity"),
                                    action = json.optString("action"),
                                    fromUserId = json.optString("fromUserId"),
                                    fromDisplayName = json.optString("fromDisplayName", "Thành viên"),
                                    stateJson = json.optJSONObject("state")?.toString(),
                                    strokesJson = json.optJSONArray("strokes")?.toString(),
                                    emoji = json.optString("emoji").takeIf { it.isNotBlank() },
                                    error = json.optString("error").takeIf { it.isNotBlank() },
                                    sentAt = json.optLong("sentAt", 0L)
                                )
                            )
                        }
                    }
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    if (ws !== webSocket) return
                    wsConnecting = false
                    _wsConnected.value = false
                    if (code != 1000) {
                        wsFailCount += 1
                        val delayMs = when {
                            wsFailCount <= 1 -> 0L
                            wsFailCount == 2 -> 10_000L
                            wsFailCount == 3 -> 25_000L
                            else -> 60_000L
                        }
                        wsNextRetryAt = System.currentTimeMillis() + delayMs
                    }
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    if (ws !== webSocket) return
                    wsConnecting = false
                    _wsConnected.value = false
                    wsFailCount += 1
                    val now = System.currentTimeMillis()
                    if (response?.code == 503) {
                        quotaPausedUntil = now + 60_000L
                    }
                    val delayMs = when {
                        response?.code == 503 -> 60_000L
                        wsFailCount <= 1 -> 0L
                        wsFailCount == 2 -> 10_000L
                        wsFailCount == 3 -> 25_000L
                        else -> 60_000L
                    }
                    wsNextRetryAt = now + delayMs
                }
            }
        )
    }

    fun disconnectWebSocket() {
        val old = webSocket
        webSocket = null
        wsConnecting = false
        _wsConnected.value = false
        old?.close(1000, "Logout")
    }

    fun sendWsPayload(json: JSONObject): Boolean {
        return webSocket?.send(json.toString()) == true
    }

    suspend fun getAppConfig(baseUrl: String): Result<Pair<ServerAppConfig, SystemBroadcast?>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/app-config").get().build()
            client.newCall(req).execute().use { resp ->
                val txt = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val json = JSONObject(txt)
                val cfgObj = json.optJSONObject("config") ?: JSONObject()
                val bcObj = cfgObj.optJSONObject("latestBroadcast")
                parseServerConfig(cfgObj) to bcObj?.let(::parseSystemBroadcast)
            }
        }
    }

    private fun parseServerConfig(o: JSONObject): ServerAppConfig = ServerAppConfig(
        maintenanceEnabled = o.optBoolean("maintenanceEnabled", false),
        maintenanceMessage = o.optString("maintenanceMessage", ""),
        allowRegistration = o.optBoolean("allowRegistration", true),
        minVersionCode = o.optInt("minVersionCode", 0),
        latestVersionCode = o.optInt("latestVersionCode", 0),
        latestVersionName = o.optString("latestVersionName", ""),
        forceUpdate = o.optBoolean("forceUpdate", false),
        updateUrl = o.optString("updateUrl", ""),
        updateSha256 = o.optString("updateSha256", ""),
        updateMessage = o.optString("updateMessage", "")
    )

    private fun parseSystemBroadcast(o: JSONObject): SystemBroadcast = SystemBroadcast(
        id = o.optString("id"),
        title = o.optString("title", "Thông báo từ Zager Server"),
        message = o.optString("message"),
        level = o.optString("level", "info"),
        createdAt = o.optLong("createdAt", 0L)
    )

    private fun parseUser(o: JSONObject): UserAccount = UserAccount(
        id = o.getString("id"),
        username = o.getString("username"),
        displayName = o.getString("displayName"),
        bio = o.optString("bio", "Đang sử dụng Zager"),
        avatarColor = o.optLong("avatarColor", 0xFF22D3EE),
        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
        avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
        lastSeenAt = if (o.isNull("lastSeenAt")) null else o.optLong("lastSeenAt").takeIf { it > 0 }
    )

    private fun parseFriend(o: JSONObject): Friend = Friend(
        id = o.getString("id"),
        username = o.getString("username"),
        displayName = o.getString("displayName"),
        bio = o.optString("bio", ""),
        avatarColor = o.optLong("avatarColor", 0xFF22D3EE),
        isOnline = o.optBoolean("isOnline", false),
        lastMessage = o.optString("lastMessage", "Bắt đầu cuộc trò chuyện trên Zager"),
        lastMessageTime = o.optLong("lastMessageTime", System.currentTimeMillis()),
        lastMessageType = runCatching { MessageType.valueOf(o.optString("lastMessageType", "TEXT")) }.getOrDefault(MessageType.TEXT),
        unreadCount = o.optInt("unreadCount", 0), muted = o.optBoolean("muted", false),
        pinned = o.optBoolean("pinned", false), nickname = o.optString("nickname").takeIf { it.isNotBlank() && it != "null" },
        avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
        lastSeenAt = if (o.isNull("lastSeenAt")) null else o.optLong("lastSeenAt").takeIf { it > 0 }
    )

    private fun parseMessage(o: JSONObject): ChatMessage {
        val reactions = o.optJSONArray("reactions") ?: org.json.JSONArray()
        return ChatMessage(
        id = o.getString("id"),
        fromUserId = o.getString("fromUserId"),
        toUserId = o.getString("toUserId"),
        type = runCatching { MessageType.valueOf(o.optString("type", "TEXT")) }
            .getOrDefault(MessageType.TEXT),
        content = o.optString("content", ""),
        fileId = o.optString("fileId").takeIf { it.isNotEmpty() && it != "null" },
        thumbFileId = o.optString("thumbFileId").takeIf { it.isNotEmpty() && it != "null" },
        fileName = o.optString("fileName").takeIf { it.isNotEmpty() && it != "null" },
        fileSizeBytes = o.optLong("fileSizeBytes", 0L),
        mimeType = o.optString("mimeType").takeIf { it.isNotEmpty() && it != "null" },
        timestamp = o.optLong("timestamp", System.currentTimeMillis()),
        status = o.optString("status", "SENT"),
        replyToMessageId = o.optString("replyToMessageId").takeIf { it.isNotEmpty() && it != "null" },
        editedAt = if (o.isNull("editedAt")) null else o.optLong("editedAt"),
        isDeleted = o.optBoolean("isDeleted", false),
        reactions = (0 until reactions.length()).mapNotNull { idx ->
            val ro = reactions.optJSONObject(idx) ?: return@mapNotNull null
            val emoji = ro.optString("emoji")
            if (emoji.isBlank()) null else MessageReaction(ro.optString("userId"), emoji)
        },
        isPinned = o.optBoolean("isPinned", false)
    )
    }

    suspend fun mutateMessage(baseUrl: String, token: String, messageId: String, action: String, payload: JSONObject = JSONObject()): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/messages/$messageId/$action")
                .header("Authorization", "Bearer $token").post(payload.toString().toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể cập nhật tin nhắn") }
        }
    }

    suspend fun approveQrLogin(baseUrl: String, token: String, code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("code", code).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/auth/qr/approve")
                .header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = runCatching { JSONObject(resp.body?.string().orEmpty()).optString("error") }.getOrNull()
                    error(err?.takeIf { it.isNotBlank() } ?: "Mã QR không hợp lệ hoặc đã hết hạn")
                }
            }
        }
    }

    private fun parseReactions(arr: org.json.JSONArray?): List<ReactionEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val ro = arr.optJSONObject(i) ?: continue
                add(
                    ReactionEntry(
                        userId = ro.optString("userId"),
                        displayName = ro.optString("displayName", "Người dùng"),
                        avatarColor = ro.optLong("avatarColor", 0xFF22D3EE),
                        avatarFileId = ro.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                        emoji = ro.optString("emoji"),
                        createdAt = ro.optLong("createdAt")
                    )
                )
            }
        }
    }

    suspend fun getNotes(baseUrl: String, token: String): Result<List<UserNote>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/notes").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("notes") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(UserNote(
                            userId = o.optString("userId"),
                            username = o.optString("username"),
                            displayName = o.optString("displayName"),
                            avatarColor = o.optLong("avatarColor", 0xFF22D3EE),
                            avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                            text = o.optString("text"),
                            musicTitle = o.optString("musicTitle"),
                            musicArtist = o.optString("musicArtist"),
                            musicPreviewUrl = o.optString("musicPreviewUrl"),
                            musicArtworkUrl = o.optString("musicArtworkUrl"),
                            updatedAt = o.optLong("updatedAt"),
                            expiresAt = o.optLong("expiresAt"),
                            myReaction = o.optString("myReaction").takeIf { it.isNotBlank() && it != "null" },
                            reactions = parseReactions(o.optJSONArray("reactions"))
                        ))
                    }
                }
            }
        }
    }

    suspend fun reactToNote(
        baseUrl: String,
        token: String,
        ownerId: String,
        emoji: String
    ): Result<Pair<String?, List<ReactionEntry>>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("emoji", emoji).toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/notes/$ownerId/react")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Không thể thả cảm xúc"))
                val myR = json.optString("myReaction").takeIf { it.isNotBlank() && it != "null" }
                myR to parseReactions(json.optJSONArray("reactions"))
            }
        }
    }

    suspend fun setNote(
        baseUrl: String,
        token: String,
        text: String,
        musicTitle: String = "",
        musicArtist: String = "",
        musicPreviewUrl: String = "",
        musicArtworkUrl: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("text", text)
                .put("musicTitle", musicTitle)
                .put("musicArtist", musicArtist)
                .put("musicPreviewUrl", musicPreviewUrl)
                .put("musicArtworkUrl", musicArtworkUrl)
                .toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/notes").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể cập nhật ghi chú") }
        }
    }

    private fun parseItunesTracks(rawJson: String): List<MusicTrack> {
        val arr = JSONObject(rawJson).optJSONArray("results") ?: org.json.JSONArray()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val prev = o.optString("previewUrl").replace(Regex("^http:", RegexOption.IGNORE_CASE), "https:")
                val title = o.optString("trackName")
                if (prev.isNotBlank() && title.isNotBlank()) {
                    add(
                        MusicTrack(
                            id = o.optString("trackId"),
                            title = title.take(80),
                            artist = o.optString("artistName").take(80),
                            artworkUrl = o.optString("artworkUrl100", o.optString("artworkUrl60"))
                                .replace(Regex("^http:", RegexOption.IGNORE_CASE), "https:"),
                            previewUrl = prev
                        )
                    )
                }
            }
        }
    }

    suspend fun searchMusic(
        baseUrl: String,
        token: String,
        query: String
    ): Result<List<MusicTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@runCatching emptyList()
            val enc = URLEncoder.encode(trimmed, "UTF-8")

            // 1. Try Worker proxy first
            val fromWorker = runCatching {
                val req = Request.Builder()
                    .url("${normalizeBaseUrl(baseUrl)}/api/music/search?q=$enc")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) emptyList() else {
                        val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("tracks") ?: org.json.JSONArray()
                        buildList {
                            for (i in 0 until arr.length()) {
                                val o = arr.getJSONObject(i)
                                val prev = o.optString("previewUrl")
                                if (prev.isNotBlank()) {
                                    add(
                                        MusicTrack(
                                            id = o.optString("id"),
                                            title = o.optString("title"),
                                            artist = o.optString("artist"),
                                            artworkUrl = o.optString("artworkUrl"),
                                            previewUrl = prev
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }.getOrDefault(emptyList())
            if (fromWorker.isNotEmpty()) return@runCatching fromWorker

            // 2. Fallback: query iTunes Search API directly from Android (VN then global)
            for (countryParam in listOf("&country=VN", "")) {
                val direct = runCatching {
                    val req = Request.Builder()
                        .url("https://itunes.apple.com/search?term=$enc&entity=song&limit=12$countryParam")
                        .header("User-Agent", "ZagerApp/9.1 (Android)")
                        .get()
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) emptyList() else parseItunesTracks(resp.body?.string().orEmpty())
                    }
                }.getOrDefault(emptyList())
                if (direct.isNotEmpty()) return@runCatching direct
            }
            emptyList()
        }
    }

    private fun parseMusicTrack(o: JSONObject): MusicTrack {
        val rawSrc = o.optString("sourceType").ifBlank {
            when {
                o.optString("youtubeId").isNotBlank() -> "youtube"
                o.optString("fileId").isNotBlank() -> "file"
                else -> "itunes"
            }
        }
        val votesArr = o.optJSONArray("votes")
        val votes = buildList {
            if (votesArr != null) {
                for (i in 0 until votesArr.length()) {
                    val v = votesArr.optString(i)
                    if (v.isNotBlank()) add(v)
                }
            }
        }
        return MusicTrack(
            id = o.optString("id").ifBlank { o.optString("youtubeId").ifBlank { o.optString("fileId").ifBlank { o.optString("previewUrl") } } },
            title = o.optString("title").take(100),
            artist = o.optString("artist").take(80),
            artworkUrl = o.optString("artworkUrl"),
            previewUrl = o.optString("previewUrl"),
            sourceType = rawSrc,
            youtubeId = o.optString("youtubeId"),
            fileId = o.optString("fileId"),
            durationSec = o.optInt("durationSec", 0).coerceAtLeast(0),
            votes = votes,
            addedBy = o.optString("addedBy").take(60)
        )
    }

    private fun parseListenRoom(o: JSONObject): ListenTogetherState? {
        val ctObj = o.optJSONObject("currentTrack") ?: return null
        val ct = parseMusicTrack(ctObj)
        val qArr = o.optJSONArray("queue") ?: org.json.JSONArray()
        val queue = buildList {
            for (i in 0 until qArr.length()) {
                val qo = qArr.optJSONObject(i) ?: continue
                add(parseMusicTrack(qo))
            }
        }
        val lArr = o.optJSONArray("listeners") ?: org.json.JSONArray()
        val listeners = buildList {
            for (i in 0 until lArr.length()) {
                val lo = lArr.optJSONObject(i) ?: continue
                val uid = lo.optString("userId")
                if (uid.isNotBlank()) {
                    add(
                        ListenListener(
                            userId = uid,
                            displayName = lo.optString("displayName", "Thành viên"),
                            avatarFileId = if (lo.isNull("avatarFileId")) null else lo.optString("avatarFileId").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }
        return ListenTogetherState(
            roomKey = o.optString("roomKey"),
            friendId = null,
            groupId = if (o.isNull("groupId")) null else o.optString("groupId").takeIf { it.isNotBlank() },
            hostUserId = o.optString("hostUserId"),
            hostName = o.optString("hostName"),
            hostOnly = o.optBoolean("hostOnly", false),
            loopMode = o.optString("loopMode", "off").ifBlank { "off" },
            shuffle = o.optBoolean("shuffle", false),
            currentTrack = ct,
            queue = queue,
            listeners = listeners,
            isPlaying = o.optBoolean("isPlaying", false),
            positionMs = o.optLong("positionMs", 0L).coerceAtLeast(0L),
            updatedAt = System.currentTimeMillis(),
            joined = true,
            showMv = false
        )
    }

    suspend fun searchYoutubeMusic(
        baseUrl: String,
        token: String,
        query: String
    ): Result<List<MusicTrack>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@runCatching emptyList()
            val enc = URLEncoder.encode(trimmed, "UTF-8")
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/music/youtube?q=$enc")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) emptyList() else {
                    val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("tracks") ?: org.json.JSONArray()
                    buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val t = parseMusicTrack(o)
                            if (t.youtubeId.isNotBlank()) add(t)
                        }
                    }
                }
            }
        }
    }

    suspend fun getActiveListenRoom(
        baseUrl: String,
        token: String,
        friendId: String?,
        groupId: String?
    ): Result<ListenTogetherState?> = withContext(Dispatchers.IO) {
        runCatching {
            val qp = when {
                !groupId.isNullOrBlank() -> "groupId=${URLEncoder.encode(groupId, "UTF-8")}"
                !friendId.isNullOrBlank() -> "friendId=${URLEncoder.encode(friendId, "UTF-8")}"
                else -> return@runCatching null
            }
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/listen/room?$qp")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val rObj = JSONObject(resp.body?.string().orEmpty()).optJSONObject("room") ?: return@runCatching null
                parseListenRoom(rObj)?.copy(friendId = friendId, joined = false)
            }
        }
    }

    suspend fun getActiveListenRooms(
        baseUrl: String,
        token: String,
        myUserId: String
    ): Result<List<ListenTogetherState>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/listen/rooms")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("rooms") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val rObj = arr.optJSONObject(i) ?: continue
                        val room = parseListenRoom(rObj) ?: continue
                        val dmFriend = if (room.groupId == null && room.roomKey.startsWith("dm:")) {
                            room.roomKey.removePrefix("dm:").split(":").firstOrNull { it != myUserId }
                        } else null
                        add(room.copy(friendId = dmFriend, joined = false))
                    }
                }
            }
        }
    }

    private fun parseLrcLines(raw: String): List<LyricLine> {
        val re = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\]")
        return buildList {
            raw.lines().forEach { line ->
                val text = re.replace(line, "").trim()
                if (text.isEmpty()) return@forEach
                re.findAll(line).forEach { m ->
                    val mins = m.groupValues[1].toLongOrNull() ?: 0L
                    val secs = m.groupValues[2].toDoubleOrNull() ?: 0.0
                    add(LyricLine((mins * 60_000L + (secs * 1000.0)).toLong(), text))
                }
            }
        }.sortedBy { it.timeMs }
    }

    suspend fun fetchLyrics(
        baseUrl: String,
        token: String,
        title: String,
        artist: String,
        durationSec: Int
    ): Result<LyricsResult> = withContext(Dispatchers.IO) {
        runCatching {
            val tEnc = URLEncoder.encode(title, "UTF-8")
            val aEnc = URLEncoder.encode(artist, "UTF-8")
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/music/lyrics?title=$tEnc&artist=$aEnc&duration=$durationSec")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không tải được lời bài hát")
                val o = JSONObject(resp.body?.string().orEmpty())
                val syncedRaw = o.optString("syncedLyrics")
                LyricsResult(
                    syncedLines = if (syncedRaw.isNotBlank()) parseLrcLines(syncedRaw) else emptyList(),
                    plainLyrics = o.optString("plainLyrics"),
                    trackName = o.optString("trackName", title),
                    artistName = o.optString("artistName", artist)
                )
            }
        }
    }

    private fun parsePlaylist(o: JSONObject): ListenPlaylist {
        val arr = o.optJSONArray("tracks") ?: org.json.JSONArray()
        val tracks = buildList {
            for (i in 0 until arr.length()) {
                val to = arr.optJSONObject(i) ?: continue
                add(parseMusicTrack(to))
            }
        }
        return ListenPlaylist(
            id = o.optString("id"),
            name = o.optString("name", "Playlist"),
            tracks = tracks,
            updatedAt = o.optLong("updatedAt", 0L)
        )
    }

    suspend fun getPlaylists(baseUrl: String, token: String): Result<List<ListenPlaylist>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/listen/playlists")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("playlists") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(parsePlaylist(o))
                    }
                }
            }
        }
    }

    suspend fun createPlaylist(
        baseUrl: String,
        token: String,
        name: String,
        tracks: List<MusicTrack>
    ): Result<ListenPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val tArr = org.json.JSONArray().apply {
                tracks.forEach { put(com.zager.app.util.ListenTogetherService.musicTrackToJson(it)) }
            }
            val body = JSONObject().put("name", name).put("tracks", tArr).toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/listen/playlists")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!resp.isSuccessful) error(json.optString("error", "Không tạo được playlist"))
                parsePlaylist(json.getJSONObject("playlist"))
            }
        }
    }

    suspend fun addTrackToPlaylist(
        baseUrl: String,
        token: String,
        playlistId: String,
        track: MusicTrack
    ): Result<ListenPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("track", com.zager.app.util.ListenTogetherService.musicTrackToJson(track)).toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/listen/playlists/${URLEncoder.encode(playlistId, "UTF-8")}/add-track")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!resp.isSuccessful) error(json.optString("error", "Không thêm được vào playlist"))
                parsePlaylist(json.getJSONObject("playlist"))
            }
        }
    }

    suspend fun updatePlaylistTracks(
        baseUrl: String,
        token: String,
        playlistId: String,
        name: String,
        tracks: List<MusicTrack>
    ): Result<ListenPlaylist> = withContext(Dispatchers.IO) {
        runCatching {
            val tArr = org.json.JSONArray().apply {
                tracks.take(50).forEach { put(com.zager.app.util.ListenTogetherService.musicTrackToJson(it)) }
            }
            val body = JSONObject().put("name", name.trim()).put("tracks", tArr).toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/listen/playlists/${URLEncoder.encode(playlistId, "UTF-8")}/update")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = JSONObject(resp.body?.string().orEmpty())
                if (!resp.isSuccessful) error(json.optString("error", "Không cập nhật được playlist"))
                parsePlaylist(json.getJSONObject("playlist"))
            }
        }
    }

    suspend fun deletePlaylist(baseUrl: String, token: String, playlistId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/listen/playlists/${URLEncoder.encode(playlistId, "UTF-8")}/delete")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không xóa được playlist")
            }
        }
    }

    suspend fun getStickers(baseUrl: String, token: String): Result<List<PersonalSticker>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/stickers").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("stickers") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(PersonalSticker(o.optString("id"), o.optString("fileId"), o.optString("label"), o.optLong("createdAt")))
                    }
                }
            }
        }
    }

    suspend fun addSticker(baseUrl: String, token: String, fileId: String, label: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("fileId", fileId).put("label", label).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/stickers").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể lưu sticker") }
        }
    }

    suspend fun deleteSticker(baseUrl: String, token: String, id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("id", id).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/stickers/delete").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể xóa sticker") }
        }
    }

    suspend fun getFolders(baseUrl: String, token: String): Result<List<ChatFolder>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/folders").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("folders") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val tArr = o.optJSONArray("targets") ?: org.json.JSONArray()
                        val targets = (0 until tArr.length()).mapNotNull { tArr.optString(it).takeIf(String::isNotBlank) }
                        add(ChatFolder(o.optString("id"), o.optString("name"), targets, o.optLong("createdAt")))
                    }
                }
            }
        }
    }

    suspend fun saveFolder(baseUrl: String, token: String, name: String, targets: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("name", name).put("targets", org.json.JSONArray(targets)).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/folders").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể lưu thư mục") }
        }
    }

    suspend fun deleteFolder(baseUrl: String, token: String, id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/folders/$id/delete").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể xóa thư mục") }
        }
    }

    suspend fun getScheduledMessages(baseUrl: String, token: String): Result<List<ScheduledMessageItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/scheduled").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("scheduled") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(ScheduledMessageItem(o.optString("id"), o.optString("targetKind"), o.optString("targetId"), o.optString("content"), o.optLong("sendAt"), o.optString("status")))
                    }
                }
            }
        }
    }

    suspend fun createScheduledMessage(baseUrl: String, token: String, targetKind: String, targetId: String, content: String, sendAt: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("targetKind", targetKind).put("targetId", targetId).put("content", content).put("sendAt", sendAt).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/scheduled").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể đặt lịch gửi") }
        }
    }

    suspend fun cancelScheduledMessage(baseUrl: String, token: String, id: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/scheduled/$id/cancel").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { if (!it.isSuccessful) error("Không thể hủy lịch gửi") }
        }
    }

    suspend fun forwardMessage(
        baseUrl: String,
        token: String,
        targets: List<Pair<String, String>>,
        type: MessageType,
        content: String,
        fileId: String? = null,
        fileName: String? = null,
        fileSizeBytes: Long = 0L,
        mimeType: String? = null
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val tArr = org.json.JSONArray()
            targets.forEach { (kind, id) -> tArr.put(JSONObject().put("kind", kind).put("id", id)) }
            val body = JSONObject().apply {
                put("targets", tArr); put("type", type.name); put("content", content); put("fileSizeBytes", fileSizeBytes)
                if (fileId != null) put("fileId", fileId)
                if (fileName != null) put("fileName", fileName)
                if (mimeType != null) put("mimeType", mimeType)
            }.toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/messages/forward").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không thể chuyển tiếp")
                JSONObject(resp.body?.string().orEmpty()).optInt("forwardedCount", targets.size)
            }
        }
    }

    private fun parsePollsArray(arr: org.json.JSONArray): List<GroupPoll> = buildList {
        for (i in 0 until arr.length()) {
            val p = arr.getJSONObject(i)
            val oArr = p.optJSONArray("options") ?: org.json.JSONArray()
            val opts = buildList {
                for (j in 0 until oArr.length()) {
                    val oo = oArr.getJSONObject(j)
                    val vArr = oo.optJSONArray("voterIds") ?: org.json.JSONArray()
                    val voters = (0 until vArr.length()).mapNotNull { vArr.optString(it).takeIf(String::isNotBlank) }
                    add(GroupPollOption(oo.optInt("index", j), oo.optString("text"), voters))
                }
            }
            add(GroupPoll(p.optString("id"), p.optString("groupId"), p.optString("creatorId"), p.optString("creatorName"), p.optString("question"), p.optBoolean("multiSelect"), p.optLong("createdAt"), opts))
        }
    }

    suspend fun getGroupPolls(baseUrl: String, token: String, groupId: String): Result<List<GroupPoll>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/polls").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("polls") ?: org.json.JSONArray()
                parsePollsArray(arr)
            }
        }
    }

    suspend fun createGroupPoll(baseUrl: String, token: String, groupId: String, question: String, options: List<String>, multiSelect: Boolean): Result<List<GroupPoll>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("question", question).put("options", org.json.JSONArray(options)).put("multiSelect", multiSelect).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/polls").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không thể tạo bình chọn")
                parsePollsArray(JSONObject(resp.body?.string().orEmpty()).optJSONArray("polls") ?: org.json.JSONArray())
            }
        }
    }

    suspend fun voteGroupPoll(baseUrl: String, token: String, groupId: String, pollId: String, optionIndex: Int): Result<List<GroupPoll>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("optionIndex", optionIndex).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/polls/$pollId/vote").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không thể bình chọn")
                parsePollsArray(JSONObject(resp.body?.string().orEmpty()).optJSONArray("polls") ?: org.json.JSONArray())
            }
        }
    }

    suspend fun markGroupRead(baseUrl: String, token: String, groupId: String): Result<List<GroupReadReceipt>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/groups/$groupId/read").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("readReceipts") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        add(GroupReadReceipt(o.optString("userId"), o.optString("displayName"), o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" }, o.optLong("lastReadAt")))
                    }
                }
            }
        }
    }

    private fun parseUserProfileWall(p: JSONObject): UserProfileWall {
        val u = p.getJSONObject("user")
        val postsArr = p.optJSONArray("posts") ?: org.json.JSONArray()
        val posts = buildList {
            for (i in 0 until postsArr.length()) {
                val po = postsArr.getJSONObject(i)
                val cmtsArr = po.optJSONArray("comments") ?: org.json.JSONArray()
                val cmts = buildList {
                    for (j in 0 until cmtsArr.length()) {
                        val co = cmtsArr.getJSONObject(j)
                        add(
                            ProfilePostComment(
                                id = co.optString("id"),
                                userId = co.optString("userId"),
                                displayName = co.optString("displayName", "Người dùng"),
                                avatarColor = co.optLong("avatarColor", 0xFF22D3EE),
                                avatarFileId = co.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                content = co.optString("content"),
                                createdAt = co.optLong("createdAt")
                            )
                        )
                    }
                }
                add(
                    ProfilePost(
                        id = po.optString("id"),
                        userId = po.optString("userId"),
                        mediaType = po.optString("mediaType", "IMAGE"),
                        fileId = po.optString("fileId"),
                        thumbFileId = po.optString("thumbFileId").takeIf { it.isNotBlank() && it != "null" },
                        caption = po.optString("caption"),
                        createdAt = po.optLong("createdAt"),
                        likeCount = po.optInt("likeCount"),
                        likedByMe = po.optBoolean("likedByMe"),
                        comments = cmts
                    )
                )
            }
        }
        return UserProfileWall(
            userId = u.optString("id"),
            username = u.optString("username"),
            displayName = u.optString("displayName"),
            avatarColor = u.optLong("avatarColor", 0xFF22D3EE),
            avatarFileId = u.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
            isOnline = u.optBoolean("isOnline"),
            lastSeenAt = u.optLong("lastSeenAt"),
            bio = p.optString("bio"),
            coverFileId = p.optString("coverFileId").takeIf { it.isNotBlank() && it != "null" },
            friendCount = p.optInt("friendCount"),
            postCount = p.optInt("postCount", posts.size),
            isFriend = p.optBoolean("isFriend"),
            posts = posts
        )
    }

    suspend fun getUserProfile(baseUrl: String, token: String, userId: String): Result<UserProfileWall> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/profile/$userId").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val serverErr = runCatching { JSONObject(raw).optString("error") }.getOrNull().orEmpty()
                    error(serverErr.ifBlank { "Không tải được trang cá nhân (HTTP ${resp.code})" })
                }
                parseUserProfileWall(JSONObject(raw).getJSONObject("profile"))
            }
        }
    }

    suspend fun updateMyProfile(baseUrl: String, token: String, bio: String? = null, coverFileId: String? = null, clearCover: Boolean = false): Result<UserProfileWall> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                if (bio != null) put("bio", bio)
                if (coverFileId != null) put("coverFileId", coverFileId)
                if (clearCover) put("clearCover", true)
            }.toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/profile/me").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không cập nhật được trang cá nhân")
                parseUserProfileWall(JSONObject(resp.body?.string().orEmpty()).getJSONObject("profile"))
            }
        }
    }

    suspend fun createProfilePost(
        baseUrl: String,
        token: String,
        mediaType: String,
        fileId: String,
        caption: String,
        thumbFileId: String? = null
    ): Result<UserProfileWall> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("mediaType", mediaType)
                put("fileId", fileId)
                put("caption", caption)
                if (!thumbFileId.isNullOrBlank()) put("thumbFileId", thumbFileId)
            }.toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/profile/posts").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không đăng được bài")
                parseUserProfileWall(JSONObject(resp.body?.string().orEmpty()).getJSONObject("profile"))
            }
        }
    }

    suspend fun deleteProfilePost(baseUrl: String, token: String, postId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/profile/posts/$postId/delete").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp -> if (!resp.isSuccessful) error("Không xóa được bài đăng") }
        }
    }

    suspend fun toggleProfilePostLike(baseUrl: String, token: String, postId: String): Result<Pair<Int, Boolean>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/profile/posts/$postId/like").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không thả tim được")
                val o = JSONObject(resp.body?.string().orEmpty())
                o.optInt("likeCount") to o.optBoolean("likedByMe")
            }
        }
    }

    suspend fun addProfilePostComment(baseUrl: String, token: String, postId: String, content: String): Result<ProfilePostComment> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("content", content).toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/profile/posts/$postId/comments").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không bình luận được")
                val co = JSONObject(resp.body?.string().orEmpty()).getJSONObject("comment")
                ProfilePostComment(
                    id = co.optString("id"),
                    userId = co.optString("userId"),
                    displayName = co.optString("displayName", "Người dùng"),
                    avatarColor = co.optLong("avatarColor", 0xFF22D3EE),
                    avatarFileId = co.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                    content = co.optString("content"),
                    createdAt = co.optLong("createdAt")
                )
            }
        }
    }

    suspend fun deleteProfilePostComment(baseUrl: String, token: String, postId: String, commentId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/profile/posts/$postId/comments/$commentId/delete")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không xóa được bình luận")
            }
        }
    }

    suspend fun getStories(baseUrl: String, token: String): Result<List<StoryItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/stories").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không tải được Story")
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("stories") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val vArr = o.optJSONArray("viewers") ?: org.json.JSONArray()
                        val viewers = buildList {
                            for (j in 0 until vArr.length()) {
                                val vo = vArr.getJSONObject(j)
                                add(
                                    StoryViewer(
                                        userId = vo.optString("userId"),
                                        displayName = vo.optString("displayName", "Người dùng"),
                                        avatarColor = vo.optLong("avatarColor", 0xFF22D3EE),
                                        avatarFileId = vo.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                        viewedAt = vo.optLong("viewedAt")
                                    )
                                )
                            }
                        }
                        add(
                            StoryItem(
                                id = o.optString("id"),
                                userId = o.optString("userId"),
                                username = o.optString("username"),
                                displayName = o.optString("displayName", "Người dùng"),
                                avatarColor = o.optLong("avatarColor", 0xFF22D3EE),
                                avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                mediaType = o.optString("mediaType", "IMAGE"),
                                fileId = o.optString("fileId"),
                                thumbFileId = o.optString("thumbFileId").takeIf { it.isNotBlank() && it != "null" },
                                caption = o.optString("caption"),
                                musicTitle = o.optString("musicTitle"),
                                musicArtist = o.optString("musicArtist"),
                                musicPreviewUrl = o.optString("musicPreviewUrl"),
                                musicArtworkUrl = o.optString("musicArtworkUrl"),
                                createdAt = o.optLong("createdAt"),
                                expiresAt = o.optLong("expiresAt"),
                                viewCount = o.optInt("viewCount"),
                                viewedByMe = o.optBoolean("viewedByMe"),
                                viewers = viewers,
                                myReaction = o.optString("myReaction").takeIf { it.isNotBlank() && it != "null" },
                                reactions = parseReactions(o.optJSONArray("reactions"))
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun reactToStory(
        baseUrl: String,
        token: String,
        storyId: String,
        emoji: String
    ): Result<Pair<String?, List<ReactionEntry>>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("emoji", emoji).toString()
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/stories/$storyId/react")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful) error(json.optString("error", "Không thể thả cảm xúc"))
                val myR = json.optString("myReaction").takeIf { it.isNotBlank() && it != "null" }
                myR to parseReactions(json.optJSONArray("reactions"))
            }
        }
    }

    suspend fun createStory(
        baseUrl: String,
        token: String,
        mediaType: String,
        fileId: String,
        caption: String = "",
        thumbFileId: String? = null,
        musicTitle: String = "",
        musicArtist: String = "",
        musicPreviewUrl: String = "",
        musicArtworkUrl: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("mediaType", mediaType)
                put("fileId", fileId)
                put("caption", caption)
                if (!thumbFileId.isNullOrBlank()) put("thumbFileId", thumbFileId)
                if (musicTitle.isNotBlank()) put("musicTitle", musicTitle)
                if (musicArtist.isNotBlank()) put("musicArtist", musicArtist)
                if (musicPreviewUrl.isNotBlank()) put("musicPreviewUrl", musicPreviewUrl)
                if (musicArtworkUrl.isNotBlank()) put("musicArtworkUrl", musicArtworkUrl)
            }.toString()
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/stories").header("Authorization", "Bearer $token").post(body.toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp -> if (!resp.isSuccessful) error("Không đăng được Story") }
        }
    }

    suspend fun markStoryViewed(baseUrl: String, token: String, storyId: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/stories/$storyId/view").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Lỗi")
                JSONObject(resp.body?.string().orEmpty()).optInt("viewCount")
            }
        }
    }

    suspend fun deleteStory(baseUrl: String, token: String, storyId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/stories/$storyId/delete").header("Authorization", "Bearer $token").post("{}".toRequestBody(jsonMediaType)).build()
            client.newCall(req).execute().use { resp -> if (!resp.isSuccessful) error("Không xóa được Story") }
        }
    }

    suspend fun getFeed(baseUrl: String, token: String): Result<List<FeedPost>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/feed").header("Authorization", "Bearer $token").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Không tải được bảng tin")
                val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("posts") ?: org.json.JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val po = arr.getJSONObject(i)
                        val cmtsArr = po.optJSONArray("comments") ?: org.json.JSONArray()
                        val cmts = buildList {
                            for (j in 0 until cmtsArr.length()) {
                                val co = cmtsArr.getJSONObject(j)
                                add(
                                    ProfilePostComment(
                                        id = co.optString("id"),
                                        userId = co.optString("userId"),
                                        displayName = co.optString("displayName", "Người dùng"),
                                        avatarColor = co.optLong("avatarColor", 0xFF22D3EE),
                                        avatarFileId = co.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                        content = co.optString("content"),
                                        createdAt = co.optLong("createdAt")
                                    )
                                )
                            }
                        }
                        add(
                            FeedPost(
                                id = po.optString("id"),
                                userId = po.optString("userId"),
                                authorName = po.optString("authorName", "Người dùng"),
                                authorUsername = po.optString("authorUsername"),
                                authorAvatarColor = po.optLong("authorAvatarColor", 0xFF22D3EE),
                                authorAvatarFileId = po.optString("authorAvatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                mediaType = po.optString("mediaType", "IMAGE"),
                                fileId = po.optString("fileId"),
                                thumbFileId = po.optString("thumbFileId").takeIf { it.isNotBlank() && it != "null" },
                                caption = po.optString("caption"),
                                createdAt = po.optLong("createdAt"),
                                likeCount = po.optInt("likeCount"),
                                likedByMe = po.optBoolean("likedByMe"),
                                comments = cmts
                            )
                        )
                    }
                }
            }
        }
    }

    suspend fun getActivityPresets(baseUrl: String): Result<Pair<List<String>, List<ActivityWheelPreset>>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${normalizeBaseUrl(baseUrl)}/api/activities/presets").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val o = JSONObject(resp.body?.string().orEmpty())
                val catsArr = o.optJSONArray("triviaCategories") ?: org.json.JSONArray()
                val cats = (0 until catsArr.length()).mapNotNull { catsArr.optString(it).takeIf(String::isNotBlank) }
                val wpArr = o.optJSONArray("wheelPresets") ?: org.json.JSONArray()
                val wps = (0 until wpArr.length()).mapNotNull { idx ->
                    val po = wpArr.optJSONObject(idx) ?: return@mapNotNull null
                    val optsArr = po.optJSONArray("options") ?: org.json.JSONArray()
                    val opts = (0 until optsArr.length()).mapNotNull { j -> optsArr.optString(j).takeIf(String::isNotBlank) }
                    ActivityWheelPreset(po.optString("id"), po.optString("label"), opts)
                }
                cats to wps
            }
        }
    }

    suspend fun getActivityState(baseUrl: String, token: String, roomKey: String): Result<Map<String, JSONObject>> = withContext(Dispatchers.IO) {
        runCatching {
            val enc = URLEncoder.encode(roomKey, "UTF-8")
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/activities/state?roomKey=$enc")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val o = JSONObject(resp.body?.string().orEmpty())
                val acts = o.optJSONObject("activities") ?: JSONObject()
                val out = mutableMapOf<String, JSONObject>()
                val keys = acts.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    acts.optJSONObject(k)?.let { out[k] = it }
                }
                out
            }
        }
    }

    suspend fun getActivityLeaderboard(baseUrl: String, token: String, roomKey: String): Result<ActivityLeaderboardResult> = withContext(Dispatchers.IO) {
        runCatching {
            val enc = URLEncoder.encode(roomKey, "UTF-8")
            val req = Request.Builder()
                .url("${normalizeBaseUrl(baseUrl)}/api/activities/leaderboard?roomKey=$enc")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val o = JSONObject(resp.body?.string().orEmpty())
                val pArr = o.optJSONArray("players") ?: org.json.JSONArray()
                val players = (0 until pArr.length()).mapNotNull { i ->
                    val p = pArr.optJSONObject(i) ?: return@mapNotNull null
                    ActivityLeaderboardPlayer(
                        userId = p.optString("userId"),
                        displayName = p.optString("displayName", "Thành viên"),
                        avatarFileId = p.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                        avatarColor = p.optLong("avatarColor", 0xFF22D3EE),
                        wins = p.optInt("wins", 0),
                        games = p.optInt("games", 0),
                        points = p.optInt("points", 0),
                        currentStreak = p.optInt("currentStreak", 0)
                    )
                }
                val rArr = o.optJSONArray("recent") ?: org.json.JSONArray()
                val recent = (0 until rArr.length()).mapNotNull { i ->
                    val r = rArr.optJSONObject(i) ?: return@mapNotNull null
                    ActivityRecentMatch(
                        id = r.optString("id"),
                        activity = r.optString("activity"),
                        title = r.optString("title"),
                        summary = r.optString("summary"),
                        createdAt = r.optLong("createdAt", 0L)
                    )
                }
                ActivityLeaderboardResult(
                    roomKey = o.optString("roomKey", roomKey),
                    totalGames = o.optInt("totalGames", 0),
                    players = players,
                    recent = recent
                )
            }
        }
    }
}

