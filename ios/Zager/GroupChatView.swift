import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import UIKit

struct GroupChatView: View {
    let groupId: String
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    @State private var inputText = ""
    @State private var replyingTo: GroupChatMessage?
    @State private var actionMessage: GroupChatMessage?
    @State private var editingMessage: GroupChatMessage?
    @State private var editDraft = ""

    @State private var showEmojiBar = false
    @State private var showAttachBar = false
    @State private var showSearch = false
    @State private var searchQuery = ""
    @State private var searchMatchIdx = 0
    @State private var pinnedIdx = 0
    @State private var showGallery = false
    @State private var showSettings = false

    @State private var pickedImageItem: PhotosPickerItem?
    @State private var pickedVideoItem: PhotosPickerItem?
    @State private var showFileImporter = false

    @State private var viewingImage: (url: URL, name: String)?
    @State private var viewingVideo: (url: URL, name: String)?

    @State private var initialScrolled = false
    @State private var lastTailId: String?
    @FocusState private var isInputFocused: Bool

    private var group: GroupInfo? {
        store.groups.first(where: { $0.id == groupId })
    }

    private var messages: [GroupChatMessage] { store.groupMessages }

    private var messageMap: [String: GroupChatMessage] {
        Dictionary(uniqueKeysWithValues: messages.map { ($0.id, $0) })
    }

    private var memberMap: [String: GroupMember] {
        Dictionary(uniqueKeysWithValues: (group?.members ?? []).map { ($0.id, $0) })
    }

    private var pinnedMessages: [GroupChatMessage] {
        messages.filter { $0.isPinned && !$0.isDeleted }
    }

