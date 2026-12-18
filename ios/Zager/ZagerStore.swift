import Foundation
import SwiftUI

@MainActor
final class ZagerStore: ObservableObject {
    let api = ZagerAPIClient()

    @Published var restoringSession = true
    @Published var authToken: String?
    @Published var currentUser: UserAccount?

    @Published var friends: [Friend] = []
    @Published var groups: [GroupInfo] = []
    @Published var wsConnected = false
    @Published var typingUsers: Set<String> = []

    @Published var activeChatFriendId: String?
    @Published var chatMessages: [ChatMessage] = []
    @Published var activeDmPrefs = ChatPreferences()

    @Published var activeGroupId: String?
    @Published var groupMessages: [GroupChatMessage] = []

    @Published var uploadProgress: Double?
    @Published var transferStatusText: String?
    @Published var alertMessage: String?

    @Published var darkMode: Bool {
        didSet { UserDefaults.standard.set(darkMode, forKey: "zager_dark_mode") }
    }
    @Published var accentPreset: AccentPreset {
        didSet { UserDefaults.standard.set(accentPreset.rawValue, forKey: "zager_accent") }
    }
    @Published var chatFontSize: ChatFontSizeOption {
        didSet { UserDefaults.standard.set(chatFontSize.rawValue, forKey: "zager_font_size") }
    }

    init() {
        let ud = UserDefaults.standard
        if ud.object(forKey: "zager_dark_mode") == nil {
            self.darkMode = true
        } else {
            self.darkMode = ud.bool(forKey: "zager_dark_mode")
        }
        self.accentPreset = AccentPreset.fromKey(ud.string(forKey: "zager_accent"))
        self.chatFontSize = ChatFontSizeOption(rawValue: ud.string(forKey: "zager_font_size") ?? "") ?? .medium

        Task {
            await restoreSession()
        }
    }

    func fileURL(_ fileId: String?) -> URL? {
        guard let fileId, !fileId.isEmpty else { return nil }
        return api.fileURL(fileId: fileId, token: authToken)
    }

    func restoreSession() async {
        defer { restoringSession = false }
        guard let savedToken = UserDefaults.standard.string(forKey: "zager_auth_token"),
              !savedToken.isEmpty else { return }
        do {
            let user = try await api.getMe(token: savedToken)
            self.authToken = savedToken
            self.currentUser = user
            startWebSocket(token: savedToken)
            await refreshAll()
        } catch {
            UserDefaults.standard.removeObject(forKey: "zager_auth_token")
        }
    }

    func login(username: String, password: String) async -> String? {
        do {
            let (token, user) = try await api.login(username: username.trimmingCharacters(in: .whitespacesAndNewlines), password: password)
            applyAuthenticated(token: token, user: user)
            return nil
        } catch {
            return error.localizedDescription
        }
    }

    func register(username: String, displayName: String, password: String, bio: String) async -> String? {
        do {
            let (token, user) = try await api.register(
                username: username.trimmingCharacters(in: .whitespacesAndNewlines),
                displayName: displayName.trimmingCharacters(in: .whitespacesAndNewlines),
                password: password,
                bio: bio.trimmingCharacters(in: .whitespacesAndNewlines),
                avatarColor: accentPreset.colorHex
            )
            applyAuthenticated(token: token, user: user)
            return nil
        } catch {
            return error.localizedDescription
        }
    }

    private func applyAuthenticated(token: String, user: UserAccount) {
        UserDefaults.standard.set(token, forKey: "zager_auth_token")
        self.authToken = token
        self.currentUser = user
        startWebSocket(token: token)
        Task { await refreshAll() }
    }

    func logout() {
        api.disconnectWebSocket()
        UserDefaults.standard.removeObject(forKey: "zager_auth_token")
        authToken = nil
        currentUser = nil
        friends = []
        groups = []
        chatMessages = []
        groupMessages = []
        activeChatFriendId = nil
        activeGroupId = nil
        typingUsers = []
    }

