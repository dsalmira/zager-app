import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import UIKit

struct ChatView: View {
    let friendId: String
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    @State private var inputText = ""
    @State private var replyMessage: ChatMessage?
    @State private var actionMessage: ChatMessage?
    @State private var editingMessage: ChatMessage?
    @State private var editDraft = ""

    @State private var showEmojiBar = false
    @State private var showAttachBar = false
    @State private var showSearch = false
    @State private var searchQuery = ""
    @State private var searchMatchIdx = 0
    @State private var pinnedIdx = 0
    @State private var showGallery = false
    @State private var showSettings = false
    @State private var showProfile = false

    @State private var pickedImageItem: PhotosPickerItem?
    @State private var pickedVideoItem: PhotosPickerItem?
    @State private var showFileImporter = false

    @State private var viewingImage: (url: URL, name: String)?
    @State private var viewingVideo: (url: URL, name: String)?

    @State private var initialScrolled = false
    @State private var lastTailId: String?
    @FocusState private var isInputFocused: Bool

    private var friend: Friend? {
        store.friends.first(where: { $0.id == friendId })
    }

    private var messages: [ChatMessage] { store.chatMessages }

    private var messageMap: [String: ChatMessage] {
        Dictionary(uniqueKeysWithValues: messages.map { ($0.id, $0) })
    }

    private var pinnedMessages: [ChatMessage] {
        messages.filter { $0.isPinned && !$0.isDeleted }
    }

