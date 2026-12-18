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
    data class NewMessage(val message: ChatMessage, val senderName: String) : RealtimeEvent
    data class FriendAdded(val friend: Friend) : RealtimeEvent
    data class Presence(val userId: String, val isOnline: Boolean, val lastSeenAt: Long? = null) : RealtimeEvent
    data class Typing(val userId: String, val isTyping: Boolean) : RealtimeEvent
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
    ): Result<Friend> = withContext(Dispatchers.IO) {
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
                parseFriend(json.getJSONObject("friend"))
            }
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
        replyToMessageId: String? = null
    ): Result<ChatMessage> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject().apply {
                put("toUserId", toUserId)
                put("type", type.name)
                put("content", content)
                if (fileId != null) put("fileId", fileId)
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

    @Synchronized
    fun ensureWebSocketConnected(baseUrl: String, token: String) {
        if (_wsConnected.value && webSocket != null) return
        connectWebSocket(baseUrl, token)
    }

    @Synchronized
    fun connectWebSocket(baseUrl: String, token: String) {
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

        webSocket = client.newWebSocket(
            req,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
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
                                _events.tryEmit(RealtimeEvent.NewMessage(msg, json.optString("senderName", "Zager")))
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
                            "presence" -> {
                                _events.tryEmit(
                                    RealtimeEvent.Presence(
                                        json.getString("userId"),
                                        json.optBoolean("isOnline", false),
                                        if (json.isNull("lastSeenAt")) null else json.optLong("lastSeenAt").takeIf { it > 0 }
                                    )
                                )
                            }
                            "typing" -> _events.tryEmit(RealtimeEvent.Typing(json.getString("userId"), json.optBoolean("isTyping")))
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
                        }
                    }
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    _wsConnected.value = false
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    _wsConnected.value = false
                }
            }
        )
    }

    fun disconnectWebSocket() {
        webSocket?.close(1000, "Logout")
        webSocket = null
        _wsConnected.value = false
    }

    fun sendWsPayload(json: JSONObject) {
        webSocket?.send(json.toString())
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
        updateUrl = o.optString("updateUrl", ""),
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
}
