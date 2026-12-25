package com.zager.app.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lightweight zero-dependency offline SQLite cache (friends + last 120 messages per chat)
 * for instant 0ms rendering when reopening Zager and fewer Cloudflare Worker reads.
 */
class ZagerLocalDb(context: Context) : SQLiteOpenHelper(context, "zager_offline_cache.db", null, 1) {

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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS cached_friends")
        db.execSQL("DROP TABLE IF EXISTS cached_chats")
        onCreate(db)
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

    fun clearAll() {
        runCatching {
            writableDatabase.delete("cached_friends", null, null)
            writableDatabase.delete("cached_chats", null, null)
        }
    }
}
