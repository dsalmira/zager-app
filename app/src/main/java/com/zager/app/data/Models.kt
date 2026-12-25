package com.zager.app.data

enum class MessageType {
    TEXT,
    IMAGE,
    VIDEO,
    AUDIO,
    FILE,
    CALL,
    SYSTEM,
    GAME_RESULT
}

enum class ZagerThemeMode(
    val key: String,
    val labelVi: String
) {
    DARK_NAVY("navy", "Tối Navy"),
    OLED_BLACK("oled", "OLED Đen"),
    LIGHT("light", "Sáng");

    val isDark: Boolean get() = this != LIGHT

    companion object {
        fun fromKey(key: String?, fallbackDark: Boolean = true): ZagerThemeMode =
            entries.firstOrNull { it.key == key }
                ?: if (fallbackDark) DARK_NAVY else LIGHT
    }
}

enum class AccentPreset(
    val key: String,
    val labelVi: String,
    val colorHex: Long,
    val gradientEndHex: Long,
    val lightTextHex: Long
) {
    CYAN("cyan", "Xanh Ngọc", 0xFF22D3EE, 0xFF3B82F6, 0xFF0E7490),
    VIOLET("violet", "Tím Khói", 0xFFA78BFA, 0xFFEC4899, 0xFF6D28D9),
    EMERALD("emerald", "Xanh Lá", 0xFF34D399, 0xFF06B6D4, 0xFF047857),
    AMBER("amber", "Hổ Phách", 0xFFFBBF24, 0xFFF97316, 0xFFB45309),
    ROSE("rose", "Hồng San Hô", 0xFFFB7185, 0xFFA855F7, 0xFFBE123C),
    BLUE("blue", "Xanh Dương", 0xFF60A5FA, 0xFF22D3EE, 0xFF1D4ED8);

    companion object {
        fun fromKey(key: String?): AccentPreset =
            entries.firstOrNull { it.key == key } ?: CYAN
    }
}

data class UserAccount(
    val id: String,
    val username: String,
    val displayName: String,
    val bio: String,
    val avatarColor: Long,
    val createdAt: Long,
    val avatarFileId: String? = null,
    val lastSeenAt: Long? = null
)

data class Friend(
    val id: String,
    val username: String,
    val displayName: String,
    val bio: String,
    val avatarColor: Long,
    val isOnline: Boolean,
    val lastMessage: String,
    val lastMessageTime: Long,
    val unreadCount: Int = 0,
    val lastMessageType: MessageType = MessageType.TEXT,
    val muted: Boolean = false,
    val pinned: Boolean = false,
    val nickname: String? = null,
    val avatarFileId: String? = null,
    val lastSeenAt: Long? = null
)

data class ChatPreferences(
    val muted: Boolean = false,
    val pinned: Boolean = false,
    val unread: Boolean = false,
    val nickname: String = "",
    val myNickname: String = "",
    val wallpaper: String = "",
    val accentColor: Long? = null,
    val notificationSound: String = "default",
    val hidePreview: Boolean = false
)

data class PrivacySettings(val searchable: Boolean = true, val allowFriendAdd: Boolean = true)

data class CallHistoryItem(
    val id: String,
    val peerId: String,
    val peerUsername: String,
    val peerName: String,
    val isVideo: Boolean,
    val direction: String,
    val outcome: String,
    val durationSeconds: Long,
    val startedAt: Long,
    val endedAt: Long
)

data class StoredFileItem(val id: String, val fileName: String, val mimeType: String, val sizeBytes: Long, val createdAt: Long)

data class DeviceSession(val id: String, val deviceName: String, val createdAt: Long, val lastSeen: Long, val current: Boolean)
data class BlockedUser(val id: String, val username: String, val displayName: String)

data class SearchUserResult(
    val id: String,
    val username: String,
    val displayName: String,
    val bio: String,
    val avatarColor: Long,
    val isOnline: Boolean,
    val isFriend: Boolean,
    val avatarFileId: String? = null
)

data class MessageReaction(
    val userId: String,
    val emoji: String
)

data class ChatMessage(
    val id: String,
    val fromUserId: String,
    val toUserId: String,
    val type: MessageType,
    val content: String,
    val fileId: String? = null,
    val thumbFileId: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long = 0L,
    val mimeType: String? = null,
    val timestamp: Long,
    val status: String = "SENT",
    val replyToMessageId: String? = null,
    val editedAt: Long? = null,
    val isDeleted: Boolean = false,
    val reactions: List<MessageReaction> = emptyList(),
    val isPinned: Boolean = false
)

data class GroupMember(
    val id: String,
    val username: String,
    val displayName: String,
    val role: String,
    val avatarFileId: String? = null
)

