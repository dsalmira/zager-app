package com.zager.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

data class OutboxItem(
    val id: String,
    val ownerId: String,
    val scope: String, // "dm" or "group"
    val targetId: String,
    val kind: String, // "TEXT" or "MEDIA"
    val msgType: String, // MessageType.name
    val body: String,
    val replyToId: String? = null,
    val uri: String? = null,
    val fileName: String? = null,
    val mimeType: String? = null,
    val sizeBytes: Long = 0L,
    val attempts: Int = 0,
    val nextTryAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = "PENDING", // "PENDING" or "FAILED"
    val lastError: String? = null
)

/**
 * Lightweight zero-dependency offline SQLite cache (friends, groups, last 120 messages
 * per DM/group, and persistent outbound message queue with backoff retry).
 */
class ZagerLocalDb(context: Context) : SQLiteOpenHelper(context, "zager_offline_cache.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cached_friends (
                owner_id TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cached_chats (
                cache_key TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        createV2Tables(db)
    }

    private fun createV2Tables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cached_groups (
                owner_id TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS cached_group_chats (
                cache_key TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS outbox (
                id TEXT PRIMARY KEY,
                owner_id TEXT NOT NULL,
                scope TEXT NOT NULL,
                target_id TEXT NOT NULL,
                kind TEXT NOT NULL,
                msg_type TEXT NOT NULL,
                body TEXT NOT NULL,
                reply_to_id TEXT,
                uri TEXT,
                file_name TEXT,
                mime_type TEXT,
                size_bytes INTEGER NOT NULL DEFAULT 0,
                attempts INTEGER NOT NULL DEFAULT 0,
                next_try_at INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                status TEXT NOT NULL DEFAULT 'PENDING',
                last_error TEXT
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_outbox_owner_status ON outbox(owner_id, status, next_try_at)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createV2Tables(db)
        }
    }

    fun saveFriends(ownerId: String, friends: List<Friend>) {
        if (ownerId.isBlank()) return
        runCatching {
            val arr = JSONArray()
            friends.take(150).forEach { f ->
                arr.put(
                    JSONObject().apply {
                        put("id", f.id)
                        put("username", f.username)
                        put("displayName", f.displayName)
                        put("bio", f.bio)
                        put("avatarColor", f.avatarColor)
                        put("avatarFileId", f.avatarFileId ?: JSONObject.NULL)
                        put("isOnline", f.isOnline)
                        put("lastSeenAt", f.lastSeenAt ?: JSONObject.NULL)
                        put("lastMessage", f.lastMessage)
                        put("lastMessageTime", f.lastMessageTime)
                        put("unreadCount", f.unreadCount)
                        put("muted", f.muted)
                        put("pinned", f.pinned)
                        put("nickname", f.nickname ?: JSONObject.NULL)
                    }
                )
            }
            val cv = ContentValues().apply {
                put("owner_id", ownerId)
                put("payload_json", arr.toString())
                put("updated_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("cached_friends", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun loadFriends(ownerId: String): List<Friend> {
        if (ownerId.isBlank()) return emptyList()
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT payload_json FROM cached_friends WHERE owner_id = ? LIMIT 1",
                arrayOf(ownerId)
            ).use { c ->
                if (!c.moveToFirst()) return emptyList()
                val arr = JSONArray(c.getString(0))
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(
                            Friend(
                                id = o.optString("id"),
                                username = o.optString("username"),
                                displayName = o.optString("displayName"),
                                bio = o.optString("bio"),
                                avatarColor = o.optLong("avatarColor", 0xFF22D3EE),
                                isOnline = o.optBoolean("isOnline", false),
                                lastMessage = o.optString("lastMessage"),
                                lastMessageTime = o.optLong("lastMessageTime", 0L),
                                unreadCount = o.optInt("unreadCount", 0),
                                muted = o.optBoolean("muted", false),
                                pinned = o.optBoolean("pinned", false),
                                nickname = o.optString("nickname").takeIf { it.isNotBlank() && it != "null" },
                                avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                lastSeenAt = if (o.isNull("lastSeenAt")) null else o.optLong("lastSeenAt").takeIf { it > 0 }
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveChat(ownerId: String, friendId: String, messages: List<ChatMessage>) {
        if (ownerId.isBlank() || friendId.isBlank()) return
        runCatching {
            val arr = JSONArray()
            messages.takeLast(120).forEach { m ->
                arr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("fromUserId", m.fromUserId)
                        put("toUserId", m.toUserId)
                        put("type", m.type.name)
                        put("content", m.content)
                        put("fileId", m.fileId ?: JSONObject.NULL)
                        put("thumbFileId", m.thumbFileId ?: JSONObject.NULL)
                        put("fileName", m.fileName ?: JSONObject.NULL)
                        put("fileSizeBytes", m.fileSizeBytes)
                        put("mimeType", m.mimeType ?: JSONObject.NULL)
                        put("timestamp", m.timestamp)
                        put("status", m.status)
                        put("isDeleted", m.isDeleted)
                        put("replyToMessageId", m.replyToMessageId ?: JSONObject.NULL)
                        put("isPinned", m.isPinned)
                    }
                )
            }
            val cv = ContentValues().apply {
                put("cache_key", "${ownerId}_$friendId")
                put("payload_json", arr.toString())
                put("updated_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("cached_chats", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun loadChat(ownerId: String, friendId: String): List<ChatMessage> {
        if (ownerId.isBlank() || friendId.isBlank()) return emptyList()
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT payload_json FROM cached_chats WHERE cache_key = ? LIMIT 1",
                arrayOf("${ownerId}_$friendId")
            ).use { c ->
                if (!c.moveToFirst()) return emptyList()
                val arr = JSONArray(c.getString(0))
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(
                            ChatMessage(
                                id = o.optString("id"),
                                fromUserId = o.optString("fromUserId"),
                                toUserId = o.optString("toUserId"),
                                type = runCatching { MessageType.valueOf(o.optString("type", "TEXT")) }.getOrDefault(MessageType.TEXT),
                                content = o.optString("content"),
                                fileId = o.optString("fileId").takeIf { it.isNotBlank() && it != "null" },
                                thumbFileId = o.optString("thumbFileId").takeIf { it.isNotBlank() && it != "null" },
                                fileName = o.optString("fileName").takeIf { it.isNotBlank() && it != "null" },
                                fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                                mimeType = o.optString("mimeType").takeIf { it.isNotBlank() && it != "null" },
                                timestamp = o.optLong("timestamp", 0L),
                                status = o.optString("status", "SENT"),
                                isDeleted = o.optBoolean("isDeleted", false),
                                replyToMessageId = o.optString("replyToMessageId").takeIf { it.isNotBlank() && it != "null" },
                                isPinned = o.optBoolean("isPinned", false)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveGroups(ownerId: String, groups: List<GroupInfo>) {
        if (ownerId.isBlank()) return
        runCatching {
            val arr = JSONArray()
            groups.take(120).forEach { g ->
                val membersArr = JSONArray()
                g.members.forEach { m ->
                    membersArr.put(
                        JSONObject().apply {
                            put("id", m.id)
                            put("username", m.username)
                            put("displayName", m.displayName)
                            put("role", m.role)
                            put("avatarFileId", m.avatarFileId ?: JSONObject.NULL)
                        }
                    )
                }
                val editIds = JSONArray().apply { g.infoEditUserIds.forEach(::put) }
                arr.put(
                    JSONObject().apply {
                        put("id", g.id)
                        put("name", g.name)
                        put("ownerId", g.ownerId)
                        put("createdAt", g.createdAt)
                        put("members", membersArr)
                        put("avatarFileId", g.avatarFileId ?: JSONObject.NULL)
                        put("allowMemberInfoEdit", g.allowMemberInfoEdit)
                        put("infoEditUserIds", editIds)
                        put("lastMessage", g.lastMessage)
                        put("lastMessageTime", g.lastMessageTime)
                        put("lastMessageType", g.lastMessageType.name)
                        put("pinned", g.pinned)
                        put("muted", g.muted)
                        put("wallpaper", g.wallpaper)
                        put("accentColor", g.accentColor ?: JSONObject.NULL)
                    }
                )
            }
            val cv = ContentValues().apply {
                put("owner_id", ownerId)
                put("payload_json", arr.toString())
                put("updated_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("cached_groups", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun loadGroups(ownerId: String): List<GroupInfo> {
        if (ownerId.isBlank()) return emptyList()
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT payload_json FROM cached_groups WHERE owner_id = ? LIMIT 1",
                arrayOf(ownerId)
            ).use { c ->
                if (!c.moveToFirst()) return emptyList()
                val arr = JSONArray(c.getString(0))
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val memArr = o.optJSONArray("members") ?: JSONArray()
                        val members = buildList {
                            for (j in 0 until memArr.length()) {
                                val mo = memArr.optJSONObject(j) ?: continue
                                add(
                                    GroupMember(
                                        id = mo.optString("id"),
                                        username = mo.optString("username"),
                                        displayName = mo.optString("displayName"),
                                        role = mo.optString("role", "member"),
                                        avatarFileId = mo.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" }
                                    )
                                )
                            }
                        }
                        val editArr = o.optJSONArray("infoEditUserIds") ?: JSONArray()
                        val editIds = (0 until editArr.length()).mapNotNull { editArr.optString(it).takeIf(String::isNotBlank) }
                        add(
                            GroupInfo(
                                id = o.optString("id"),
                                name = o.optString("name"),
                                ownerId = o.optString("ownerId"),
                                createdAt = o.optLong("createdAt", 0L),
                                members = members,
                                avatarFileId = o.optString("avatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                allowMemberInfoEdit = o.optBoolean("allowMemberInfoEdit", true),
                                infoEditUserIds = editIds,
                                lastMessage = o.optString("lastMessage"),
                                lastMessageTime = o.optLong("lastMessageTime", o.optLong("createdAt", 0L)),
                                lastMessageType = runCatching { MessageType.valueOf(o.optString("lastMessageType", "TEXT")) }.getOrDefault(MessageType.TEXT),
                                pinned = o.optBoolean("pinned", false),
                                muted = o.optBoolean("muted", false),
                                wallpaper = o.optString("wallpaper"),
                                accentColor = if (o.isNull("accentColor")) null else o.optLong("accentColor")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveGroupChat(ownerId: String, groupId: String, messages: List<GroupChatMessage>) {
        if (ownerId.isBlank() || groupId.isBlank()) return
        runCatching {
            val arr = JSONArray()
            messages.takeLast(120).forEach { m ->
                arr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("groupId", m.groupId)
                        put("fromUserId", m.fromUserId)
                        put("senderName", m.senderName)
                        put("type", m.type.name)
                        put("content", m.content)
                        put("fileId", m.fileId ?: JSONObject.NULL)
                        put("fileName", m.fileName ?: JSONObject.NULL)
                        put("fileSizeBytes", m.fileSizeBytes)
                        put("mimeType", m.mimeType ?: JSONObject.NULL)
                        put("timestamp", m.timestamp)
                        put("replyToMessageId", m.replyToMessageId ?: JSONObject.NULL)
                        put("editedAt", m.editedAt ?: JSONObject.NULL)
                        put("isDeleted", m.isDeleted)
                        put("isPinned", m.isPinned)
                        put("senderAvatarFileId", m.senderAvatarFileId ?: JSONObject.NULL)
                        put("status", m.status)
                        put("reactions", JSONArray().apply {
                            m.reactions.forEach { r -> put(JSONObject().put("userId", r.userId).put("emoji", r.emoji)) }
                        })
                    }
                )
            }
            val cv = ContentValues().apply {
                put("cache_key", "${ownerId}_$groupId")
                put("payload_json", arr.toString())
                put("updated_at", System.currentTimeMillis())
            }
            writableDatabase.insertWithOnConflict("cached_group_chats", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun loadGroupChat(ownerId: String, groupId: String): List<GroupChatMessage> {
        if (ownerId.isBlank() || groupId.isBlank()) return emptyList()
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT payload_json FROM cached_group_chats WHERE cache_key = ? LIMIT 1",
                arrayOf("${ownerId}_$groupId")
            ).use { c ->
                if (!c.moveToFirst()) return emptyList()
                val arr = JSONArray(c.getString(0))
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val rx = o.optJSONArray("reactions")?.let { rArr ->
                            (0 until rArr.length()).mapNotNull { idx ->
                                val ro = rArr.optJSONObject(idx) ?: return@mapNotNull null
                                val emoji = ro.optString("emoji")
                                if (emoji.isNotBlank()) MessageReaction(ro.optString("userId"), emoji) else null
                            }
                        } ?: emptyList()
                        add(
                            GroupChatMessage(
                                id = o.optString("id"),
                                groupId = o.optString("groupId", groupId),
                                fromUserId = o.optString("fromUserId"),
                                senderName = o.optString("senderName"),
                                type = runCatching { MessageType.valueOf(o.optString("type", "TEXT")) }.getOrDefault(MessageType.TEXT),
                                content = o.optString("content"),
                                fileId = o.optString("fileId").takeIf { it.isNotBlank() && it != "null" },
                                fileName = o.optString("fileName").takeIf { it.isNotBlank() && it != "null" },
                                fileSizeBytes = o.optLong("fileSizeBytes", 0L),
                                mimeType = o.optString("mimeType").takeIf { it.isNotBlank() && it != "null" },
                                timestamp = o.optLong("timestamp", 0L),
                                replyToMessageId = o.optString("replyToMessageId").takeIf { it.isNotBlank() && it != "null" },
                                editedAt = if (o.isNull("editedAt")) null else o.optLong("editedAt").takeIf { it > 0 },
                                isDeleted = o.optBoolean("isDeleted", false),
                                reactions = rx,
                                isPinned = o.optBoolean("isPinned", false),
                                senderAvatarFileId = o.optString("senderAvatarFileId").takeIf { it.isNotBlank() && it != "null" },
                                status = o.optString("status", "SENT")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun enqueueOutbox(item: OutboxItem) {
        if (item.ownerId.isBlank() || item.targetId.isBlank()) return
        runCatching {
            val cv = ContentValues().apply {
                put("id", item.id)
                put("owner_id", item.ownerId)
                put("scope", item.scope)
                put("target_id", item.targetId)
                put("kind", item.kind)
                put("msg_type", item.msgType)
                put("body", item.body)
                put("reply_to_id", item.replyToId)
                put("uri", item.uri)
                put("file_name", item.fileName)
                put("mime_type", item.mimeType)
                put("size_bytes", item.sizeBytes)
                put("attempts", item.attempts)
                put("next_try_at", item.nextTryAt)
                put("created_at", item.createdAt)
                put("status", item.status)
                put("last_error", item.lastError)
            }
            writableDatabase.insertWithOnConflict("outbox", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun loadOutbox(ownerId: String): List<OutboxItem> {
        if (ownerId.isBlank()) return emptyList()
        return runCatching {
            readableDatabase.rawQuery(
                "SELECT id, owner_id, scope, target_id, kind, msg_type, body, reply_to_id, uri, file_name, mime_type, size_bytes, attempts, next_try_at, created_at, status, last_error FROM outbox WHERE owner_id = ? ORDER BY created_at ASC",
                arrayOf(ownerId)
            ).use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            OutboxItem(
                                id = c.getString(0),
                                ownerId = c.getString(1),
                                scope = c.getString(2),
                                targetId = c.getString(3),
                                kind = c.getString(4),
                                msgType = c.getString(5),
                                body = c.getString(6),
                                replyToId = if (c.isNull(7)) null else c.getString(7),
                                uri = if (c.isNull(8)) null else c.getString(8),
                                fileName = if (c.isNull(9)) null else c.getString(9),
                                mimeType = if (c.isNull(10)) null else c.getString(10),
                                sizeBytes = c.getLong(11),
                                attempts = c.getInt(12),
                                nextTryAt = c.getLong(13),
                                createdAt = c.getLong(14),
                                status = c.getString(15),
                                lastError = if (c.isNull(16)) null else c.getString(16)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    fun markOutboxAttemptFailed(id: String, attempts: Int, nextTryAt: Long, status: String, error: String?) {
        runCatching {
            val cv = ContentValues().apply {
                put("attempts", attempts)
                put("next_try_at", nextTryAt)
                put("status", status)
                put("last_error", error?.take(200))
            }
            writableDatabase.update("outbox", cv, "id = ?", arrayOf(id))
        }
    }

    fun resetOutboxForRetry(id: String) {
        runCatching {
            val cv = ContentValues().apply {
                put("attempts", 0)
                put("next_try_at", 0L)
                put("status", "PENDING")
                putNull("last_error")
            }
            writableDatabase.update("outbox", cv, "id = ?", arrayOf(id))
        }
    }

    fun resetAllPendingBackoff(ownerId: String) {
        if (ownerId.isBlank()) return
        runCatching {
            val cv = ContentValues().apply {
                put("next_try_at", 0L)
            }
            writableDatabase.update("outbox", cv, "owner_id = ? AND status = 'PENDING'", arrayOf(ownerId))
        }
    }

    fun deleteOutboxItem(id: String) {
        runCatching {
            writableDatabase.delete("outbox", "id = ?", arrayOf(id))
        }
    }

    fun clearAll() {
        runCatching {
            writableDatabase.delete("cached_friends", null, null)
            writableDatabase.delete("cached_chats", null, null)
            writableDatabase.delete("cached_groups", null, null)
            writableDatabase.delete("cached_group_chats", null, null)
            writableDatabase.delete("outbox", null, null)
        }
    }
}
