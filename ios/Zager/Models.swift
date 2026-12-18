import Foundation
import SwiftUI

enum MessageType: String, Codable {
    case text = "TEXT"
    case image = "IMAGE"
    case video = "VIDEO"
    case audio = "AUDIO"
    case file = "FILE"
    case call = "CALL"
    case system = "SYSTEM"

    init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        self = MessageType(rawValue: raw.uppercased()) ?? .text
    }
}

enum AccentPreset: String, CaseIterable, Identifiable {
    case cyan, violet, emerald, amber, rose, blue

    var id: String { rawValue }

    var labelVi: String {
        switch self {
        case .cyan: return "Xanh Ngọc"
        case .violet: return "Tím Khói"
        case .emerald: return "Xanh Lá"
        case .amber: return "Hổ Phách"
        case .rose: return "Hồng San Hô"
        case .blue: return "Xanh Dương"
        }
    }

    var colorHex: Int64 {
        switch self {
        case .cyan: return 0xFF22D3EE
        case .violet: return 0xFFA78BFA
        case .emerald: return 0xFF34D399
        case .amber: return 0xFFFBBF24
        case .rose: return 0xFFFB7185
        case .blue: return 0xFF60A5FA
        }
    }

    var color: Color { Color(hex: colorHex) }

    static func fromKey(_ key: String?) -> AccentPreset {
        AccentPreset(rawValue: key ?? "") ?? .cyan
    }
}

enum ChatFontSizeOption: String, CaseIterable, Identifiable {
    case small, medium, large
    var id: String { rawValue }

    var labelVi: String {
        switch self {
        case .small: return "Nhỏ"
        case .medium: return "Vừa"
        case .large: return "Lớn"
        }
    }

    var pointSize: CGFloat {
        switch self {
        case .small: return 13.5
        case .medium: return 15.5
        case .large: return 17.5
        }
    }
}

struct MessageReaction: Codable, Hashable {
    let userId: String
    let emoji: String
}

struct UserAccount: Codable, Identifiable, Equatable {
    let id: String
    let username: String
    var displayName: String
    var bio: String
    var avatarColor: Int64
    let createdAt: Int64
    var avatarFileId: String?
    var lastSeenAt: Int64?

    enum CodingKeys: String, CodingKey {
        case id, username, displayName, bio, avatarColor, createdAt, avatarFileId, lastSeenAt
    }

    init(
        id: String,
        username: String,
        displayName: String,
        bio: String,
        avatarColor: Int64,
        createdAt: Int64,
        avatarFileId: String? = nil,
        lastSeenAt: Int64? = nil
    ) {
        self.id = id
        self.username = username
        self.displayName = displayName
        self.bio = bio
        self.avatarColor = avatarColor
        self.createdAt = createdAt
        self.avatarFileId = avatarFileId
        self.lastSeenAt = lastSeenAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        username = (try? c.decode(String.self, forKey: .username)) ?? ""
        displayName = (try? c.decode(String.self, forKey: .displayName)) ?? username
        bio = (try? c.decode(String.self, forKey: .bio)) ?? ""
        avatarColor = (try? c.decodeFlexibleInt64(forKey: .avatarColor)) ?? 0xFF22D3EE
        createdAt = (try? c.decodeFlexibleInt64(forKey: .createdAt)) ?? 0
        avatarFileId = (try? c.decodeIfPresent(String.self, forKey: .avatarFileId)).nilIfBlank
        lastSeenAt = try? c.decodeFlexibleInt64(forKey: .lastSeenAt)
    }
}

struct Friend: Codable, Identifiable, Equatable {
    let id: String
    let username: String
    var displayName: String
    var bio: String
    var avatarColor: Int64
    var isOnline: Bool
    var lastMessage: String
    var lastMessageTime: Int64
    var unreadCount: Int
    var lastMessageType: MessageType
    var muted: Bool
    var pinned: Bool
    var nickname: String?
    var avatarFileId: String?
    var lastSeenAt: Int64?

    var effectiveDisplayName: String {
        if let nick = nickname?.trimmingCharacters(in: .whitespacesAndNewlines), !nick.isEmpty {
            return nick
        }
        return displayName
    }