    private var searchMatches: [String] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return [] }
        return messages.filter {
            !$0.isDeleted && ($0.content.lowercased().contains(q) || ($0.fileName?.lowercased().contains(q) == true))
        }.map(\.id)
    }

    private var mentionQuery: String? {
        guard let atIdx = inputText.lastIndex(of: "@") else { return nil }
        let after = String(inputText[inputText.index(after: atIdx)...])
        if after.contains(" ") || after.contains("\n") { return nil }
        return after.lowercased()
    }

    private var mentionCandidates: [GroupMember] {
        guard let q = mentionQuery, let g = group else { return [] }
        let meId = store.currentUser?.id
        return g.members.filter {
            $0.id != meId && (q.isEmpty || $0.username.lowercased().contains(q) || $0.displayName.lowercased().contains(q))
        }
    }

    private var bubbleAccent: Color {
        if let hex = group?.accentColor { return Color(hex: hex) }
        return store.accentPreset.color
    }

    var body: some View {
        ZStack {
            WallpaperBackgroundView(wallpaper: group?.wallpaper ?? "")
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
                                    Task { await store.loadOlderGroupMessages(groupId: groupId) }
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
                                    let sender = memberMap[msg.fromUserId]
                                    let senderName = sender?.displayName ?? msg.senderName

                                    SwipeToReplyRow(enabled: !msg.isDeleted) {
                                        replyingTo = msg
                                        isInputFocused = true
                                    } content: {
                                        GroupMessageBubble(
                                            message: msg,
                                            isMe: isMe,
                                            grouped: grouped,
                                            senderName: senderName,
                                            senderAvatarURL: store.fileURL(sender?.avatarFileId ?? msg.senderAvatarFileId),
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
                                                Task { await store.mutateGroupMessage(groupId: groupId, message: msg, action: remove ? "unreact" : "react", value: emoji) }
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

                            Color.clear
                                .frame(height: 1)
                                .id("grp_bottom_anchor")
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
                                proxy.scrollTo("grp_bottom_anchor", anchor: .bottom)
                            }
                        } else if let tail, tail != lastTailId {
                            lastTailId = tail
                            withAnimation(.easeOut(duration: 0.2)) {
                                proxy.scrollTo("grp_bottom_anchor", anchor: .bottom)
                            }
                        }
                    }
                    .onChange(of: isInputFocused) { focused in
                        if focused {
                            DispatchQueue.main.asyncAfter(deadline: .now() + 0.18) {
                                withAnimation(.easeOut(duration: 0.2)) {
                                    proxy.scrollTo("grp_bottom_anchor", anchor: .bottom)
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
                    showSettings = true
                } label: {
                    HStack(spacing: 8) {
                        if let g = group {
                            AvatarBadgeView(
                                name: g.name,
                                color: Color(hex: 0xFF0EA5E9),
                                size: 32,
                                avatarURL: store.fileURL(g.avatarFileId)
                            )
                            VStack(alignment: .leading, spacing: 1) {
                                Text(g.name)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundColor(.primary)
                                    .lineLimit(1)
                                Text("\(g.members.count) thành viên")
                                    .font(.caption2)
                                    .foregroundColor(.secondary)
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
        .task(id: groupId) {
            initialScrolled = false
            lastTailId = nil
            await store.openGroupChat(groupId: groupId)
        }
        .onDisappear {
            store.closeGroupChat(groupId: groupId)
        }
        .onChange(of: pickedImageItem) { item in
            guard let item else { return }
            Task {
                if let data = try? await item.loadTransferable(type: Data.self) {
                    let jpeg = UIImage(data: data)?.jpegData(compressionQuality: 0.78) ?? data
                    await store.sendGroupMedia(groupId: groupId, type: .image, data: jpeg, fileName: "group_photo_\(Int(Date().timeIntervalSince1970)).jpg", mimeType: "image/jpeg")
                }
                pickedImageItem = nil
            }
        }
        .onChange(of: pickedVideoItem) { item in
            guard let item else { return }
            Task {
                if let data = try? await item.loadTransferable(type: Data.self) {
                    await store.sendGroupMedia(groupId: groupId, type: .video, data: data, fileName: "group_video_\(Int(Date().timeIntervalSince1970)).mp4", mimeType: "video/mp4")
                }
                pickedVideoItem = nil
            }
        }
        .fileImporter(isPresented: $showFileImporter, allowedContentTypes: [.item]) { res in
            if case .success(let url) = res {
                let accessed = url.startAccessingSecurityScopedResource()
                defer { if accessed { url.stopAccessingSecurityScopedResource() } }
                if let data = try? Data(contentsOf: url) {
                    Task {
                        await store.sendGroupMedia(groupId: groupId, type: .file, data: data, fileName: url.lastPathComponent, mimeType: "application/octet-stream")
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
                    Task { await store.mutateGroupMessage(groupId: groupId, message: msg, action: remove ? "unreact" : "react", value: emoji) }
                },
                onReply: { replyingTo = msg; isInputFocused = true },
                onTogglePin: { Task { await store.mutateGroupMessage(groupId: groupId, message: msg, action: msg.isPinned ? "unpin" : "pin") } },
                onEdit: { editingMessage = msg; editDraft = msg.content },
                onDelete: { Task { await store.mutateGroupMessage(groupId: groupId, message: msg, action: "delete") } }
            )
        }
        .alert("Chỉnh sửa tin nhắn nhóm", isPresented: Binding(
            get: { editingMessage != nil },
            set: { if !$0 { editingMessage = nil } }
        )) {
            TextField("Nội dung mới", text: $editDraft)
            Button("Lưu") {
                if let m = editingMessage {
                    let clean = editDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                    if !clean.isEmpty {
                        Task { await store.mutateGroupMessage(groupId: groupId, message: m, action: "edit", value: clean) }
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
        .sheet(isPresented: $showSettings) {
            if let g = group {
                GroupSettingsSheet(group: g) {
                    dismiss()
                }
            }
        }
    }

    private var searchBarView: some View {
        HStack(spacing: 8) {
            TextField("Tìm trong nhóm...", text: $searchQuery)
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
            } label: { Image(systemName: "chevron.up") }
            Button {
                if !matches.isEmpty {
                    searchMatchIdx = (searchMatchIdx + 1) % matches.count
                }
            } label: { Image(systemName: "chevron.down") }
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
                    Image(systemName: "chevron.down").font(.caption)
                }
            }
            Button("Bỏ ghim") {
                Task { await store.mutateGroupMessage(groupId: groupId, message: pinned, action: "unpin") }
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
            if let reply = replyingTo {
                HStack {
                    Text("↪ Trả lời \(reply.senderName): \(reply.content.prefix(40))")
                        .font(.caption)
                        .lineLimit(1)
                    Spacer()
                    Button("Hủy") { replyingTo = nil }.font(.caption)
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 6)
                .background(Color(.secondarySystemBackground))
            }
            if !mentionCandidates.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(mentionCandidates) { m in
                            Button {
                                if let atIdx = inputText.lastIndex(of: "@") {
                                    inputText = String(inputText[..<atIdx]) + "@\(m.username) "
                                }
                            } label: {
                                Text("@\(m.username) (\(m.displayName))")
                                    .font(.caption.weight(.medium))
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 5)
                                    .background(Color(.secondarySystemBackground))
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                }
                .background(.ultraThinMaterial)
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

                TextField("Nhắn tin nhóm...", text: $inputText, axis: .vertical)
                    .lineLimit(1...4)
                    .focused($isInputFocused)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Color(.secondarySystemBackground))
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))

                Button {
                    let msgText = inputText
                    let rid = replyingTo?.id
                    inputText = ""
                    replyingTo = nil
                    showEmojiBar = false
                    Task { await store.sendGroupText(groupId: groupId, text: msgText, replyToId: rid) }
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

private struct GroupMessageBubble: View {
    let message: GroupChatMessage
    let isMe: Bool
    let grouped: Bool
    let senderName: String
    let senderAvatarURL: URL?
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
        HStack(alignment: .bottom, spacing: 6) {
            if isMe { Spacer(minLength: 48) }

            if !isMe {
                if grouped {
                    Spacer().frame(width: 28)
                } else {
                    AvatarBadgeView(
                        name: senderName,
                        color: Color(hex: 0xFF64748B),
                        size: 28,
                        avatarURL: senderAvatarURL
                    )
                }
            }

            VStack(alignment: isMe ? .trailing : .leading, spacing: 3) {
                if !isMe && !grouped {
                    Text(senderName)
                        .font(.caption2.weight(.medium))
                        .foregroundColor(.secondary)
                        .padding(.leading, 4)
                }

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
                    let groupedReact = Dictionary(grouping: message.reactions, by: \.emoji)
                    HStack(spacing: 4) {
                        ForEach(groupedReact.keys.sorted(), id: \.self) { emoji in
                            let list = groupedReact[emoji] ?? []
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
                }
            }

            if !isMe { Spacer(minLength: 48) }
        }
    }
}

private struct GroupSettingsSheet: View {
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss
    let group: GroupInfo
    let onLeftGroup: () -> Void

    @State private var nameDraft = ""
    @State private var allowAll = true
    @State private var allowedIds: Set<String> = []
    @State private var wallpaper = ""
    @State private var pinned = false
    @State private var muted = false
    @State private var selectedAvatarItem: PhotosPickerItem?
    @State private var confirmClear = false
    @State private var confirmLeave = false

    private var meId: String { store.currentUser?.id ?? "" }
    private var isAdmin: Bool { group.isAdmin(userId: meId) }
    private var canEditInfo: Bool { group.canEditInfo(userId: meId) }

    var body: some View {
        NavigationStack {
            Form {
                if canEditInfo {
                    Section("Thông tin nhóm") {
                        TextField("Tên nhóm", text: $nameDraft)
                        Button("Lưu tên nhóm") {
                            let clean = nameDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                            if !clean.isEmpty {
                                Task { await store.renameGroup(groupId: group.id, name: clean) }
                            }
                        }
                        PhotosPicker(selection: $selectedAvatarItem, matching: .images) {
                            Label("Đổi ảnh đại diện nhóm", systemImage: "photo")
                        }
                        .onChange(of: selectedAvatarItem) { item in
                            guard let item else { return }
                            Task {
                                if let data = try? await item.loadTransferable(type: Data.self) {
                                    let jpeg = UIImage(data: data)?.jpegData(compressionQuality: 0.78) ?? data
                                    await store.changeGroupAvatar(groupId: group.id, imageData: jpeg)
                                }
                                selectedAvatarItem = nil
                            }
                        }
                        if group.avatarFileId != nil {
                            Button(role: .destructive) {
                                Task { await store.removeGroupAvatar(groupId: group.id) }
                            } label: {
                                Label("Gỡ ảnh nhóm", systemImage: "trash")
                            }
                        }
                    }
                } else {
                    Section {
                        Text("Quản trị viên đã giới hạn quyền đổi tên và ảnh đại diện nhóm.")
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                }

                if isAdmin {
                    Section("Phân quyền đổi tên & ảnh nhóm") {
                        Toggle("Cho phép mọi thành viên đổi", isOn: $allowAll)
                        if !allowAll {
                            ForEach(group.members.filter { $0.id != group.ownerId && $0.role != "ADMIN" }) { m in
                                Button {
                                    if allowedIds.contains(m.id) { allowedIds.remove(m.id) } else { allowedIds.insert(m.id) }
                                } label: {
                                    HStack {
                                        Text(m.displayName).foregroundColor(.primary)
                                        Spacer()
                                        Image(systemName: allowedIds.contains(m.id) ? "checkmark.circle.fill" : "circle")
                                            .foregroundColor(allowedIds.contains(m.id) ? .accentColor : .secondary)
                                    }
                                }
                            }
                        }
                        Button("Áp dụng phân quyền") {
                            Task { await store.updateGroupPermissions(groupId: group.id, allowAll: allowAll, allowedIds: Array(allowedIds)) }
                        }
                    }
                }

                Section("Giao diện & Tùy chọn") {
                    Picker("Hình nền nhóm", selection: $wallpaper) {
                        ForEach(WallpaperPreset.allCases) { wp in
                            Text(wp.labelVi).tag(wp.rawValue)
                        }
                    }
                    .onChange(of: wallpaper) { val in
                        Task { await store.updateGroupPreferences(groupId: group.id, wallpaper: val) }
                    }
                    Toggle("Ghim nhóm lên đầu", isOn: $pinned)
                        .onChange(of: pinned) { val in
                            Task { await store.updateGroupPreferences(groupId: group.id, pinned: val) }
                        }
                    Toggle("Tắt thông báo nhóm", isOn: $muted)
                        .onChange(of: muted) { val in
                            Task { await store.updateGroupPreferences(groupId: group.id, muted: val) }
                        }
                }

                Section("Thành viên (\(group.members.count))") {
                    ForEach(group.members) { m in
                        HStack {
                            AvatarBadgeView(name: m.displayName, color: Color(hex: 0xFF64748B), size: 32, avatarURL: store.fileURL(m.avatarFileId))
                            VStack(alignment: .leading) {
                                Text(m.displayName).font(.subheadline)
                                Text(m.id == group.ownerId ? "Trưởng nhóm" : (m.role == "ADMIN" ? "Quản trị viên" : "Thành viên"))
                                    .font(.caption2)
                                    .foregroundColor(.secondary)
                            }
                            Spacer()
                            if isAdmin && m.id != group.ownerId && m.id != meId {
                                Menu("Quản lý") {
                                    if group.ownerId == meId {
                                        Button(m.role == "ADMIN" ? "Hạ xuống thành viên" : "Cấp quyền QTV") {
                                            Task { await store.setGroupMember(groupId: group.id, userId: m.id, action: m.role == "ADMIN" ? "demote" : "promote") }
                                        }
                                    }
                                    Button("Xóa khỏi nhóm", role: .destructive) {
                                        Task { await store.setGroupMember(groupId: group.id, userId: m.id, action: "remove") }
                                    }
                                }
                                .font(.caption)
                            }
                        }
                    }
                    let joinable = store.friends.filter { f in !group.members.contains(where: { $0.id == f.id }) }
                    if !joinable.isEmpty {
                        Menu("Thêm bạn vào nhóm") {
                            ForEach(joinable) { f in
                                Button(f.displayName) {
                                    Task { await store.setGroupMember(groupId: group.id, userId: f.id, action: "add") }
                                }
                            }
                        }
                    }
                }

                Section {
                    Button(role: .destructive) { confirmClear = true } label: {
                        Label("Xóa tin nhắn nhóm (chỉ phía bạn)", systemImage: "trash")
                    }
                    Button(role: .destructive) { confirmLeave = true } label: {
                        Label("Rời nhóm", systemImage: "rectangle.portrait.and.arrow.right")
                    }
                }
            }
            .onAppear {
                nameDraft = group.name
                allowAll = group.allowMemberInfoEdit
                allowedIds = Set(group.infoEditUserIds)
                wallpaper = group.wallpaper
                pinned = group.pinned
                muted = group.muted
            }
            .confirmationDialog("Xóa tin nhắn nhóm phía bạn?", isPresented: $confirmClear, titleVisibility: .visible) {
                Button("Xóa trên máy bạn", role: .destructive) {
                    Task {
                        await store.clearGroupHistory(groupId: group.id)
                        dismiss()
                    }
                }
                Button("Hủy", role: .cancel) {}
            }
            .confirmationDialog("Rời nhóm \(group.name)?", isPresented: $confirmLeave, titleVisibility: .visible) {
                Button("Rời nhóm", role: .destructive) {
                    Task {
                        if await store.leaveGroup(groupId: group.id) {
                            dismiss()
                            onLeftGroup()
                        }
                    }
                }
                Button("Hủy", role: .cancel) {}
            }
            .navigationTitle("Cài đặt nhóm")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") { dismiss() }
                }
            }
        }
    }
}