    private func startWebSocket(token: String) {
        api.connectWebSocket(
            token: token,
            onConnectionState: { [weak self] connected in
                Task { @MainActor in self?.wsConnected = connected }
            },
            onEvent: { [weak self] event in
                Task { @MainActor in self?.handleRealtimeEvent(event) }
            }
        )
    }

    func refreshAll() async {
        guard let tok = authToken else { return }
        async let friendsTask = api.getFriends(token: tok)
        async let groupsTask = api.getGroups(token: tok)
        if let loadedFriends = try? await friendsTask {
            let openPeer = activeChatFriendId
            friends = openPeer == nil ? loadedFriends : loadedFriends.map { f in
                if f.id == openPeer {
                    var copy = f
                    copy.unreadCount = 0
                    return copy
                }
                return f
            }
        }
        if let loadedGroups = try? await groupsTask {
            groups = loadedGroups
        }
    }

    // MARK: - Profile Avatar

    func uploadAndSetMyAvatar(imageData: Data) async {
        guard let tok = authToken else { return }
        do {
            uploadProgress = 0.05
            transferStatusText = "Đang tải ảnh đại diện..."
            let uploaded = try await api.uploadFileChunked(token: tok, data: imageData, fileName: "avatar.jpg", mimeType: "image/jpeg") { p in
                self.uploadProgress = p
            }
            let updated = try await api.updateMyAvatar(token: tok, avatarFileId: uploaded.fileId)
            currentUser = updated
            uploadProgress = nil
            transferStatusText = nil
            await refreshAll()
        } catch {
            uploadProgress = nil
            transferStatusText = nil
            alertMessage = error.localizedDescription
        }
    }