    enum CodingKeys: String, CodingKey {
        case id, username, displayName, bio, avatarColor, isOnline, lastMessage, lastMessageTime
        case unreadCount, lastMessageType, muted, pinned, nickname, avatarFileId, lastSeenAt
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        username = (try? c.decode(String.self, forKey: .username)) ?? ""
        displayName = (try? c.decode(String.self, forKey: .displayName)) ?? username
        bio = (try? c.decode(String.self, forKey: .bio)) ?? ""
        avatarColor = (try? c.decodeFlexibleInt64(forKey: .avatarColor)) ?? 0xFF22D3EE
        isOnline = (try? c.decode(Bool.self, forKey: .isOnline)) ?? false
        lastMessage = (try? c.decode(String.self, forKey: .lastMessage)) ?? "Bắt đầu cuộc trò chuyện trên Zager"
        lastMessageTime = (try? c.decodeFlexibleInt64(forKey: .lastMessageTime)) ?? 0
        unreadCount = (try? c.decode(Int.self, forKey: .unreadCount)) ?? 0
        lastMessageType = (try? c.decode(MessageType.self, forKey: .lastMessageType)) ?? .text
        muted = (try? c.decode(Bool.self, forKey: .muted)) ?? false
        pinned = (try? c.decode(Bool.self, forKey: .pinned)) ?? false
        nickname = (try? c.decodeIfPresent(String.self, forKey: .nickname)).nilIfBlank
        avatarFileId = (try? c.decodeIfPresent(String.self, forKey: .avatarFileId)).nilIfBlank
        lastSeenAt = try? c.decodeFlexibleInt64(forKey: .lastSeenAt)
    }
}

struct ChatPreferences: Codable, Equatable {
    var muted: Bool = false
    var pinned: Bool = false
    var unread: Bool = false
    var nickname: String = ""
    var myNickname: String = ""
    var wallpaper: String = ""
    var accentColor: Int64? = nil
    var notificationSound: String = "default"
    var hidePreview: Bool = false

    init(
        muted: Bool = false,
        pinned: Bool = false,
        unread: Bool = false,
        nickname: String = "",
        myNickname: String = "",
        wallpaper: String = "",
        accentColor: Int64? = nil,
        notificationSound: String = "default",
        hidePreview: Bool = false
    ) {
        self.muted = muted
        self.pinned = pinned
        self.unread = unread
        self.nickname = nickname
        self.myNickname = myNickname
        self.wallpaper = wallpaper
        self.accentColor = accentColor
        self.notificationSound = notificationSound
        self.hidePreview = hidePreview
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        muted = (try? c.decode(Bool.self, forKey: .muted)) ?? false
        pinned = (try? c.decode(Bool.self, forKey: .pinned)) ?? false
        unread = (try? c.decode(Bool.self, forKey: .unread)) ?? false
        nickname = (try? c.decodeIfPresent(String.self, forKey: .nickname)) ?? ""
        myNickname = (try? c.decodeIfPresent(String.self, forKey: .myNickname)) ?? ""
        wallpaper = (try? c.decodeIfPresent(String.self, forKey: .wallpaper)) ?? ""
        accentColor = try? c.decodeFlexibleInt64(forKey: .accentColor)
        notificationSound = (try? c.decodeIfPresent(String.self, forKey: .notificationSound)) ?? "default"
        hidePreview = (try? c.decode(Bool.self, forKey: .hidePreview)) ?? false
    }
}

struct SearchUserResult: Codable, Identifiable {
    let id: String
    let username: String
    let displayName: String
    let bio: String
    let avatarColor: Int64
    let isOnline: Bool
    let isFriend: Bool
    let avatarFileId: String?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        username = (try? c.decode(String.self, forKey: .username)) ?? ""
        displayName = (try? c.decode(String.self, forKey: .displayName)) ?? username
        bio = (try? c.decode(String.self, forKey: .bio)) ?? ""
        avatarColor = (try? c.decodeFlexibleInt64(forKey: .avatarColor)) ?? 0xFF22D3EE
        isOnline = (try? c.decode(Bool.self, forKey: .isOnline)) ?? false
        isFriend = (try? c.decode(Bool.self, forKey: .isFriend)) ?? false
        avatarFileId = (try? c.decodeIfPresent(String.self, forKey: .avatarFileId)).nilIfBlank
    }
}

struct ChatMessage: Codable, Identifiable, Equatable {
    let id: String
    let fromUserId: String
    let toUserId: String
    let type: MessageType
    var content: String
    var fileId: String?
    var fileName: String?
    var fileSizeBytes: Int64
    var mimeType: String?
    let timestamp: Int64
    var status: String
    var replyToMessageId: String?
    var editedAt: Int64?
    var isDeleted: Bool
    var reactions: [MessageReaction]
    var isPinned: Bool

