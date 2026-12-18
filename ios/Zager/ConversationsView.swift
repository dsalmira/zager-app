import SwiftUI

enum ConvFilter: String, CaseIterable, Identifiable {
    case all = "Tất cả"
    case unread = "Chưa đọc"
    case attachments = "Có tệp"
    case groups = "Nhóm"
    var id: String { rawValue }
}

enum ActiveDestination: Hashable {
    case direct(String)
    case group(String)
}

struct ConversationsView: View {
    @EnvironmentObject var store: ZagerStore

    @State private var searchQuery = ""
    @State private var filter: ConvFilter = .all
    @State private var messageResults: [ChatMessage] = []
    @State private var navPath = NavigationPath()

    @State private var showAddFriend = false
    @State private var showCreateGroup = false
    @State private var showGroupsOnly = false
    @State private var showSettings = false

    @State private var renameGroupTarget: GroupInfo?
    @State private var renameDraft = ""
    @State private var confirmClearTarget: (kind: String, id: String, title: String)?
    @State private var confirmLeaveGroup: GroupInfo?

    private var conversations: [ConversationItem] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()

        let friendItems: [ConversationItem] = (filter == .groups ? [] : store.friends).filter { f in
            let matchesQ = q.isEmpty || f.effectiveDisplayName.lowercased().contains(q) || f.username.lowercased().contains(q) || f.lastMessage.lowercased().contains(q)
            let matchesUnread = filter != .unread || f.unreadCount > 0
            let matchesAttach = filter != .attachments || [.image, .video, .audio, .file].contains(f.lastMessageType)
            return matchesQ && matchesUnread && matchesAttach
        }.map { .direct($0) }

        let groupItems: [ConversationItem] = (filter == .unread ? [] : store.groups).filter { g in
            let matchesQ = q.isEmpty || g.name.lowercased().contains(q) || g.lastMessage.lowercased().contains(q)
            let matchesAttach = filter != .attachments || [.image, .video, .audio, .file].contains(g.lastMessageType)
            return matchesQ && matchesAttach
        }.map { .group($0) }