data class GroupInfo(
    val id: String,
    val name: String,
    val ownerId: String,
    val createdAt: Long,
    val members: List<GroupMember>,
    val avatarFileId: String? = null,
    val allowMemberInfoEdit: Boolean = true,
    val infoEditUserIds: List<String> = emptyList(),
    val lastMessage: String = "",
    val lastMessageTime: Long = createdAt,
    val lastMessageType: MessageType = MessageType.TEXT,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val wallpaper: String = "",
    val accentColor: Long? = null
)

data class GroupChatMessage(
    val id: String,
    val groupId: String,
    val fromUserId: String,
    val senderName: String,
    val type: MessageType,
    val content: String,
    val fileId: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long = 0,
    val mimeType: String? = null,
    val timestamp: Long,
    val replyToMessageId: String? = null,
    val editedAt: Long? = null,
    val isDeleted: Boolean = false,
    val reactions: List<MessageReaction> = emptyList(),
    val isPinned: Boolean = false,
    val senderAvatarFileId: String? = null
)

data class IncomingCallOffer(
    val callId: String,
    val fromUserId: String,
    val fromDisplayName: String,
    val isVideo: Boolean
)

data class IncomingP2PFileOffer(
    val transferId: String,
    val fromUserId: String,
    val fromDisplayName: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val mimeType: String
)

data class SystemBroadcast(
    val id: String,
    val title: String,
    val message: String,
    val level: String = "info",
    val createdAt: Long = 0L
)

data class ServerAppConfig(
    val maintenanceEnabled: Boolean = false,
    val maintenanceMessage: String = "",
    val allowRegistration: Boolean = true,
    val minVersionCode: Int = 0,
    val latestVersionCode: Int = 0,
    val latestVersionName: String = "",
    val forceUpdate: Boolean = false,
    val updateUrl: String = "",
    val updateSha256: String = "",
    val updateMessage: String = ""
)

data class ReactionEntry(
    val userId: String,
    val displayName: String,
    val avatarColor: Long,
    val avatarFileId: String? = null,
    val emoji: String,
    val createdAt: Long
)

data class UserNote(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarColor: Long,
    val avatarFileId: String? = null,
    val text: String,
    val musicTitle: String = "",
    val musicArtist: String = "",
    val musicPreviewUrl: String = "",
    val musicArtworkUrl: String = "",
    val updatedAt: Long,
    val expiresAt: Long,
    val myReaction: String? = null,
    val reactions: List<ReactionEntry> = emptyList()
)

data class MusicTrack(
    val id: String,
    val title: String,
    val artist: String,
    val artworkUrl: String = "",
    val previewUrl: String = "",
    val sourceType: String = "itunes",
    val youtubeId: String = "",
    val fileId: String = "",
    val durationSec: Int = 0,
    val votes: List<String> = emptyList(),
    val addedBy: String = ""
)

data class ListenListener(
    val userId: String,
    val displayName: String,
    val avatarFileId: String? = null
)