    enum CodingKeys: String, CodingKey {
        case id, fromUserId, toUserId, type, content, fileId, fileName, fileSizeBytes
        case mimeType, timestamp, status, replyToMessageId, editedAt, isDeleted, reactions, isPinned
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        fromUserId = (try? c.decode(String.self, forKey: .fromUserId)) ?? ""
        toUserId = (try? c.decode(String.self, forKey: .toUserId)) ?? ""
        type = (try? c.decode(MessageType.self, forKey: .type)) ?? .text
        content = (try? c.decode(String.self, forKey: .content)) ?? ""
        fileId = (try? c.decodeIfPresent(String.self, forKey: .fileId)).nilIfBlank
        fileName = (try? c.decodeIfPresent(String.self, forKey: .fileName)).nilIfBlank
        fileSizeBytes = (try? c.decodeFlexibleInt64(forKey: .fileSizeBytes)) ?? 0
        mimeType = (try? c.decodeIfPresent(String.self, forKey: .mimeType)).nilIfBlank
        timestamp = (try? c.decodeFlexibleInt64(forKey: .timestamp)) ?? 0
        status = (try? c.decode(String.self, forKey: .status)) ?? "SENT"
        replyToMessageId = (try? c.decodeIfPresent(String.self, forKey: .replyToMessageId)).nilIfBlank
        editedAt = try? c.decodeFlexibleInt64(forKey: .editedAt)
        isDeleted = (try? c.decode(Bool.self, forKey: .isDeleted)) ?? false
        reactions = (try? c.decode([MessageReaction].self, forKey: .reactions)) ?? []
        isPinned = (try? c.decode(Bool.self, forKey: .isPinned)) ?? false
    }
}

struct GroupMember: Codable, Identifiable, Equatable {
    let id: String
    let username: String
    let displayName: String
    var role: String
    var avatarFileId: String?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        username = (try? c.decode(String.self, forKey: .username)) ?? ""
        displayName = (try? c.decode(String.self, forKey: .displayName)) ?? username
        role = (try? c.decode(String.self, forKey: .role)) ?? "MEMBER"
        avatarFileId = (try? c.decodeIfPresent(String.self, forKey: .avatarFileId)).nilIfBlank
    }
}

struct GroupInfo: Codable, Identifiable, Equatable {
    let id: String
    var name: String
    let ownerId: String
    let createdAt: Int64
    var members: [GroupMember]
    var avatarFileId: String?
    var allowMemberInfoEdit: Bool
    var infoEditUserIds: [String]
    var lastMessage: String
    var lastMessageTime: Int64
    var lastMessageType: MessageType
    var pinned: Bool
    var muted: Bool
    var wallpaper: String
    var accentColor: Int64?

    func canEditInfo(userId: String) -> Bool {
        if ownerId == userId { return true }
        if members.contains(where: { $0.id == userId && ($0.role == "ADMIN" || $0.role == "OWNER") }) { return true }
        if allowMemberInfoEdit { return true }
        return infoEditUserIds.contains(userId)
    }

    func isAdmin(userId: String) -> Bool {
        ownerId == userId || members.contains(where: { $0.id == userId && ($0.role == "ADMIN" || $0.role == "OWNER") })
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = (try? c.decode(String.self, forKey: .name)) ?? "Nhóm"
        ownerId = (try? c.decode(String.self, forKey: .ownerId)) ?? ""
        createdAt = (try? c.decodeFlexibleInt64(forKey: .createdAt)) ?? 0
        members = (try? c.decode([GroupMember].self, forKey: .members)) ?? []
        avatarFileId = (try? c.decodeIfPresent(String.self, forKey: .avatarFileId)).nilIfBlank
        allowMemberInfoEdit = (try? c.decode(Bool.self, forKey: .allowMemberInfoEdit)) ?? true
        infoEditUserIds = (try? c.decode([String].self, forKey: .infoEditUserIds)) ?? []
        lastMessage = (try? c.decode(String.self, forKey: .lastMessage)) ?? ""
        lastMessageTime = (try? c.decodeFlexibleInt64(forKey: .lastMessageTime)) ?? createdAt
        lastMessageType = (try? c.decode(MessageType.self, forKey: .lastMessageType)) ?? .text
        pinned = (try? c.decode(Bool.self, forKey: .pinned)) ?? false
        muted = (try? c.decode(Bool.self, forKey: .muted)) ?? false
        wallpaper = (try? c.decode(String.self, forKey: .wallpaper)) ?? ""
        accentColor = try? c.decodeFlexibleInt64(forKey: .accentColor)
    }
}