        return (friendItems + groupItems).sorted { a, b in
            if a.pinned != b.pinned { return a.pinned && !b.pinned }
            return a.lastMessageTime > b.lastMessageTime
        }
    }

    var body: some View {
        NavigationStack(path: $navPath) {
            VStack(spacing: 0) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(ConvFilter.allCases) { f in
                            let selected = filter == f
                            Button {
                                filter = f
                            } label: {
                                Text(f.rawValue)
                                    .font(.caption.weight(.semibold))
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 6)
                                    .background(selected ? store.accentPreset.color : Color(.secondarySystemBackground))
                                    .foregroundColor(selected ? Color(hex: 0x071014) : .primary)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                }

                List {
                    if searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).count >= 2 {
                        Section("Cuộc trò chuyện khớp (\(conversations.count))") {
                            conversationRows
                        }
                        Section("Kết quả tin nhắn (\(messageResults.count))") {
                            if messageResults.isEmpty {
                                Text("Không tìm thấy tin nhắn phù hợp.")
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            } else {
                                ForEach(messageResults) { msg in
                                    let meId = store.currentUser?.id
                                    let peerId = msg.fromUserId == meId ? msg.toUserId : msg.fromUserId
                                    if let friend = store.friends.first(where: { $0.id == peerId }) {
                                        Button {
                                            navPath.append(ActiveDestination.direct(friend.id))
                                        } label: {
                                            VStack(alignment: .leading, spacing: 3) {
                                                Text(friend.effectiveDisplayName)
                                                    .font(.subheadline.weight(.semibold))
                                                    .foregroundColor(store.accentPreset.color)
                                                Text(msg.content.isEmpty ? (msg.fileName ?? "Tệp đính kèm") : msg.content)
                                                    .font(.caption)
                                                    .lineLimit(2)
                                                Text(ZagerFormatters.formatTimeShort(msg.timestamp))
                                                    .font(.caption2)
                                                    .foregroundColor(.secondary)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else if conversations.isEmpty {
                        VStack(spacing: 10) {
                            Image(systemName: "bubble.left.and.bubble.right")
                                .font(.largeTitle)
                                .foregroundColor(.secondary)
                            Text("Chưa có cuộc trò chuyện nào.\nNhấn + để tìm @username kết bạn hoặc tạo nhóm.")
                                .font(.subheadline)
                                .foregroundColor(.secondary)
                                .multilineTextAlignment(.center)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 48)
                        .listRowBackground(Color.clear)
                    } else {
                        conversationRows
                    }
                }
                .listStyle(.plain)
                .refreshable {
                    await store.refreshAll()
                }
            }
            .searchable(text: $searchQuery, prompt: "Tìm bạn bè, nhóm hoặc tin nhắn...")
            .onChange(of: searchQuery) { q in
                let trimmed = q.trimmingCharacters(in: .whitespacesAndNewlines)
                guard trimmed.count >= 2, let tok = store.authToken else {
                    messageResults = []
                    return
                }
                Task {
                    try? await Task.sleep(nanoseconds: 250_000_000)
                    guard searchQuery.trimmingCharacters(in: .whitespacesAndNewlines) == trimmed else { return }
                    messageResults = (try? await store.api.searchMessages(token: tok, query: trimmed)) ?? []
                }
            }
            .navigationTitle("Zager")
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    HStack(spacing: 6) {
                        Circle()
                            .fill(store.wsConnected ? Color.green : Color.orange)
                            .frame(width: 8, height: 8)
                        Text(store.wsConnected ? "Trực tuyến" : "Đang nối lại")
                            .font(.caption2)
                            .foregroundColor(.secondary)
                    }
                }
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    Button {
                        showGroupsOnly = true
                    } label: {
                        Image(systemName: "person.3")
                    }
                    Button {
                        showAddFriend = true
                    } label: {
                        Image(systemName: "person.badge.plus")
                    }
                    Button {
                        showSettings = true
                    } label: {
                        if let me = store.currentUser {
                            AvatarBadgeView(
                                name: me.displayName,
                                color: Color(hex: me.avatarColor),
                                size: 28,
                                avatarURL: store.fileURL(me.avatarFileId)
                            )
                        } else {
                            Image(systemName: "gearshape")
                        }
                    }
                }
            }
            .navigationDestination(for: ActiveDestination.self) { dest in
                switch dest {
                case .direct(let friendId):
                    ChatView(friendId: friendId)
                case .group(let groupId):
                    GroupChatView(groupId: groupId)
                }
            }
            .sheet(isPresented: $showAddFriend) {
                AddFriendSheet()
            }
            .sheet(isPresented: $showCreateGroup) {
                CreateGroupSheet { created in
                    navPath.append(ActiveDestination.group(created.id))
                }
            }
            .sheet(isPresented: $showGroupsOnly) {
                GroupsListSheet(
                    onOpenGroup: { g in
                        showGroupsOnly = false
                        navPath.append(ActiveDestination.group(g.id))
                    },
                    onCreateGroup: {
                        showGroupsOnly = false
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                            showCreateGroup = true
                        }
                    },
                    onRename: { g in
                        renameGroupTarget = g
                        renameDraft = g.name
                    },
                    onClear: { g in
                        confirmClearTarget = ("group", g.id, g.name)
                    },
                    onLeave: { g in
                        confirmLeaveGroup = g
                    }
                )
            }
            .sheet(isPresented: $showSettings) {
                SettingsView()
            }
            .alert("Đổi tên nhóm", isPresented: Binding(
                get: { renameGroupTarget != nil },
                set: { if !$0 { renameGroupTarget = nil } }
            )) {
                TextField("Tên nhóm mới", text: $renameDraft)
                Button("Lưu") {
                    if let g = renameGroupTarget {
                        let clean = renameDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !clean.isEmpty {
                            Task { await store.renameGroup(groupId: g.id, name: clean) }
                        }
                    }
                    renameGroupTarget = nil
                }
                Button("Hủy", role: .cancel) { renameGroupTarget = nil }
            }
            .confirmationDialog(
                "Xóa tin nhắn phía bạn?",
                isPresented: Binding(
                    get: { confirmClearTarget != nil },
                    set: { if !$0 { confirmClearTarget = nil } }
                ),
                titleVisibility: .visible
            ) {
                Button("Xóa trên máy của bạn", role: .destructive) {
                    if let t = confirmClearTarget {
                        Task {
                            if t.kind == "dm" {
                                await store.clearDirectHistory(friendId: t.id)
                            } else {
                                await store.clearGroupHistory(groupId: t.id)
                            }
                        }
                    }
                    confirmClearTarget = nil
                }
                Button("Hủy", role: .cancel) { confirmClearTarget = nil }
            } message: {
                Text("Lịch sử chat với \(confirmClearTarget?.title ?? "") sẽ chỉ bị xóa trên thiết bị của bạn.")
            }
            .confirmationDialog(
                "Rời nhóm \(confirmLeaveGroup?.name ?? "")?",
                isPresented: Binding(
                    get: { confirmLeaveGroup != nil },
                    set: { if !$0 { confirmLeaveGroup = nil } }
                ),
                titleVisibility: .visible
            ) {
                Button("Rời nhóm", role: .destructive) {
                    if let g = confirmLeaveGroup {
                        Task { _ = await store.leaveGroup(groupId: g.id) }
                    }
                    confirmLeaveGroup = nil
                }
                Button("Hủy", role: .cancel) { confirmLeaveGroup = nil }
            }
        }
    }

    @ViewBuilder
    private var conversationRows: some View {
        ForEach(conversations) { item in
            switch item {
            case .direct(let friend):
                NavigationLink(value: ActiveDestination.direct(friend.id)) {
                    FriendRowView(
                        friend: friend,
                        isTyping: store.typingUsers.contains(friend.id),
                        avatarURL: store.fileURL(friend.avatarFileId),
                        accent: store.accentPreset.color
                    )
                }
                .contextMenu {
                    Button {
                        Task { await store.toggleFriendPin(friend) }
                    } label: {
                        Label(friend.pinned ? "Bỏ ghim" : "Ghim lên đầu", systemImage: friend.pinned ? "pin.slash" : "pin")
                    }
                    Button {
                        Task { await store.toggleFriendMute(friend) }
                    } label: {
                        Label(friend.muted ? "Bật thông báo" : "Tắt thông báo", systemImage: friend.muted ? "bell" : "bell.slash")
                    }
                    Button(role: .destructive) {
                        confirmClearTarget = ("dm", friend.id, friend.effectiveDisplayName)
                    } label: {
                        Label("Xóa tin nhắn (phía bạn)", systemImage: "trash")
                    }
                }

            case .group(let group):
                NavigationLink(value: ActiveDestination.group(group.id)) {
                    GroupRowView(
                        group: group,
                        avatarURL: store.fileURL(group.avatarFileId),
                        accent: store.accentPreset.color
                    )
                }
                .contextMenu {
                    Button {
                        Task { await store.updateGroupPreferences(groupId: group.id, pinned: !group.pinned) }
                    } label: {
                        Label(group.pinned ? "Bỏ ghim" : "Ghim lên đầu", systemImage: group.pinned ? "pin.slash" : "pin")
                    }
                    Button {
                        Task { await store.updateGroupPreferences(groupId: group.id, muted: !group.muted) }
                    } label: {
                        Label(group.muted ? "Bật thông báo" : "Tắt thông báo", systemImage: group.muted ? "bell" : "bell.slash")
                    }
                    if let uid = store.currentUser?.id, group.canEditInfo(userId: uid) {
                        Button {
                            renameGroupTarget = group
                            renameDraft = group.name
                        } label: {
                            Label("Đổi tên nhóm", systemImage: "pencil")
                        }
                    }
                    Button(role: .destructive) {
                        confirmClearTarget = ("group", group.id, group.name)
                    } label: {
                        Label("Xóa tin nhắn (phía bạn)", systemImage: "trash")
                    }
                    Button(role: .destructive) {
                        confirmLeaveGroup = group
                    } label: {
                        Label("Rời nhóm", systemImage: "rectangle.portrait.and.arrow.right")
                    }
                }
            }
        }
    }
}