    func removeMyAvatar() async {
        guard let tok = authToken else { return }
        do {
            currentUser = try await api.updateMyAvatar(token: tok, avatarFileId: nil)
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    // MARK: - Direct Chat

    func openDirectChat(friendId: String) async {
        guard let tok = authToken else { return }
        let samePeer = activeChatFriendId == friendId
        activeChatFriendId = friendId
        if !samePeer {
            chatMessages = []
            activeDmPrefs = ChatPreferences()
        }
        // Optimistically zero unread badge immediately
        friends = friends.map { f in
            guard f.id == friendId else { return f }
            var c = f; c.unreadCount = 0; return c
        }
        if let prefs = try? await api.getChatPreferences(token: tok, friendId: friendId) {
            var cleared = prefs
            cleared.unread = false
            activeDmPrefs = cleared
            if prefs.unread {
                try? await api.updateChatPreferences(token: tok, friendId: friendId, prefs: cleared)
            }
        }
        if let loaded = try? await api.getMessages(token: tok, friendId: friendId) {
            let meId = currentUser?.id
            let unreadIncoming = loaded.filter { $0.toUserId == meId && $0.status != "READ" }
            for msg in unreadIncoming {
                try? await api.mutateMessage(token: tok, messageId: msg.id, action: "read")
            }
            chatMessages = loaded.map { m in
                if m.toUserId == meId {
                    var c = m; c.status = "READ"; return c
                }
                return m
            }
            await refreshAll()
        }
    }

    func closeDirectChat(friendId: String) {
        if activeChatFriendId == friendId {
            activeChatFriendId = nil
        }
        friends = friends.map { f in
            guard f.id == friendId else { return f }
            var c = f; c.unreadCount = 0; return c
        }
        Task { await refreshAll() }
    }

    func loadOlderDirectMessages(friendId: String) async {
        guard let tok = authToken, let oldest = chatMessages.first?.timestamp else { return }
        do {
            let older = try await api.getMessages(token: tok, friendId: friendId, before: oldest)
            let existing = Set(chatMessages.map(\.id))
            let merged = older.filter { !existing.contains($0.id) } + chatMessages
            chatMessages = merged
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func sendDirectText(toUserId: String, text: String, replyToId: String?) async {
        guard let tok = authToken else { return }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        do {
            let sent = try await api.sendMessage(token: tok, toUserId: toUserId, type: .text, content: trimmed, replyToMessageId: replyToId)
            if activeChatFriendId == toUserId, !chatMessages.contains(where: { $0.id == sent.id }) {
                chatMessages.append(sent)
            }
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func sendDirectMedia(toUserId: String, type: MessageType, data: Data, fileName: String, mimeType: String) async {
        guard let tok = authToken else { return }
        do {
            uploadProgress = 0.02
            transferStatusText = "Đang tải lên \(fileName)..."
            let up = try await api.uploadFileChunked(token: tok, data: data, fileName: fileName, mimeType: mimeType) { p in
                self.uploadProgress = p
            }
            let sent = try await api.sendMessage(
                token: tok,
                toUserId: toUserId,
                type: type,
                content: fileName,
                fileId: up.fileId,
                fileName: up.fileName,
                fileSizeBytes: up.sizeBytes,
                mimeType: up.mimeType
            )
            uploadProgress = nil
            transferStatusText = nil
            if activeChatFriendId == toUserId, !chatMessages.contains(where: { $0.id == sent.id }) {
                chatMessages.append(sent)
            }
            await refreshAll()
        } catch {
            uploadProgress = nil
            transferStatusText = nil
            alertMessage = error.localizedDescription
        }
    }

    func mutateDirectMessage(_ message: ChatMessage, action: String, value: String? = nil) async {
        guard let tok = authToken else { return }
        var payload: [String: Any] = [:]
        if action == "edit", let v = value { payload["content"] = v }
        if action == "react", let v = value { payload["emoji"] = v }
        do {
            try await api.mutateMessage(token: tok, messageId: message.id, action: action, payload: payload)
            let meId = currentUser?.id ?? ""
            chatMessages = chatMessages.map { m in
                guard m.id == message.id else { return m }
                var copy = m
                switch action {
                case "edit":
                    copy.content = value ?? copy.content
                    copy.editedAt = Int64(Date().timeIntervalSince1970 * 1000)
                case "delete":
                    copy.content = "[Tin nhắn đã thu hồi]"
                    copy.isDeleted = true
                case "pin":
                    copy.isPinned = true
                case "unpin":
                    copy.isPinned = false
                case "react":
                    copy.reactions.removeAll { $0.userId == meId }
                    if let v = value, !v.isEmpty { copy.reactions.append(MessageReaction(userId: meId, emoji: v)) }
                case "unreact":
                    copy.reactions.removeAll { $0.userId == meId }
                default:
                    break
                }
                return copy
            }
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func saveDirectPreferences(friendId: String, prefs: ChatPreferences) async {
        guard let tok = authToken else { return }
        activeDmPrefs = prefs
        do {
            try await api.updateChatPreferences(token: tok, friendId: friendId, prefs: prefs)
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func toggleFriendPin(_ friend: Friend) async {
        guard let tok = authToken else { return }
        do {
            var base = (try? await api.getChatPreferences(token: tok, friendId: friend.id)) ?? ChatPreferences()
            base.pinned = !friend.pinned
            try await api.updateChatPreferences(token: tok, friendId: friend.id, prefs: base)
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func toggleFriendMute(_ friend: Friend) async {
        guard let tok = authToken else { return }
        do {
            var base = (try? await api.getChatPreferences(token: tok, friendId: friend.id)) ?? ChatPreferences()
            base.muted = !friend.muted
            try await api.updateChatPreferences(token: tok, friendId: friend.id, prefs: base)
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func clearDirectHistory(friendId: String) async {
        guard let tok = authToken else { return }
        do {
            try await api.clearChatHistory(token: tok, kind: "dm", targetId: friendId)
            if activeChatFriendId == friendId { chatMessages = [] }
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func blockUser(userId: String) async -> Bool {
        guard let tok = authToken else { return false }
        do {
            try await api.setBlocked(token: tok, userId: userId, blocked: true)
            await refreshAll()
            return true
        } catch {
            alertMessage = error.localizedDescription
            return false
        }
    }

    func sendTyping(toUserId: String, isTyping: Bool) {
        api.sendWsPayload(["type": "typing", "toUserId": toUserId, "isTyping": isTyping])
    }

    // MARK: - Group Chat

    func openGroupChat(groupId: String) async {
        guard let tok = authToken else { return }
        let sameGroup = activeGroupId == groupId
        activeGroupId = groupId
        if !sameGroup { groupMessages = [] }
        if let loaded = try? await api.getGroupMessages(token: tok, groupId: groupId) {
            let names = Dictionary(uniqueKeysWithValues: (groups.first(where: { $0.id == groupId })?.members ?? []).map { ($0.id, $0.displayName) })
            groupMessages = loaded.map { m in
                var copy = m
                if copy.senderName.isEmpty { copy.senderName = names[m.fromUserId] ?? "Thành viên" }
                return copy
            }
        }
    }

    func closeGroupChat(groupId: String) {
        if activeGroupId == groupId { activeGroupId = nil }
    }

    func loadOlderGroupMessages(groupId: String) async {
        guard let tok = authToken, let oldest = groupMessages.first?.timestamp else { return }
        do {
            let older = try await api.getGroupMessages(token: tok, groupId: groupId, before: oldest)
            let existing = Set(groupMessages.map(\.id))
            groupMessages = older.filter { !existing.contains($0.id) } + groupMessages
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func sendGroupText(groupId: String, text: String, replyToId: String?) async {
        guard let tok = authToken else { return }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        do {
            let sent = try await api.sendGroupMessage(token: tok, groupId: groupId, content: trimmed, type: .text, replyToId: replyToId)
            if activeGroupId == groupId, !groupMessages.contains(where: { $0.id == sent.id }) {
                groupMessages.append(sent)
            }
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func sendGroupMedia(groupId: String, type: MessageType, data: Data, fileName: String, mimeType: String) async {
        guard let tok = authToken else { return }
        do {
            uploadProgress = 0.02
            transferStatusText = "Đang tải lên \(fileName)..."
            let up = try await api.uploadFileChunked(token: tok, data: data, fileName: fileName, mimeType: mimeType) { p in
                self.uploadProgress = p
            }
            let sent = try await api.sendGroupMessage(
                token: tok,
                groupId: groupId,
                content: fileName,
                type: type,
                fileId: up.fileId,
                fileName: up.fileName,
                fileSizeBytes: up.sizeBytes,
                mimeType: up.mimeType
            )
            uploadProgress = nil
            transferStatusText = nil
            if activeGroupId == groupId, !groupMessages.contains(where: { $0.id == sent.id }) {
                groupMessages.append(sent)
            }
            await refreshAll()
        } catch {
            uploadProgress = nil
            transferStatusText = nil
            alertMessage = error.localizedDescription
        }
    }

    func mutateGroupMessage(groupId: String, message: GroupChatMessage, action: String, value: String? = nil) async {
        guard let tok = authToken else { return }
        var payload: [String: Any] = [:]
        if action == "edit", let v = value { payload["content"] = v }
        if action == "react", let v = value { payload["emoji"] = v }
        do {
            try await api.mutateGroupMessage(token: tok, groupId: groupId, messageId: message.id, action: action, payload: payload)
            let meId = currentUser?.id ?? ""
            groupMessages = groupMessages.map { m in
                guard m.id == message.id else { return m }
                var copy = m
                switch action {
                case "edit":
                    copy.content = value ?? copy.content
                    copy.editedAt = Int64(Date().timeIntervalSince1970 * 1000)
                case "delete":
                    copy.content = "[Tin nhắn đã thu hồi]"
                    copy.isDeleted = true
                case "pin":
                    copy.isPinned = true
                case "unpin":
                    copy.isPinned = false
                case "react":
                    copy.reactions.removeAll { $0.userId == meId }
                    if let v = value, !v.isEmpty { copy.reactions.append(MessageReaction(userId: meId, emoji: v)) }
                case "unreact":
                    copy.reactions.removeAll { $0.userId == meId }
                default:
                    break
                }
                return copy
            }
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func createGroup(name: String, memberIds: [String]) async -> GroupInfo? {
        guard let tok = authToken else { return nil }
        do {
            let g = try await api.createGroup(token: tok, name: name, memberIds: memberIds)
            await refreshAll()
            return g
        } catch {
            alertMessage = error.localizedDescription
            return nil
        }
    }

    func renameGroup(groupId: String, name: String) async {
        guard let tok = authToken else { return }
        do {
            let updated = try await api.updateGroupSettings(token: tok, groupId: groupId, name: name)
            groups = groups.map { $0.id == updated.id ? updated : $0 }
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func changeGroupAvatar(groupId: String, imageData: Data) async {
        guard let tok = authToken else { return }
        do {
            uploadProgress = 0.05
            transferStatusText = "Đang tải ảnh nhóm..."
            let up = try await api.uploadFileChunked(token: tok, data: imageData, fileName: "group_avatar.jpg", mimeType: "image/jpeg") { p in
                self.uploadProgress = p
            }
            let updated = try await api.updateGroupSettings(token: tok, groupId: groupId, avatarFileId: up.fileId, updateAvatar: true)
            groups = groups.map { $0.id == updated.id ? updated : $0 }
            uploadProgress = nil
            transferStatusText = nil
        } catch {
            uploadProgress = nil
            transferStatusText = nil
            alertMessage = error.localizedDescription
        }
    }

    func removeGroupAvatar(groupId: String) async {
        guard let tok = authToken else { return }
        do {
            let updated = try await api.updateGroupSettings(token: tok, groupId: groupId, avatarFileId: nil, updateAvatar: true)
            groups = groups.map { $0.id == updated.id ? updated : $0 }
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func updateGroupPermissions(groupId: String, allowAll: Bool, allowedIds: [String]) async {
        guard let tok = authToken else { return }
        do {
            let updated = try await api.updateGroupSettings(token: tok, groupId: groupId, allowMemberInfoEdit: allowAll, infoEditUserIds: allowedIds)
            groups = groups.map { $0.id == updated.id ? updated : $0 }
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func updateGroupPreferences(groupId: String, muted: Bool? = nil, pinned: Bool? = nil, wallpaper: String? = nil, accentColor: Int64? = nil, updateAccent: Bool = false) async {
        guard let tok = authToken else { return }
        do {
            try await api.updateGroupPreferences(token: tok, groupId: groupId, muted: muted, pinned: pinned, wallpaper: wallpaper, accentColor: accentColor, updateAccent: updateAccent)
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func setGroupMember(groupId: String, userId: String, action: String) async {
        guard let tok = authToken else { return }
        do {
            try await api.setGroupMember(token: tok, groupId: groupId, userId: userId, action: action)
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func clearGroupHistory(groupId: String) async {
        guard let tok = authToken else { return }
        do {
            try await api.clearChatHistory(token: tok, kind: "group", targetId: groupId)
            if activeGroupId == groupId { groupMessages = [] }
            await refreshAll()
        } catch {
            alertMessage = error.localizedDescription
        }
    }

    func leaveGroup(groupId: String) async -> Bool {
        guard let tok = authToken else { return false }
        do {
            try await api.leaveGroup(token: tok, groupId: groupId)
            groups.removeAll { $0.id == groupId }
            if activeGroupId == groupId {
                activeGroupId = nil
                groupMessages = []
            }
            return true
        } catch {
            alertMessage = error.localizedDescription
            return false
        }
    }

    // MARK: - Realtime Event Dispatcher

    private func handleRealtimeEvent(_ event: RealtimeEvent) {
        let meId = currentUser?.id
        switch event {
        case .newMessage(let msg, _):
            let peerId = msg.fromUserId == meId ? msg.toUserId : msg.fromUserId
            if activeChatFriendId == peerId {
                var normalized = msg
                if msg.toUserId == meId { normalized.status = "READ" }
                if !chatMessages.contains(where: { $0.id == msg.id }) {
                    chatMessages.append(normalized)
                }
                if msg.toUserId == meId, let tok = authToken {
                    friends = friends.map { f in
                        guard f.id == peerId else { return f }
                        var c = f; c.unreadCount = 0; return c
                    }
                    Task {
                        try? await api.mutateMessage(token: tok, messageId: msg.id, action: "read")
                        await refreshAll()
                    }
                } else {
                    Task { await refreshAll() }
                }
            } else {
                Task { await refreshAll() }
            }

        case .friendAdded(let friend):
            if !friends.contains(where: { $0.id == friend.id }) {
                friends.insert(friend, at: 0)
            }

        case .presence(let userId, let isOnline, let lastSeenAt):
            friends = friends.map { f in
                guard f.id == userId else { return f }
                var c = f
                c.isOnline = isOnline
                if let last = lastSeenAt { c.lastSeenAt = last }
                return c
            }

        case .typing(let userId, let isTyping):
            if isTyping { typingUsers.insert(userId) } else { typingUsers.remove(userId) }

        case .messageStatus(let messageId, let status):
            chatMessages = chatMessages.map { m in
                guard m.id == messageId else { return m }
                var c = m; c.status = status; return c
            }

        case .messageMutation(let messageId, let ev, let content):
            chatMessages = chatMessages.map { m in
                guard m.id == messageId else { return m }
                var c = m
                c.content = content
                if ev == "message_edited" { c.editedAt = Int64(Date().timeIntervalSince1970 * 1000) }
                if ev == "message_deleted" { c.isDeleted = true }
                return c
            }

        case .messageReaction(let messageId, let userId, let emoji):
            chatMessages = chatMessages.map { m in
                guard m.id == messageId else { return m }
                var c = m
                c.reactions.removeAll { $0.userId == userId }
                if !emoji.isEmpty { c.reactions.append(MessageReaction(userId: userId, emoji: emoji)) }
                return c
            }

        case .messagePinChanged(let messageId, let pinned):
            chatMessages = chatMessages.map { m in
                guard m.id == messageId else { return m }
                var c = m; c.isPinned = pinned; return c
            }

        case .groupMessage(let msg, _):
            if activeGroupId == msg.groupId, !groupMessages.contains(where: { $0.id == msg.id }) {
                groupMessages.append(msg)
            }
            Task { await refreshAll() }

        case .groupMessageMutation(let groupId, let messageId, let action, let content):
            if activeGroupId == groupId {
                groupMessages = groupMessages.map { m in
                    guard m.id == messageId else { return m }
                    var c = m
                    c.content = content
                    if action == "group_message_edited" { c.editedAt = Int64(Date().timeIntervalSince1970 * 1000) }
                    if action == "group_message_deleted" { c.isDeleted = true }
                    return c
                }
            }
            Task { await refreshAll() }

        case .groupMessageReaction(let groupId, let messageId, let userId, let emoji):
            if activeGroupId == groupId {
                groupMessages = groupMessages.map { m in
                    guard m.id == messageId else { return m }
                    var c = m
                    c.reactions.removeAll { $0.userId == userId }
                    if !emoji.isEmpty { c.reactions.append(MessageReaction(userId: userId, emoji: emoji)) }
                    return c
                }
            }

        case .groupMessagePinChanged(let groupId, let messageId, let pinned):
            if activeGroupId == groupId {
                groupMessages = groupMessages.map { m in
                    guard m.id == messageId else { return m }
                    var c = m; c.isPinned = pinned; return c
                }
            }

        case .chatNicknameUpdated(let friendId, let targetUserId, let nickname):
            if activeChatFriendId == friendId {
                if targetUserId == meId {
                    activeDmPrefs.myNickname = nickname
                } else {
                    activeDmPrefs.nickname = nickname
                }
            }
            Task { await refreshAll() }

        case .userUpdated(let updated):
            if updated.id == meId { currentUser = updated }
            Task { await refreshAll() }

        case .groupsChanged:
            Task { await refreshAll() }
        }
    }
}