struct GroupChatMessage: Codable, Identifiable, Equatable {
    let id: String
    let groupId: String
    let fromUserId: String
    var senderName: String
    let type: MessageType
    var content: String
    var fileId: String?
    var fileName: String?
    var fileSizeBytes: Int64
    var mimeType: String?
    let timestamp: Int64
    var replyToMessageId: String?
    var editedAt: Int64?
    var isDeleted: Bool
    var reactions: [MessageReaction]
    var isPinned: Bool
    var senderAvatarFileId: String?

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        groupId = (try? c.decode(String.self, forKey: .groupId)) ?? ""
        fromUserId = (try? c.decode(String.self, forKey: .fromUserId)) ?? ""
        senderName = (try? c.decode(String.self, forKey: .senderName)) ?? "Thành viên"
        type = (try? c.decode(MessageType.self, forKey: .type)) ?? .text
        content = (try? c.decode(String.self, forKey: .content)) ?? ""
        fileId = (try? c.decodeIfPresent(String.self, forKey: .fileId)).nilIfBlank
        fileName = (try? c.decodeIfPresent(String.self, forKey: .fileName)).nilIfBlank
        fileSizeBytes = (try? c.decodeFlexibleInt64(forKey: .fileSizeBytes)) ?? 0
        mimeType = (try? c.decodeIfPresent(String.self, forKey: .mimeType)).nilIfBlank
        timestamp = (try? c.decodeFlexibleInt64(forKey: .timestamp)) ?? 0
        replyToMessageId = (try? c.decodeIfPresent(String.self, forKey: .replyToMessageId)).nilIfBlank
        editedAt = try? c.decodeFlexibleInt64(forKey: .editedAt)
        isDeleted = (try? c.decode(Bool.self, forKey: .isDeleted)) ?? false
        reactions = (try? c.decode([MessageReaction].self, forKey: .reactions)) ?? []
        isPinned = (try? c.decode(Bool.self, forKey: .isPinned)) ?? false
        senderAvatarFileId = (try? c.decodeIfPresent(String.self, forKey: .senderAvatarFileId)).nilIfBlank
    }
}

struct UploadedFileResult {
    let fileId: String
    let fileName: String
    let mimeType: String
    let sizeBytes: Int64
}

struct GalleryMediaItem: Identifiable {
    let id: String
    let type: MessageType
    let fileId: String
    let fileName: String
    let fileSizeBytes: Int64
    let timestamp: Int64
}

enum ConversationItem: Identifiable {
    case direct(Friend)
    case group(GroupInfo)

    var id: String {
        switch self {
        case .direct(let f): return "dm_\(f.id)"
        case .group(let g): return "grp_\(g.id)"
        }
    }

    var pinned: Bool {
        switch self {
        case .direct(let f): return f.pinned
        case .group(let g): return g.pinned
        }
    }

    var lastMessageTime: Int64 {
        switch self {
        case .direct(let f): return f.lastMessageTime
        case .group(let g): return g.lastMessageTime
        }
    }
}

enum WallpaperPreset: String, CaseIterable, Identifiable {
    case none = ""
    case aurora = "aurora"
    case sunset = "sunset"
    case ocean = "ocean"
    case forest = "forest"
    case midnight = "midnight"
    case rose = "rose"

    var id: String { rawValue }

    var labelVi: String {
        switch self {
        case .none: return "Mặc định"
        case .aurora: return "Cực quang"
        case .sunset: return "Hoàng hôn"
        case .ocean: return "Đại dương"
        case .forest: return "Rừng xanh"
        case .midnight: return "Đêm sâu"
        case .rose: return "Hoa hồng"
        }
    }
}