private struct FriendRowView: View {
    let friend: Friend
    let isTyping: Bool
    let avatarURL: URL?
    let accent: Color

    var body: some View {
        HStack(spacing: 12) {
            AvatarBadgeView(
                name: friend.effectiveDisplayName,
                color: Color(hex: friend.avatarColor),
                size: 50,
                avatarURL: avatarURL,
                isOnline: friend.isOnline
            )
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text((friend.pinned ? "📌 " : "") + friend.effectiveDisplayName + (friend.muted ? " 🔕" : ""))
                        .font(.body.weight(.semibold))
                        .lineLimit(1)
                    Spacer()
                    Text(!friend.isOnline && friend.lastSeenAt != nil ? ZagerFormatters.formatLastSeenVi(friend.lastSeenAt) : ZagerFormatters.formatTimeShort(friend.lastMessageTime))
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }
                HStack {
                    Text(isTyping ? "Đang nhập..." : friend.lastMessage)
                        .font(.subheadline)
                        .foregroundColor(isTyping ? accent : .secondary)
                        .fontWeight(isTyping ? .medium : .regular)
                        .lineLimit(1)
                    Spacer()
                    if friend.unreadCount > 0 {
                        Text(friend.unreadCount > 99 ? "99+" : "\(friend.unreadCount)")
                            .font(.caption2.weight(.bold))
                            .foregroundColor(Color(hex: 0x071014))
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(accent)
                            .clipShape(Capsule())
                    }
                }
            }
        }
        .padding(.vertical, 3)
    }
}