data class ListenPlaylist(
    val id: String,
    val name: String,
    val tracks: List<MusicTrack> = emptyList(),
    val updatedAt: Long = 0L
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class LyricsResult(
    val syncedLines: List<LyricLine> = emptyList(),
    val plainLyrics: String = "",
    val trackName: String = "",
    val artistName: String = ""
)

data class PersonalSticker(
    val id: String,
    val fileId: String,
    val label: String,
    val createdAt: Long
)

data class ChatFolder(
    val id: String,
    val name: String,
    val targets: List<String>,
    val createdAt: Long
)

data class ScheduledMessageItem(
    val id: String,
    val targetKind: String,
    val targetId: String,
    val content: String,
    val sendAt: Long,
    val status: String
)

data class GroupPollOption(
    val index: Int,
    val text: String,
    val voterIds: List<String>
)

data class GroupPoll(
    val id: String,
    val groupId: String,
    val creatorId: String,
    val creatorName: String,
    val question: String,
    val multiSelect: Boolean,
    val createdAt: Long,
    val options: List<GroupPollOption>
)

data class GroupReadReceipt(
    val userId: String,
    val displayName: String,
    val avatarFileId: String? = null,
    val lastReadAt: Long
)

data class ProfilePostComment(
    val id: String,
    val userId: String,
    val displayName: String,
    val avatarColor: Long,
    val avatarFileId: String? = null,
    val content: String,
    val createdAt: Long
)

data class ProfilePost(
    val id: String,
    val userId: String,
    val mediaType: String,
    val fileId: String,
    val thumbFileId: String? = null,
    val caption: String,
    val createdAt: Long,
    val likeCount: Int,
    val likedByMe: Boolean,
    val comments: List<ProfilePostComment>
)

data class StoryViewer(
    val userId: String,
    val displayName: String,
    val avatarColor: Long,
    val avatarFileId: String? = null,
    val viewedAt: Long
)

data class StoryItem(
    val id: String,
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarColor: Long,
    val avatarFileId: String? = null,
    val mediaType: String,
    val fileId: String,
    val thumbFileId: String? = null,
    val caption: String,
    val musicTitle: String = "",
    val musicArtist: String = "",
    val musicPreviewUrl: String = "",
    val musicArtworkUrl: String = "",
    val createdAt: Long,
    val expiresAt: Long,
    val viewCount: Int,
    val viewedByMe: Boolean,
    val viewers: List<StoryViewer> = emptyList(),
    val myReaction: String? = null,
    val reactions: List<ReactionEntry> = emptyList()
)

data class ListenTogetherState(
    val roomKey: String = "",
    val friendId: String? = null,
    val groupId: String? = null,
    val hostUserId: String = "",
    val hostName: String = "",
    val hostOnly: Boolean = false,
    val loopMode: String = "off",
    val shuffle: Boolean = false,
    val currentTrack: MusicTrack,
    val queue: List<MusicTrack> = emptyList(),
    val listeners: List<ListenListener> = emptyList(),
    val isPlaying: Boolean = true,
    val positionMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
    val joined: Boolean = true,
    val showMv: Boolean = false
)

data class FeedPost(
    val id: String,
    val userId: String,
    val authorName: String,
    val authorUsername: String,
    val authorAvatarColor: Long,
    val authorAvatarFileId: String? = null,
    val mediaType: String,
    val fileId: String,
    val thumbFileId: String? = null,
    val caption: String,
    val createdAt: Long,
    val likeCount: Int,
    val likedByMe: Boolean,
    val comments: List<ProfilePostComment> = emptyList()
)

data class UserProfileWall(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarColor: Long,
    val avatarFileId: String? = null,
    val isOnline: Boolean,
    val lastSeenAt: Long,
    val bio: String,
    val coverFileId: String? = null,
    val friendCount: Int,
    val postCount: Int,
    val isFriend: Boolean,
    val posts: List<ProfilePost>
)

data class AddFriendResult(
    val status: String, // "PENDING" | "FRIENDS"
    val friend: Friend? = null,
    val requestId: String? = null,
    val message: String = ""
)

data class FriendRequestItem(
    val id: String,
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarColor: Long,
    val avatarFileId: String? = null,
    val direction: String, // "INCOMING" | "OUTGOING"
    val status: String,
    val createdAt: Long
)

data class NotificationItem(
    val id: String,
    val type: String, // FRIEND_REQUEST | FRIEND_ACCEPTED | NEW_POST | POST_LIKE | POST_COMMENT | NEW_STORY
    val targetId: String? = null,
    val body: String,
    val isRead: Boolean,
    val createdAt: Long,
    val actorId: String,
    val actorUsername: String,
    val actorName: String,
    val actorAvatarColor: Long,
    val actorAvatarFileId: String? = null,
    val requestStatus: String? = null
)

data class GameResultScoreItem(
    val userId: String,
    val name: String,
    val score: Int,
    val won: Boolean
)

data class GameResultCardData(
    val activity: String,
    val title: String,
    val summary: String,
    val winnerId: String?,
    val winnerName: String?,
    val scores: List<GameResultScoreItem>,
    val rematchJson: String
)

fun parseGameResultCard(rawContent: String): GameResultCardData {
    return runCatching {
        val o = org.json.JSONObject(rawContent)
        val arr = o.optJSONArray("scores") ?: org.json.JSONArray()
        val scores = (0 until arr.length()).mapNotNull { i ->
            val s = arr.optJSONObject(i) ?: return@mapNotNull null
            GameResultScoreItem(
                userId = s.optString("userId"),
                name = s.optString("name", "Thành viên"),
                score = s.optInt("score", 0),
                won = s.optBoolean("won", false)
            )
        }
        val rem = o.optJSONObject("rematch")?.toString() ?: org.json.JSONObject().put("activity", o.optString("activity")).toString()
        GameResultCardData(
            activity = o.optString("activity"),
            title = o.optString("title", "Hoạt động"),
            summary = o.optString("summary", "Đã hoàn thành"),
            winnerId = o.optString("winnerId").takeIf { it.isNotBlank() && it != "null" },
            winnerName = o.optString("winnerName").takeIf { it.isNotBlank() && it != "null" },
            scores = scores,
            rematchJson = rem
        )
    }.getOrElse {
        GameResultCardData("", "Hoạt động", rawContent.ifBlank { "Kết quả trò chơi" }, null, null, emptyList(), "{}")
    }
}

data class ActivityWheelPreset(
    val id: String,
    val label: String,
    val options: List<String>
)

data class ActivityLeaderboardPlayer(
    val userId: String,
    val displayName: String,
    val avatarFileId: String? = null,
    val avatarColor: Long = 0xFF22D3EE,
    val wins: Int,
    val games: Int,
    val points: Int,
    val currentStreak: Int
)

data class ActivityRecentMatch(
    val id: String,
    val activity: String,
    val title: String,
    val summary: String,
    val createdAt: Long
)

data class ActivityLeaderboardResult(
    val roomKey: String,
    val totalGames: Int,
    val players: List<ActivityLeaderboardPlayer>,
    val recent: List<ActivityRecentMatch>
)