enum RealtimeEvent {
    case newMessage(message: ChatMessage, senderName: String)
    case friendAdded(Friend)
    case presence(userId: String, isOnline: Bool, lastSeenAt: Int64?)
    case typing(userId: String, isTyping: Bool)
    case messageStatus(messageId: String, status: String)
    case messageMutation(messageId: String, event: String, content: String)
    case messageReaction(messageId: String, userId: String, emoji: String)
    case messagePinChanged(messageId: String, pinned: Bool)
    case groupMessage(message: GroupChatMessage, senderName: String)
    case groupMessageMutation(groupId: String, messageId: String, action: String, content: String)
    case groupMessageReaction(groupId: String, messageId: String, userId: String, emoji: String)
    case groupMessagePinChanged(groupId: String, messageId: String, pinned: Bool)
    case chatNicknameUpdated(friendId: String, targetUserId: String, nickname: String)
    case userUpdated(UserAccount)
    case groupsChanged
}

// MARK: - Helpers

extension Optional where Wrapped == String {
    var nilIfBlank: String? {
        guard let s = self?.trimmingCharacters(in: .whitespacesAndNewlines), !s.isEmpty, s != "null" else {
            return nil
        }
        return s
    }
}

extension KeyedDecodingContainer {
    func decodeFlexibleInt64(forKey key: Key) throws -> Int64? {
        if let v = try? decodeIfPresent(Int64.self, forKey: key) { return v }
        if let d = try? decodeIfPresent(Double.self, forKey: key) { return Int64(d) }
        if let s = try? decodeIfPresent(String.self, forKey: key), let v = Int64(s) { return v }
        return nil
    }
}

extension Color {
    init(hex: Int64) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(red: r, green: g, blue: b)
    }

    init?(hexString: String) {
        var clean = hexString.trimmingCharacters(in: .whitespacesAndNewlines)
        if clean.hasPrefix("#") { clean.removeFirst() }
        guard clean.count == 6, let val = Int64(clean, radix: 16) else { return nil }
        self.init(hex: val)
    }
}

enum ZagerFormatters {
    private static let hmFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "HH:mm"
        return df
    }()

    private static let dmFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "dd/MM"
        return df
    }()

    private static let dmyFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "dd/MM/yyyy"
        return df
    }()

    private static let urlDetector = try? NSRegularExpression(pattern: "https?://[^\\s<>\"']+", options: [])

    static func formatTimeShort(_ timestampMs: Int64) -> String {
        guard timestampMs > 0 else { return "" }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let diff = max(0, nowMs - timestampMs)
        if diff < 60_000 { return "Vừa xong" }
        if diff < 3_600_000 { return "\(diff / 60_000) phút" }
        let date = Date(timeIntervalSince1970: Double(timestampMs) / 1000.0)
        if diff < 86_400_000 { return hmFormatter.string(from: date) }
        return dmFormatter.string(from: date)
    }

    static func formatClockHm(_ timestampMs: Int64) -> String {
        let date = Date(timeIntervalSince1970: Double(timestampMs) / 1000.0)
        return hmFormatter.string(from: date)
    }

    static func formatDaySeparatorVi(_ timestampMs: Int64) -> String {
        let date = Date(timeIntervalSince1970: Double(timestampMs) / 1000.0)
        let cal = Calendar.current
        if cal.isDateInToday(date) { return "Hôm nay" }
        if cal.isDateInYesterday(date) { return "Hôm qua" }
        return dmyFormatter.string(from: date)
    }

    static func formatLastSeenVi(_ lastSeenAt: Int64?) -> String {
        guard let last = lastSeenAt, last > 0 else { return "Ngoại tuyến" }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let diffSec = max(0, (nowMs - last) / 1000)
        if diffSec < 60 { return "Vừa mới truy cập" }
        let mins = diffSec / 60
        if mins < 60 { return "Hoạt động \(mins) phút trước" }
        let hrs = mins / 60
        if hrs < 24 { return "Hoạt động \(hrs) giờ trước" }
        return "Hoạt động \(hrs / 24) ngày trước"
    }

    static func formatFileSize(_ bytes: Int64) -> String {
        let kb = 1024.0
        let mb = kb * 1024.0
        let gb = mb * 1024.0
        let b = Double(bytes)
        if b >= gb { return String(format: "%.2f GB", b / gb) }
        if b >= mb { return String(format: "%.1f MB", b / mb) }
        if b >= kb { return String(format: "%.1f KB", b / kb) }
        return "\(bytes) B"
    }

    static func extractURLs(from text: String) -> [String] {
        guard let regex = urlDetector else { return [] }
        let ns = text as NSString
        return regex.matches(in: text, range: NSRange(location: 0, length: ns.length)).map {
            ns.substring(with: $0.range)
        }
    }
}