private struct GroupRowView: View {
    let group: GroupInfo
    let avatarURL: URL?
    let accent: Color

    var body: some View {
        HStack(spacing: 12) {
            AvatarBadgeView(
                name: group.name,
                color: Color(hex: 0xFFA78BFA),
                size: 50,
                avatarURL: avatarURL
            )
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text("Nhóm")
                        .font(.caption2.weight(.semibold))
                        .foregroundColor(accent)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(accent.opacity(0.16))
                        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                    Text((group.pinned ? "📌 " : "") + group.name + (group.muted ? " 🔕" : ""))
                        .font(.body.weight(.semibold))
                        .lineLimit(1)
                    Spacer()
                    Text(ZagerFormatters.formatTimeShort(group.lastMessageTime))
                        .font(.caption2)
                        .foregroundColor(.secondary)
                }
                Text(group.lastMessage.isEmpty ? "\(group.members.count) thành viên" : group.lastMessage)
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                    .lineLimit(1)
            }
        }
        .padding(.vertical, 3)
    }
}

private struct AddFriendSheet: View {
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss

    @State private var query = ""
    @State private var results: [SearchUserResult] = []
    @State private var statusText: String?

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack {
                    Text("@").foregroundColor(.secondary)
                    TextField("Nhập @username hoặc tên...", text: $query)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
                .padding(10)
                .background(Color(.secondarySystemBackground))
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding()

                if let statusText {
                    Text(statusText)
                        .font(.caption)
                        .foregroundColor(.accentColor)
                        .padding(.horizontal)
                }

                List(results) { user in
                    HStack(spacing: 12) {
                        AvatarBadgeView(
                            name: user.displayName,
                            color: Color(hex: user.avatarColor),
                            size: 40,
                            avatarURL: store.fileURL(user.avatarFileId),
                            isOnline: user.isOnline
                        )
                        VStack(alignment: .leading) {
                            Text(user.displayName).font(.body.weight(.medium))
                            Text("@\(user.username)").font(.caption).foregroundColor(.secondary)
                        }
                        Spacer()
                        if user.isFriend {
                            Text("Bạn bè").font(.caption).foregroundColor(.secondary)
                        } else {
                            Button("Kết bạn") {
                                Task {
                                    guard let tok = store.authToken else { return }
                                    do {
                                        let added = try await store.api.addFriend(token: tok, username: user.username)
                                        statusText = "Đã kết bạn với \(added.displayName)"
                                        await store.refreshAll()
                                        dismiss()
                                    } catch {
                                        statusText = error.localizedDescription
                                    }
                                }
                            }
                            .buttonStyle(.borderedProminent)
                        }
                    }
                }
                .listStyle(.plain)
            }
            .onChange(of: query) { q in
                let trimmed = q.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !trimmed.isEmpty, let tok = store.authToken else {
                    results = []
                    return
                }
                Task {
                    try? await Task.sleep(nanoseconds: 250_000_000)
                    guard query.trimmingCharacters(in: .whitespacesAndNewlines) == trimmed else { return }
                    results = (try? await store.api.searchUsers(token: tok, query: trimmed)) ?? []
                }
            }
            .navigationTitle("Tìm & Kết bạn")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") { dismiss() }
                }
            }
        }
    }
}