    private var searchMatches: [String] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return [] }
        return messages.filter {
            !$0.isDeleted && ($0.content.lowercased().contains(q) || ($0.fileName?.lowercased().contains(q) == true))
        }.map(\.id)
    }

    private var bubbleAccent: Color {
        if let hex = store.activeDmPrefs.accentColor { return Color(hex: hex) }
        return store.accentPreset.color
    }

    var body: some View {
        ZStack {
            WallpaperBackgroundView(wallpaper: store.activeDmPrefs.wallpaper)
                .ignoresSafeArea()

            VStack(spacing: 0) {
                if showSearch {
                    searchBarView
                }
                if !pinnedMessages.isEmpty {
                    pinnedBannerView
                }

                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(spacing: 4) {
                            if messages.count >= 50 {
                                Button("Tải tin nhắn cũ hơn") {
                                    Task { await store.loadOlderDirectMessages(friendId: friendId) }
                                }
                                .font(.caption.weight(.medium))
                                .padding(.vertical, 6)
                            }

                            ForEach(Array(messages.enumerated()), id: \.element.id) { index, msg in
                                let prev = index > 0 ? messages[index - 1] : nil
                                let dayLabel = ZagerFormatters.formatDaySeparatorVi(msg.timestamp)
                                let prevDayLabel = prev.map { ZagerFormatters.formatDaySeparatorVi($0.timestamp) }

                                if dayLabel != prevDayLabel {
                                    DateSeparatorPill(label: dayLabel)
                                }

                                if msg.type == .system {
                                    Text(msg.content)
                                        .font(.caption2)
                                        .foregroundColor(.secondary)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 4)
                                        .background(Color(.secondarySystemBackground).opacity(0.8))
                                        .clipShape(Capsule())
                                        .padding(.vertical, 4)
                                } else {
                                    let isMe = msg.fromUserId == store.currentUser?.id
                                    let grouped = prev != nil && prev?.type != .system && prev?.fromUserId == msg.fromUserId && (msg.timestamp - (prev?.timestamp ?? 0)) < 180_000 && dayLabel == prevDayLabel
                                    SwipeToReplyRow(enabled: !msg.isDeleted) {
                                        replyMessage = msg
                                        isInputFocused = true
                                    } content: {
                                        DirectMessageBubble(
                                            message: msg,
                                            isMe: isMe,
                                            bubbleColor: bubbleAccent,
                                            fontSize: store.chatFontSize.pointSize,
                                            replyText: msg.replyToMessageId.flatMap { messageMap[$0]?.content },
                                            fileURL: store.fileURL(msg.fileId),
                                            myId: store.currentUser?.id ?? "",
                                            onOpenImage: { url in viewingImage = (url, msg.fileName ?? "image.jpg") },
                                            onOpenVideo: { url in viewingVideo = (url, msg.fileName ?? "video.mp4") },
                                            onOpenFile: { url in openURL(url) },
                                            onJumpToReply: {
                                                if let rid = msg.replyToMessageId {
                                                    withAnimation { proxy.scrollTo(rid, anchor: .center) }
                                                }
                                            },
                                            onReact: { emoji, remove in
                                                Task { await store.mutateDirectMessage(msg, action: remove ? "unreact" : "react", value: emoji) }
                                            },
                                            onLongPress: {
                                                UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                                                actionMessage = msg
                                            }
                                        )
                                        .padding(.top, grouped ? 0 : 4)
                                    }
                                    .id(msg.id)
                                }
                            }

                            if store.typingUsers.contains(friendId) {
                                HStack {
                                    TypingDotsView()
                                    Spacer()
                                }
                                .padding(.top, 4)
                            }

                            Color.clear
                                .frame(height: 1)
                                .id("dm_bottom_anchor")
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                    }
                    .scrollDismissesKeyboard(.interactively)
                    .onChange(of: messages.count) { _ in
                        guard !messages.isEmpty else { return }
                        let tail = messages.last?.id
                        if !initialScrolled {
                            initialScrolled = true
                            lastTailId = tail
                            DispatchQueue.main.async {
                                proxy.scrollTo("dm_bottom_anchor", anchor: .bottom)
                            }
                        } else if let tail, tail != lastTailId {
                            lastTailId = tail
                            withAnimation(.easeOut(duration: 0.2)) {
                                proxy.scrollTo("dm_bottom_anchor", anchor: .bottom)
                            }
                        }
                    }
                    .onChange(of: isInputFocused) { focused in
                        if focused {
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.18) {
                                withAnimation(.easeOut(duration: 0.2)) {
                                    proxy.scrollTo("dm_bottom_anchor", anchor: .bottom)
                                }
                            }
                        }
                    }
                    .onChange(of: searchMatchIdx) { idx in
                        let matches = searchMatches
                        if matches.indices.contains(idx) {
                            withAnimation { proxy.scrollTo(matches[idx], anchor: .center) }
                        }
                    }
                }

                composerBar
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .principal) {
                Button {
                    showProfile = true
                } label: {
                    HStack(spacing: 8) {
                        if let f = friend {
                            AvatarBadgeView(
                                name: f.effectiveDisplayName,
                                color: Color(hex: f.avatarColor),
                                size: 32,
                                avatarURL: store.fileURL(f.avatarFileId),
                                isOnline: f.isOnline
                            )
                            VStack(alignment: .leading, spacing: 1) {
                                Text(f.effectiveDisplayName)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundColor(.primary)
                                    .lineLimit(1)
                                Text(statusLine)
                                    .font(.caption2)
                                    .foregroundColor(statusColor)
                            }
                        }
                    }
                }
                .buttonStyle(.plain)
            }

            ToolbarItemGroup(placement: .navigationBarTrailing) {
                Button {
                    showSearch.toggle()
                    if !showSearch { searchQuery = "" }
                } label: {
                    Image(systemName: "magnifyingglass")
                }
                Button {
                    showGallery = true
                } label: {
                    Image(systemName: "photo.on.rectangle")
                }
                Button {
                    showSettings = true
                } label: {
                    Image(systemName: "gearshape")
                }
            }
        }
        .task(id: friendId) {
            initialScrolled = false
            lastTailId = nil
            await store.openDirectChat(friendId: friendId)
        }
        .onDisappear {
            store.sendTyping(toUserId: friendId, isTyping: false)
            store.closeDirectChat(friendId: friendId)
        }
        .onChange(of: pickedImageItem) { item in
            guard let item else { return }
            Task {
                if let data = try? await item.loadTransferable(type: Data.self) {
                    let jpeg = UIImage(data: data)?.jpegData(compressionQuality: 0.78) ?? data
                    await store.sendDirectMedia(toUserId: friendId, type: .image, data: jpeg, fileName: "photo_\(Int(Date().timeIntervalSince1970)).jpg", mimeType: "image/jpeg")
                }
                pickedImageItem = nil
            }
        }
        .onChange(of: pickedVideoItem) { item in
            guard let item else { return }
            Task {
                if let data = try? await item.loadTransferable(type: Data.self) {
                    await store.sendDirectMedia(toUserId: friendId, type: .video, data: data, fileName: "video_\(Int(Date().timeIntervalSince1970)).mp4", mimeType: "video/mp4")
                }
                pickedVideoItem = nil
            }
        }
        .fileImporter(isPresented: $showFileImporter, allowedContentTypes: [.item]) { res in
            if case .success(let url) = res {
                let accessed = url.startAccessingSecurityScopedResource()
                defer { if accessed { url.stopAccessingSecurityScopedResource() } }
                if let data = try? Data(contentsOf: url) {
                    let mime = "application/octet-stream"
                    Task {
                        await store.sendDirectMedia(toUserId: friendId, type: .file, data: data, fileName: url.lastPathComponent, mimeType: mime)
                    }
                }
            }
        }
        .fullScreenCover(isPresented: Binding(
            get: { viewingImage != nil },
            set: { if !$0 { viewingImage = nil } }
        )) {
            if let img = viewingImage {
                InAppImageViewer(url: img.url, fileName: img.name)
            }
        }
        .fullScreenCover(isPresented: Binding(
            get: { viewingVideo != nil },
            set: { if !$0 { viewingVideo = nil } }
        )) {
            if let vid = viewingVideo {
                InAppVideoViewer(url: vid.url, fileName: vid.name)
            }
        }
        .sheet(item: $actionMessage) { msg in
            let myReact = msg.reactions.first(where: { $0.userId == store.currentUser?.id })?.emoji
            MessageActionDialogSheet(
                previewText: msg.content.isEmpty ? (msg.fileName ?? "Tệp đính kèm") : msg.content,
                isMine: msg.fromUserId == store.currentUser?.id,
                isText: msg.type == .text,
                isDeleted: msg.isDeleted,
                isPinned: msg.isPinned,
                myReaction: myReact,
                onReact: { emoji, remove in
                    Task { await store.mutateDirectMessage(msg, action: remove ? "unreact" : "react", value: emoji) }
                },
                onReply: { replyMessage = msg; isInputFocused = true },
                onTogglePin: { Task { await store.mutateDirectMessage(msg, action: msg.isPinned ? "unpin" : "pin") } },
                onEdit: { editingMessage = msg; editDraft = msg.content },
                onDelete: { Task { await store.mutateDirectMessage(msg, action: "delete") } }
            )
        }
        .alert("Chỉnh sửa tin nhắn", isPresented: Binding(
            get: { editingMessage != nil },
            set: { if !$0 { editingMessage = nil } }
        )) {
            TextField("Nội dung mới", text: $editDraft)
            Button("Lưu") {
                if let m = editingMessage {
                    let clean = editDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !clean.isEmpty {
                        Task { await store.mutateDirectMessage(m, action: "edit", value: clean) }
                    }
                }
                editingMessage = nil
            }
            Button("Hủy", role: .cancel) { editingMessage = nil }
        }
        .sheet(isPresented: $showGallery) {
            let mediaItems: [GalleryMediaItem] = messages.compactMap { m in
                guard !m.isDeleted, let fid = m.fileId else { return nil }
                return GalleryMediaItem(id: m.id, type: m.type, fileId: fid, fileName: m.fileName ?? m.type.rawValue, fileSizeBytes: m.fileSizeBytes, timestamp: m.timestamp)
            }
            let links: [(String, Int64)] = messages.filter { !$0.isDeleted }.flatMap { m in
                ZagerFormatters.extractURLs(from: m.content).map { ($0, m.timestamp) }
            }
            ThreeTabGallerySheet(
                items: mediaItems,
                links: links,
                resolveURL: { store.fileURL($0) },
                onOpenImage: { u, n in viewingImage = (u, n) },
                onOpenVideo: { u, n in viewingVideo = (u, n) }
            )
        }
        .sheet(isPresented: $showProfile) {
            if let f = friend {
                DirectProfileSheet(friend: f)
            }
        }
        .sheet(isPresented: $showSettings) {
            if let f = friend {
                DirectChatSettingsSheet(friend: f) {
                    dismiss()
                }
            }
        }
    }

    private var statusLine: String {
        if !store.wsConnected { return "Đang kết nối lại..." }
        if store.typingUsers.contains(friendId) { return "Đang nhập..." }
        if friend?.isOnline == true { return "Đang trực tuyến" }
        return ZagerFormatters.formatLastSeenVi(friend?.lastSeenAt)
    }

    private var statusColor: Color {
        if !store.wsConnected { return .red }
        if store.typingUsers.contains(friendId) { return store.accentPreset.color }
        if friend?.isOnline == true { return .green }
        return .secondary
    }

    private var searchBarView: some View {
        HStack(spacing: 8) {
            TextField("Tìm trong cuộc trò chuyện...", text: $searchQuery)
                .textFieldStyle(.roundedBorder)
                .onChange(of: searchQuery) { _ in
                    searchMatchIdx = max(0, searchMatches.count - 1)
                }
            let matches = searchMatches
            Text(matches.isEmpty ? "0/0" : "\(min(searchMatchIdx, matches.count - 1) + 1)/\(matches.count)")
                .font(.caption.monospacedDigit())
                .foregroundColor(.secondary)
            Button {
                if !matches.isEmpty {
                    searchMatchIdx = (searchMatchIdx - 1 + matches.count) % matches.count
                }
            } label: {
                Image(systemName: "chevron.up")
            }
            Button {
                if !matches.isEmpty {
                    searchMatchIdx = (searchMatchIdx + 1) % matches.count
                }
            } label: {
                Image(systemName: "chevron.down")
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(.ultraThinMaterial)
    }

    private var pinnedBannerView: some View {
        let idx = min(pinnedIdx, max(0, pinnedMessages.count - 1))
        let pinned = pinnedMessages[idx]
        return HStack(spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                Text(pinnedMessages.count > 1 ? "📌 Tin nhắn đã ghim (\(idx + 1)/\(pinnedMessages.count))" : "📌 Tin nhắn đã ghim")
                    .font(.caption2.weight(.semibold))
                    .foregroundColor(store.accentPreset.color)
                Text(pinned.content.isEmpty ? (pinned.fileName ?? "Tệp đính kèm") : pinned.content)
                    .font(.caption)
                    .lineLimit(1)
            }
            Spacer()
            if pinnedMessages.count > 1 {
                Button {
                    pinnedIdx = (idx + 1) % pinnedMessages.count
                } label: {
                    Image(systemName: "chevron.down")
                        .font(.caption)
                }
            }
            Button("Bỏ ghim") {
                Task { await store.mutateDirectMessage(pinned, action: "unpin") }
            }
            .font(.caption.weight(.medium))
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(.ultraThinMaterial)
    }

    private var composerBar: some View {
        VStack(spacing: 0) {
            if let prog = store.uploadProgress {
                ProgressView(value: prog)
                if let label = store.transferStatusText {
                    Text(label)
                        .font(.caption2)
                        .foregroundColor(.secondary)
                        .padding(.vertical, 2)
                }
            }
            if let reply = replyMessage {
                HStack {
                    Text("↪ Trả lời: \(reply.content.prefix(50))")
                        .font(.caption)
                        .lineLimit(1)
                    Spacer()
                    Button("Hủy") { replyMessage = nil }
                        .font(.caption)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 6)
                .background(Color(.secondarySystemBackground))
            }
            if showAttachBar {
                HStack(spacing: 12) {
                    PhotosPicker(selection: $pickedImageItem, matching: .images) {
                        Label("Ảnh", systemImage: "photo")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(Color(.tertiarySystemBackground))
                            .clipShape(Capsule())
                    }
                    PhotosPicker(selection: $pickedVideoItem, matching: .videos) {
                        Label("Video", systemImage: "video")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(Color(.tertiarySystemBackground))
                            .clipShape(Capsule())
                    }
                    Button {
                        showAttachBar = false
                        showFileImporter = true
                    } label: {
                        Label("Tệp tin", systemImage: "doc")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .background(Color(.tertiarySystemBackground))
                            .clipShape(Capsule())
                    }
                    Spacer()
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(Color(.secondarySystemBackground).opacity(0.9))
            }
            if showEmojiBar {
                QuickEmojiBar { em in inputText += em }
            }
            HStack(spacing: 8) {
                Button {
                    showAttachBar.toggle()
                    if showAttachBar { showEmojiBar = false }
                } label: {
                    Image(systemName: "paperclip.circle.fill")
                        .font(.title2)
                        .foregroundColor(showAttachBar ? store.accentPreset.color : .secondary)
                }

                Button {
                    showEmojiBar.toggle()
                } label: {
                    Image(systemName: "face.smiling")
                        .font(.title3)
                        .foregroundColor(showEmojiBar ? store.accentPreset.color : .secondary)
                }

                TextField("Nhắn tin...", text: $inputText, axis: .vertical)
                    .lineLimit(1...4)
                    .focused($isInputFocused)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Color(.secondarySystemBackground))
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .onChange(of: inputText) { v in
                        store.sendTyping(toUserId: friendId, isTyping: !v.isEmpty)
                    }

                Button {
                    let msgText = inputText
                    let rid = replyMessage?.id
                    inputText = ""
                    replyMessage = nil
                    showEmojiBar = false
                    store.sendTyping(toUserId: friendId, isTyping: false)
                    Task { await store.sendDirectText(toUserId: friendId, text: msgText, replyToId: rid) }
                } label: {
                    Image(systemName: "arrow.up.circle.fill")
                        .font(.title)
                        .foregroundColor(inputText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? .secondary : store.accentPreset.color)
                }
                .disabled(inputText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
        }
        .background(.ultraThinMaterial)
    }
}

private struct DirectMessageBubble: View {
    let message: ChatMessage
    let isMe: Bool
    let bubbleColor: Color
    let fontSize: CGFloat
    let replyText: String?
    let fileURL: URL?
    let myId: String
    let onOpenImage: (URL) -> Void
    let onOpenVideo: (URL) -> Void
    let onOpenFile: (URL) -> Void
    let onJumpToReply: () -> Void
    let onReact: (String, Bool) -> Void
    let onLongPress: () -> Void

    private var textColor: Color { isMe ? Color(hex: 0x071014) : .primary }

    var body: some View {
        HStack {
            if isMe { Spacer(minLength: 48) }

            VStack(alignment: isMe ? .trailing : .leading, spacing: 3) {
                VStack(alignment: .leading, spacing: 5) {
                    if let replyText {
                        Button(action: onJumpToReply) {
                            Text("↪ \(replyText)")
                                .font(.caption2)
                                .foregroundColor(textColor.opacity(0.8))
                                .lineLimit(1)
                        }
                        .buttonStyle(.plain)
                    }

                    switch message.type {
                    case .text, .system, .call:
                        if message.isDeleted {
                            Text("Tin nhắn đã thu hồi")
                                .font(.system(size: fontSize))
                                .italic()
                                .foregroundColor(textColor.opacity(0.7))
                        } else {
                            RichMessageText(text: message.content, textColor: textColor, fontSize: fontSize)
                        }
                    case .image:
                        if !message.isDeleted, let fileURL {
                            AsyncImage(url: fileURL) { phase in
                                if case .success(let img) = phase {
                                    img.resizable().scaledToFill()
                                } else {
                                    ProgressView()
                                }
                            }
                            .frame(width: 220, height: 180)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .onTapGesture { onOpenImage(fileURL) }
                        } else {
                            Text("Tin nhắn đã thu hồi").italic().foregroundColor(textColor.opacity(0.7))
                        }
                    case .video:
                        if !message.isDeleted, let fileURL {
                            Button { onOpenVideo(fileURL) } label: {
                                HStack(spacing: 10) {
                                    Image(systemName: "play.circle.fill").font(.title2)
                                    VStack(alignment: .leading) {
                                        Text(message.fileName ?? "Video").font(.caption.weight(.semibold)).lineLimit(1)
                                        Text("Video • \(ZagerFormatters.formatFileSize(message.fileSizeBytes)) • Nhấn để phát")
                                            .font(.caption2).opacity(0.85)
                                    }
                                }
                                .foregroundColor(textColor)
                                .padding(8)
                                .background(Color.black.opacity(0.14))
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        } else {
                            Text("Tin nhắn đã thu hồi").italic().foregroundColor(textColor.opacity(0.7))
                        }
                    case .file, .audio:
                        if !message.isDeleted, let fileURL {
                            Button { onOpenFile(fileURL) } label: {
                                HStack(spacing: 10) {
                                    Image(systemName: message.type == .audio ? "waveform.circle.fill" : "doc.fill").font(.title3)
                                    VStack(alignment: .leading) {
                                        Text(message.fileName ?? "Tệp").font(.caption.weight(.semibold)).lineLimit(1)
                                        Text(ZagerFormatters.formatFileSize(message.fileSizeBytes)).font(.caption2).opacity(0.8)
                                    }
                                }
                                .foregroundColor(textColor)
                            }
                            .buttonStyle(.plain)
                        } else {
                            Text("Tin nhắn đã thu hồi").italic().foregroundColor(textColor.opacity(0.7))
                        }
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(isMe ? bubbleColor : Color(.secondarySystemBackground))
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .onLongPressGesture(perform: onLongPress)

                if !message.reactions.isEmpty && !message.isDeleted {
                    let grouped = Dictionary(grouping: message.reactions, by: \.emoji)
                    HStack(spacing: 4) {
                        ForEach(grouped.keys.sorted(), id: \.self) { emoji in
                            let list = grouped[emoji] ?? []
                            let mine = list.contains(where: { $0.userId == myId })
                            Button {
                                onReact(emoji, mine)
                            } label: {
                                Text(list.count > 1 ? "\(emoji) \(list.count)" : emoji)
                                    .font(.caption2)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 2)
                                    .background(mine ? bubbleColor.opacity(0.25) : Color(.secondarySystemBackground))
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                HStack(spacing: 4) {
                    if message.isPinned && !message.isDeleted {
                        Image(systemName: "pin.fill").font(.system(size: 9)).foregroundColor(.secondary)
                    }
                    if message.editedAt != nil && !message.isDeleted {
                        Text("đã sửa •").font(.caption2).foregroundColor(.secondary)
                    }
                    Text(ZagerFormatters.formatClockHm(message.timestamp))
                        .font(.caption2)
                        .foregroundColor(.secondary)
                    if isMe {
                        Text(message.status == "READ" ? "• đã đọc" : message.status == "DELIVERED" ? "• đã nhận" : "• đã gửi")
                            .font(.caption2)
                            .foregroundColor(.secondary)
                    }
                }
            }

            if !isMe { Spacer(minLength: 48) }
        }
    }
}

private struct DirectProfileSheet: View {
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss
    let friend: Friend

    var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                AvatarBadgeView(
                    name: friend.effectiveDisplayName,
                    color: Color(hex: friend.avatarColor),
                    size: 76,
                    avatarURL: store.fileURL(friend.avatarFileId),
                    isOnline: friend.isOnline
                )
                Text(friend.effectiveDisplayName).font(.title3.bold())
                Text("@\(friend.username)").font(.subheadline).foregroundColor(.secondary)
                if !friend.bio.isEmpty {
                    Text(friend.bio).font(.subheadline).multilineTextAlignment(.center).padding(.horizontal)
                }
                Text(friend.isOnline ? "● Đang trực tuyến" : ZagerFormatters.formatLastSeenVi(friend.lastSeenAt))
                    .font(.caption)
                    .foregroundColor(friend.isOnline ? .green : .secondary)
                Spacer()
            }
            .padding(.top, 28)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium])
    }
}

private struct DirectChatSettingsSheet: View {
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss
    let friend: Friend
    let onExitChat: () -> Void

    @State private var prefs = ChatPreferences()
    @State private var confirmClear = false
    @State private var confirmBlock = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Biệt danh (cả 2 đều thấy trong đoạn chat)") {
                    TextField("Biệt danh của \(friend.displayName)", text: $prefs.nickname)
                    TextField("Biệt danh của bạn", text: $prefs.myNickname)
                }

                Section("Giao diện cuộc trò chuyện") {
                    Picker("Hình nền", selection: $prefs.wallpaper) {
                        ForEach(WallpaperPreset.allCases) { wp in
                            Text(wp.labelVi).tag(wp.rawValue)
                        }
                    }
                    HStack {
                        Text("Màu bong bóng")
                        Spacer()
                        ForEach(AccentPreset.allCases) { p in
                            let selected = prefs.accentColor == p.colorHex
                            Circle()
                                .fill(p.color)
                                .frame(width: 24, height: 24)
                                .overlay(Circle().stroke(selected ? Color.primary : .clear, lineWidth: 2))
                                .onTapGesture { prefs.accentColor = p.colorHex }
                        }
                    }
                }

                Section("Tùy chọn nhanh") {
                    Toggle("Ghim cuộc trò chuyện", isOn: $prefs.pinned)
                    Toggle("Tắt thông báo", isOn: $prefs.muted)
                    Toggle("Ẩn xem trước tin nhắn", isOn: $prefs.hidePreview)
                }

                Section {
                    Button(role: .destructive) { confirmClear = true } label: {
                        Label("Xóa tin nhắn (chỉ phía bạn)", systemImage: "trash")
                    }
                    Button(role: .destructive) { confirmBlock = true } label: {
                        Label("Chặn \(friend.displayName)", systemImage: "hand.raised")
                    }
                }
            }
            .onAppear {
                prefs = store.activeDmPrefs
            }
            .confirmationDialog("Xóa tin nhắn phía bạn?", isPresented: $confirmClear, titleVisibility: .visible) {
                Button("Xóa trên máy bạn", role: .destructive) {
                    Task {
                        await store.clearDirectHistory(friendId: friend.id)
                        dismiss()
                    }
                }
                Button("Hủy", role: .cancel) {}
            }
            .confirmationDialog("Chặn \(friend.displayName)?", isPresented: $confirmBlock, titleVisibility: .visible) {
                Button("Chặn", role: .destructive) {
                    Task {
                        if await store.blockUser(userId: friend.id) {
                            dismiss()
                            onExitChat()
                        }
                    }
                }
                Button("Hủy", role: .cancel) {}
            }
            .navigationTitle("Tùy chọn chat")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Lưu") {
                        Task {
                            await store.saveDirectPreferences(friendId: friend.id, prefs: prefs)
                            dismiss()
                        }
                    }
                }
            }
        }
    }
}
