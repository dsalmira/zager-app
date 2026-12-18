import Foundation
import UIKit

enum ZagerAPIError: LocalizedError {
    case message(String)
    var errorDescription: String? {
        switch self {
        case .message(let m): return m
        }
    }
}

final class ZagerAPIClient {
    static let defaultServerURL = "https://zager-server.24hpage.workers.dev"

    private let session: URLSession
    private let decoder = JSONDecoder()

    private var webSocketTask: URLSessionWebSocketTask?
    private var pingTimer: Timer?
    private var onEvent: ((RealtimeEvent) -> Void)?
    private var onConnectionState: ((Bool) -> Void)?
    private var activeWsToken: String?

    init() {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 20
        config.timeoutIntervalForResource = 120
        self.session = URLSession(configuration: config)
    }

    func fileURL(fileId: String, token: String?) -> URL? {
        var urlStr = "\(Self.defaultServerURL)/api/files/\(fileId)"
        if let token, !token.isEmpty,
           let encoded = token.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            urlStr += "?token=\(encoded)"
        }
        return URL(string: urlStr)
    }

    // MARK: - HTTP Core

    private func requestData(
        path: String,
        method: String = "GET",
        token: String? = nil,
        jsonBody: [String: Any]? = nil,
        rawBody: Data? = nil,
        contentType: String = "application/json; charset=utf-8"
    ) async throws -> Data {
        guard let url = URL(string: "\(Self.defaultServerURL)\(path)") else {
            throw ZagerAPIError.message("URL không hợp lệ")
        }
        var req = URLRequest(url: url)
        req.httpMethod = method
        if let token { req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        if let jsonBody {
            req.setValue(contentType, forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: jsonBody)
        } else if let rawBody {
            req.setValue(contentType, forHTTPHeaderField: "Content-Type")
            req.httpBody = rawBody
        }

        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw ZagerAPIError.message("Không nhận được phản hồi HTTP")
        }
        if !(200..<300).contains(http.statusCode) {
            if let dict = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
               let err = dict["error"] as? String, !err.isEmpty {
                throw ZagerAPIError.message(err)
            }
            throw ZagerAPIError.message("Lỗi máy chủ HTTP \(http.statusCode)")
        }
        return data
    }

    private func decodeJSON<T: Decodable>(_ type: T.Type, from data: Data) throws -> T {
        do {
            return try decoder.decode(T.self, from: data)
        } catch {
            throw ZagerAPIError.message("Lỗi đọc dữ liệu: \(error.localizedDescription)")
        }
    }

    // MARK: - Auth & Profile

    private struct AuthResponse: Decodable {
        let token: String
        let user: UserAccount
    }

    private struct UserResponse: Decodable {
        let user: UserAccount
    }

    func checkHealth() async throws -> String {
        let data = try await requestData(path: "/api/health")
        let dict = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
        let users = dict["usersCount"] as? Int ?? 0
        let online = dict["onlineCount"] as? Int ?? 0
        return "Cloudflare Edge OK (\(users) tài khoản, \(online) trực tuyến)"
    }

    func register(username: String, displayName: String, password: String, bio: String, avatarColor: Int64) async throws -> (String, UserAccount) {
        let deviceName = await MainActor.run { UIDevice.current.name }
        let body: [String: Any] = [
            "username": username,
            "displayName": displayName,
            "password": password,
            "bio": bio,
            "avatarColor": avatarColor,
            "deviceName": deviceName
        ]
        let data = try await requestData(path: "/api/register", method: "POST", jsonBody: body)
        let res = try decodeJSON(AuthResponse.self, from: data)
        return (res.token, res.user)
    }

    func login(username: String, password: String) async throws -> (String, UserAccount) {
        let deviceName = await MainActor.run { UIDevice.current.name }
        let body: [String: Any] = [
            "username": username,
            "password": password,
            "deviceName": deviceName
        ]
        let data = try await requestData(path: "/api/login", method: "POST", jsonBody: body)
        let res = try decodeJSON(AuthResponse.self, from: data)
        return (res.token, res.user)
    }

    func getMe(token: String) async throws -> UserAccount {
        let data = try await requestData(path: "/api/me", token: token)
        return try decodeJSON(UserResponse.self, from: data).user
    }

    func updateMyAvatar(token: String, avatarFileId: String?) async throws -> UserAccount {
        let body: [String: Any] = ["avatarFileId": avatarFileId ?? NSNull()]
        let data = try await requestData(path: "/api/me", method: "POST", token: token, jsonBody: body)
        return try decodeJSON(UserResponse.self, from: data).user
    }

    // MARK: - Friends & Search

    private struct FriendsResponse: Decodable { let friends: [Friend] }
    private struct AddFriendResponse: Decodable { let friend: Friend }
    private struct SearchUsersResponse: Decodable { let users: [SearchUserResult] }

    func getFriends(token: String) async throws -> [Friend] {
        let data = try await requestData(path: "/api/friends", token: token)
        return try decodeJSON(FriendsResponse.self, from: data).friends
    }

    func searchUsers(token: String, query: String) async throws -> [SearchUserResult] {
        let encoded = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        let data = try await requestData(path: "/api/users/search?q=\(encoded)", token: token)
        return try decodeJSON(SearchUsersResponse.self, from: data).users
    }

    func addFriend(token: String, username: String) async throws -> Friend {
        let data = try await requestData(path: "/api/friends/add", method: "POST", token: token, jsonBody: ["username": username])
        return try decodeJSON(AddFriendResponse.self, from: data).friend
    }

    // MARK: - Direct Messages & Preferences

    private struct MessagesResponse: Decodable { let messages: [ChatMessage] }
    private struct SingleMessageResponse: Decodable { let message: ChatMessage }

    func getMessages(token: String, friendId: String, before: Int64? = nil, limit: Int = 50) async throws -> [ChatMessage] {
        let cursor = before.map { "&before=\($0)" } ?? ""
        let data = try await requestData(path: "/api/messages/\(friendId)?limit=\(limit)\(cursor)", token: token)
        return try decodeJSON(MessagesResponse.self, from: data).messages
    }

    func searchMessages(token: String, query: String) async throws -> [ChatMessage] {
        let encoded = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        let data = try await requestData(path: "/api/messages/search?q=\(encoded)", token: token)
        return try decodeJSON(MessagesResponse.self, from: data).messages
    }

    func sendMessage(
        token: String,
        toUserId: String,
        type: MessageType,
        content: String,
        fileId: String? = nil,
        fileName: String? = nil,
        fileSizeBytes: Int64 = 0,
        mimeType: String? = nil,
        replyToMessageId: String? = nil
    ) async throws -> ChatMessage {
        var body: [String: Any] = [
            "toUserId": toUserId,
            "type": type.rawValue,
            "content": content,
            "fileSizeBytes": fileSizeBytes
        ]
        if let fileId { body["fileId"] = fileId }
        if let fileName { body["fileName"] = fileName }
        if let mimeType { body["mimeType"] = mimeType }
        if let replyToMessageId { body["replyToMessageId"] = replyToMessageId }
        let data = try await requestData(path: "/api/messages", method: "POST", token: token, jsonBody: body)
        return try decodeJSON(SingleMessageResponse.self, from: data).message
    }

    func mutateMessage(token: String, messageId: String, action: String, payload: [String: Any] = [:]) async throws {
        _ = try await requestData(path: "/api/messages/\(messageId)/\(action)", method: "POST", token: token, jsonBody: payload)
    }

    func getChatPreferences(token: String, friendId: String) async throws -> ChatPreferences {
        let data = try await requestData(path: "/api/chat-preferences/\(friendId)", token: token)
        return try decodeJSON(ChatPreferences.self, from: data)
    }

    func updateChatPreferences(token: String, friendId: String, prefs: ChatPreferences) async throws {
        let body: [String: Any] = [
            "muted": prefs.muted,
            "pinned": prefs.pinned,
            "unread": prefs.unread,
            "nickname": prefs.nickname,
            "myNickname": prefs.myNickname,
            "wallpaper": prefs.wallpaper,
            "accentColor": prefs.accentColor ?? NSNull(),
            "notificationSound": prefs.notificationSound,
            "hidePreview": prefs.hidePreview
        ]
        _ = try await requestData(path: "/api/chat-preferences/\(friendId)", method: "POST", token: token, jsonBody: body)
    }

    func clearChatHistory(token: String, kind: String, targetId: String) async throws {
        _ = try await requestData(
            path: "/api/chats/clear",
            method: "POST",
            token: token,
            jsonBody: ["kind": kind, "targetId": targetId]
        )
    }

    func setBlocked(token: String, userId: String, blocked: Bool) async throws {
        _ = try await requestData(path: "/api/users/block/\(userId)", method: "POST", token: token, jsonBody: ["blocked": blocked])
    }

    // MARK: - Groups

    private struct GroupsResponse: Decodable { let groups: [GroupInfo] }
    private struct SingleGroupResponse: Decodable { let group: GroupInfo }
    private struct GroupMessagesResponse: Decodable { let messages: [GroupChatMessage] }
    private struct SingleGroupMessageResponse: Decodable { let message: GroupChatMessage }

    func getGroups(token: String) async throws -> [GroupInfo] {
        let data = try await requestData(path: "/api/groups", token: token)
        return try decodeJSON(GroupsResponse.self, from: data).groups
    }

    func createGroup(token: String, name: String, memberIds: [String]) async throws -> GroupInfo {
        let data = try await requestData(path: "/api/groups", method: "POST", token: token, jsonBody: ["name": name, "memberIds": memberIds])
        return try decodeJSON(SingleGroupResponse.self, from: data).group
    }

    func updateGroupSettings(
        token: String,
        groupId: String,
        name: String? = nil,
        avatarFileId: String? = nil,
        updateAvatar: Bool = false,
        allowMemberInfoEdit: Bool? = nil,
        infoEditUserIds: [String]? = nil
    ) async throws -> GroupInfo {
        var body: [String: Any] = [:]
        if let name { body["name"] = name }
        if updateAvatar { body["avatarFileId"] = avatarFileId ?? NSNull() }
        if let allowMemberInfoEdit { body["allowMemberInfoEdit"] = allowMemberInfoEdit }
        if let infoEditUserIds { body["infoEditUserIds"] = infoEditUserIds }
        let data = try await requestData(path: "/api/groups/\(groupId)/settings", method: "POST", token: token, jsonBody: body)
        return try decodeJSON(SingleGroupResponse.self, from: data).group
    }

    func updateGroupPreferences(
        token: String,
        groupId: String,
        muted: Bool? = nil,
        pinned: Bool? = nil,
        wallpaper: String? = nil,
        accentColor: Int64? = nil,
        updateAccent: Bool = false
    ) async throws {
        var body: [String: Any] = [:]
        if let muted { body["muted"] = muted }
        if let pinned { body["pinned"] = pinned }
        if let wallpaper { body["wallpaper"] = wallpaper }
        if updateAccent { body["accentColor"] = accentColor ?? NSNull() }
        _ = try await requestData(path: "/api/groups/\(groupId)/preferences", method: "POST", token: token, jsonBody: body)
    }

    func leaveGroup(token: String, groupId: String) async throws {
        _ = try await requestData(path: "/api/groups/\(groupId)/leave", method: "POST", token: token, jsonBody: [:])
    }

    func setGroupMember(token: String, groupId: String, userId: String, action: String) async throws {
        _ = try await requestData(
            path: "/api/groups/\(groupId)/members",
            method: "POST",
            token: token,
            jsonBody: ["userId": userId, "action": action]
        )
    }

    func getGroupMessages(token: String, groupId: String, before: Int64? = nil) async throws -> [GroupChatMessage] {
        let cursor = before.map { "&before=\($0)" } ?? ""
        let data = try await requestData(path: "/api/groups/\(groupId)/messages?limit=50\(cursor)", token: token)
        return try decodeJSON(GroupMessagesResponse.self, from: data).messages
    }

    func sendGroupMessage(
        token: String,
        groupId: String,
        content: String,
        type: MessageType = .text,
        fileId: String? = nil,
        fileName: String? = nil,
        fileSizeBytes: Int64 = 0,
        mimeType: String? = nil,
        replyToId: String? = nil
    ) async throws -> GroupChatMessage {
        var body: [String: Any] = [
            "type": type.rawValue,
            "content": content,
            "fileSizeBytes": fileSizeBytes
        ]
        if let fileId { body["fileId"] = fileId }
        if let fileName { body["fileName"] = fileName }
        if let mimeType { body["mimeType"] = mimeType }
        if let replyToId { body["replyToMessageId"] = replyToId }
        let data = try await requestData(path: "/api/groups/\(groupId)/messages", method: "POST", token: token, jsonBody: body)
        return try decodeJSON(SingleGroupMessageResponse.self, from: data).message
    }

    func mutateGroupMessage(token: String, groupId: String, messageId: String, action: String, payload: [String: Any] = [:]) async throws {
        _ = try await requestData(path: "/api/groups/\(groupId)/messages/\(messageId)/\(action)", method: "POST", token: token, jsonBody: payload)
    }

    // MARK: - Chunked Upload (512KB/chunk)

    func uploadFileChunked(
        token: String,
        data: Data,
        fileName: String,
        mimeType: String,
        onProgress: @escaping (Double) -> Void
    ) async throws -> UploadedFileResult {
        let sizeBytes = Int64(data.count)
        let initData = try await requestData(
            path: "/api/files/init",
            method: "POST",
            token: token,
            jsonBody: [
                "fileName": fileName,
                "mimeType": mimeType,
                "sizeBytes": sizeBytes
            ]
        )
        guard let initObj = try? JSONSerialization.jsonObject(with: initData) as? [String: Any],
              let fileId = initObj["fileId"] as? String else {
            throw ZagerAPIError.message("Không thể khởi tạo tải tệp")
        }

        let chunkSize = 512 * 1024
        var offset = 0
        var chunkIndex = 0
        while offset < data.count {
            let end = min(offset + chunkSize, data.count)
            let chunk = data.subdata(in: offset..<end)
            _ = try await requestData(
                path: "/api/files/chunk?fileId=\(fileId)&index=\(chunkIndex)",
                method: "POST",
                token: token,
                rawBody: chunk,
                contentType: "application/octet-stream"
            )
            offset = end
            chunkIndex += 1
            if sizeBytes > 0 {
                let p = min(0.98, Double(offset) / Double(sizeBytes))
                await MainActor.run { onProgress(p) }
            }
        }

        let completeData = try await requestData(
            path: "/api/files/complete",
            method: "POST",
            token: token,
            jsonBody: [
                "fileId": fileId,
                "totalChunks": chunkIndex,
                "sizeBytes": sizeBytes
            ]
        )
        let comp = (try? JSONSerialization.jsonObject(with: completeData) as? [String: Any]) ?? [:]
        await MainActor.run { onProgress(1.0) }
        return UploadedFileResult(
            fileId: (comp["fileId"] as? String) ?? fileId,
            fileName: (comp["fileName"] as? String) ?? fileName,
            mimeType: (comp["mimeType"] as? String) ?? mimeType,
            sizeBytes: sizeBytes
        )
    }

    // MARK: - WebSocket Realtime

    func connectWebSocket(
        token: String,
        onConnectionState: @escaping (Bool) -> Void,
        onEvent: @escaping (RealtimeEvent) -> Void
    ) {
        disconnectWebSocket()
        self.activeWsToken = token
        self.onConnectionState = onConnectionState
        self.onEvent = onEvent

        let wsBase = Self.defaultServerURL.replacingOccurrences(of: "https://", with: "wss://")
        let encoded = token.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? token
        guard let url = URL(string: "\(wsBase)/ws?token=\(encoded)") else { return }

        let task = session.webSocketTask(with: url)
        self.webSocketTask = task
        task.resume()
        onConnectionState(true)
        receiveLoop(for: task)

        DispatchQueue.main.async { [weak self] in
            self?.pingTimer?.invalidate()
            self?.pingTimer = Timer.scheduledTimer(withTimeInterval: 25, repeats: true) { [weak self] _ in
                self?.webSocketTask?.sendPing { err in
                    if err != nil {
                        DispatchQueue.main.async { self?.onConnectionState?(false) }
                    }
                }
            }
        }
    }

    func disconnectWebSocket() {
        activeWsToken = nil
        pingTimer?.invalidate()
        pingTimer = nil
        webSocketTask?.cancel(with: .normalClosure, reason: nil)
        webSocketTask = nil
        onConnectionState?(false)
    }

    func sendWsPayload(_ dict: [String: Any]) {
        guard let task = webSocketTask,
              let data = try? JSONSerialization.data(withJSONObject: dict),
              let text = String(data: data, encoding: .utf8) else { return }
        task.send(.string(text)) { _ in }
    }

    private func receiveLoop(for task: URLSessionWebSocketTask) {
        task.receive { [weak self] result in
            guard let self else { return }
            switch result {
            case .failure:
                DispatchQueue.main.async { self.onConnectionState?(false) }
                // Auto-reconnect after short delay if token is still active
                DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) { [weak self] in
                    guard let self, let tok = self.activeWsToken, let cbState = self.onConnectionState, let cbEvent = self.onEvent else { return }
                    if self.webSocketTask == nil || self.webSocketTask === task {
                        self.connectWebSocket(token: tok, onConnectionState: cbState, onEvent: cbEvent)
                    }
                }
            case .success(let message):
                if case .string(let text) = message {
                    self.handleWsText(text)
                }
                if self.webSocketTask === task {
                    self.receiveLoop(for: task)
                }
            }
        }
    }

    private func handleWsText(_ text: String) {
        guard let data = text.data(using: .utf8),
              let raw = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let eventName = raw["event"] as? String else { return }

        var parsed: RealtimeEvent?
        switch eventName {
        case "new_message":
            if let msgObj = raw["message"],
               let msgData = try? JSONSerialization.data(withJSONObject: msgObj),
               let msg = try? decoder.decode(ChatMessage.self, from: msgData) {
                parsed = .newMessage(message: msg, senderName: (raw["senderName"] as? String) ?? "Zager")
            }
        case "friend_added":
            if let fObj = raw["friend"],
               let fData = try? JSONSerialization.data(withJSONObject: fObj),
               let friend = try? decoder.decode(Friend.self, from: fData) {
                parsed = .friendAdded(friend)
            }
        case "presence":
            if let uid = raw["userId"] as? String {
                let online = (raw["isOnline"] as? Bool) ?? false
                let lastSeen = (raw["lastSeenAt"] as? NSNumber)?.int64Value
                parsed = .presence(userId: uid, isOnline: online, lastSeenAt: (lastSeen ?? 0) > 0 ? lastSeen : nil)
            }
        case "typing":
            if let uid = raw["userId"] as? String {
                parsed = .typing(userId: uid, isTyping: (raw["isTyping"] as? Bool) ?? false)
            }
        case "message_status":
            if let mid = raw["messageId"] as? String {
                parsed = .messageStatus(messageId: mid, status: (raw["status"] as? String) ?? "DELIVERED")
            }
        case "message_edited", "message_deleted":
            if let mid = raw["messageId"] as? String {
                parsed = .messageMutation(messageId: mid, event: eventName, content: (raw["content"] as? String) ?? "")
            }
        case "message_reaction":
            if let mid = raw["messageId"] as? String, let uid = raw["userId"] as? String {
                parsed = .messageReaction(messageId: mid, userId: uid, emoji: (raw["emoji"] as? String) ?? "")
            }
        case "message_pinned":
            if let mid = raw["messageId"] as? String { parsed = .messagePinChanged(messageId: mid, pinned: true) }
        case "message_unpinned":
            if let mid = raw["messageId"] as? String { parsed = .messagePinChanged(messageId: mid, pinned: false) }
        case "group_message":
            if let gObj = raw["message"],
               let gData = try? JSONSerialization.data(withJSONObject: gObj),
               var gm = try? decoder.decode(GroupChatMessage.self, from: gData) {
                let sName = (raw["senderName"] as? String) ?? gm.senderName
                gm.senderName = sName
                parsed = .groupMessage(message: gm, senderName: sName)
            }
        case "group_message_mutation":
            if let gid = raw["groupId"] as? String, let mid = raw["messageId"] as? String {
                parsed = .groupMessageMutation(groupId: gid, messageId: mid, action: (raw["action"] as? String) ?? "", content: (raw["content"] as? String) ?? "")
            }
        case "group_message_reaction":
            if let gid = raw["groupId"] as? String, let mid = raw["messageId"] as? String, let uid = raw["userId"] as? String {
                parsed = .groupMessageReaction(groupId: gid, messageId: mid, userId: uid, emoji: (raw["emoji"] as? String) ?? "")
            }
        case "group_message_pinned":
            if let gid = raw["groupId"] as? String, let mid = raw["messageId"] as? String {
                parsed = .groupMessagePinChanged(groupId: gid, messageId: mid, pinned: true)
            }
        case "group_message_unpinned":
            if let gid = raw["groupId"] as? String, let mid = raw["messageId"] as? String {
                parsed = .groupMessagePinChanged(groupId: gid, messageId: mid, pinned: false)
            }
        case "chat_nickname_updated":
            parsed = .chatNicknameUpdated(
                friendId: (raw["friendId"] as? String) ?? "",
                targetUserId: (raw["targetUserId"] as? String) ?? "",
                nickname: (raw["nickname"] as? String) ?? ""
            )
        case "user_updated":
            if let uObj = raw["user"],
               let uData = try? JSONSerialization.data(withJSONObject: uObj),
               let u = try? decoder.decode(UserAccount.self, from: uData) {
                parsed = .userUpdated(u)
            }
        case "group_added", "group_removed", "group_updated":
            parsed = .groupsChanged
        default:
            break
        }

        if let parsed {
            DispatchQueue.main.async { [weak self] in
                self?.onEvent?(parsed)
            }
        }
    }
}