private struct CreateGroupSheet: View {
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss
    let onCreated: (GroupInfo) -> Void

    @State private var name = ""
    @State private var selectedIds: Set<String> = []
    @State private var isCreating = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Thông tin nhóm") {
                    TextField("Tên nhóm", text: $name)
                }
                Section("Chọn thành viên (\(selectedIds.count))") {
                    ForEach(store.friends) { f in
                        Button {
                            if selectedIds.contains(f.id) { selectedIds.remove(f.id) } else { selectedIds.insert(f.id) }
                        } label: {
                            HStack {
                                AvatarBadgeView(name: f.displayName, color: Color(hex: f.avatarColor), size: 34, avatarURL: store.fileURL(f.avatarFileId))
                                VStack(alignment: .leading) {
                                    Text(f.displayName).foregroundColor(.primary)
                                    Text("@\(f.username)").font(.caption).foregroundColor(.secondary)
                                }
                                Spacer()
                                Image(systemName: selectedIds.contains(f.id) ? "checkmark.circle.fill" : "circle")
                                    .foregroundColor(selectedIds.contains(f.id) ? .accentColor : .secondary)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Tạo nhóm mới")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Hủy") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Tạo") {
                        isCreating = true
                        Task {
                            let clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
                            if let g = await store.createGroup(name: clean, memberIds: Array(selectedIds)) {
                                dismiss()
                                onCreated(g)
                            }
                            isCreating = false
                        }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isCreating)
                }
            }
        }
    }
}

private struct GroupsListSheet: View {
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss

    let onOpenGroup: (GroupInfo) -> Void
    let onCreateGroup: () -> Void
    let onRename: (GroupInfo) -> Void
    let onClear: (GroupInfo) -> Void
    let onLeave: (GroupInfo) -> Void

    var body: some View {
        NavigationStack {
            List {
                if store.groups.isEmpty {
                    Text("Bạn chưa tham gia nhóm nào.")
                        .foregroundColor(.secondary)
                } else {
                    ForEach(store.groups) { group in
                        Button {
                            onOpenGroup(group)
                        } label: {
                            GroupRowView(group: group, avatarURL: store.fileURL(group.avatarFileId), accent: store.accentPreset.color)
                        }
                        .contextMenu {
                            Button {
                                Task { await store.updateGroupPreferences(groupId: group.id, pinned: !group.pinned) }
                            } label: {
                                Label(group.pinned ? "Bỏ ghim" : "Ghim lên đầu", systemImage: group.pinned ? "pin.slash" : "pin")
                            }
                            if let uid = store.currentUser?.id, group.canEditInfo(userId: uid) {
                                Button { onRename(group) } label: {
                                    Label("Đổi tên nhóm", systemImage: "pencil")
                                }
                            }
                            Button(role: .destructive) { onClear(group) } label: {
                                Label("Xóa tin nhắn (phía bạn)", systemImage: "trash")
                            }
                            Button(role: .destructive) { onLeave(group) } label: {
                                Label("Rời nhóm", systemImage: "rectangle.portrait.and.arrow.right")
                            }
                        }
                    }
                }
            }
            .navigationTitle("Nhóm của bạn")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button {
                        onCreateGroup()
                    } label: {
                        Label("Tạo nhóm", systemImage: "plus")
                    }
                }
            }
        }
    }
}
