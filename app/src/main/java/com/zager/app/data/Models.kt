package com.zager.app.data

enum class MessageType {
    TEXT,
    IMAGE,
    VIDEO,
    AUDIO,
    FILE,
    CALL,
    SYSTEM
}

enum class AccentPreset(
    val key: String,
    val labelVi: String,
    val colorHex: Long
) {
    CYAN("cyan", "Xanh Ngọc", 0xFF22D3EE),
    VIOLET("violet", "Tím Khói", 0xFFA78BFA),
    EMERALD("emerald", "Xanh Lá", 0xFF34D399),
    AMBER("amber", "Hổ Phách", 0xFFFBBF24),
    ROSE("rose", "Hồng San Hô", 0xFFFB7185),
    BLUE("blue", "Xanh Dương", 0xFF60A5FA);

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

data class ReminderItem(
    val id: Long,
    val title: String,
    val note: String,
    val triggerTimeMillis: Long,
    val isDone: Boolean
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
    val updateUrl: String = "",
    val updateMessage: String = ""
)
