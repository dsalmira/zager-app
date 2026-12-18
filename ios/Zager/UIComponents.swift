import SwiftUI
import AVKit
import UIKit

// MARK: - Avatar Badge

struct AvatarBadgeView: View {
    let name: String
    let color: Color
    let size: CGFloat
    let avatarURL: URL?
    var isOnline: Bool = false

    private var initials: String {
        let parts = name.trimmingCharacters(in: .whitespacesAndNewlines)
            .split(separator: " ")
            .map(String.init)
        if parts.count >= 2, let f = parts.first?.first, let l = parts.last?.first {
            return "\(f)\(l)".uppercased()
        }
        if let first = parts.first {
            return String(first.prefix(2)).uppercased()
        }
        return "Z"
    }

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            ZStack {
                Circle()
                    .fill(color.opacity(0.22))
                    .overlay(Circle().stroke(color.opacity(0.55), lineWidth: 1))
                Text(initials)
                    .font(.system(size: size * 0.36, weight: .bold))
                    .foregroundColor(color)

                if let avatarURL {
                    AsyncImage(url: avatarURL) { phase in
                        if case .success(let img) = phase {
                            img.resizable().scaledToFill()
                        }
                    }
                    .clipShape(Circle())
                }
            }
            .frame(width: size, height: size)

            if isOnline {
                Circle()
                    .fill(Color(hex: 0xFF22C55E))
                    .frame(width: size * 0.27, height: size * 0.27)
                    .overlay(Circle().stroke(Color(.systemBackground), lineWidth: 2))
            }
        }
    }
}

// MARK: - Wallpaper Background

struct WallpaperBackgroundView: View {
    let wallpaper: String

    var body: some View {
        let clean = wallpaper.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        switch clean {
        case "aurora":
            LinearGradient(colors: [Color(hex: 0xFF062C30), Color(hex: 0xFF102A43), Color(hex: 0xFF0B1120)], startPoint: .topLeading, endPoint: .bottomTrailing)
        case "sunset":
            LinearGradient(colors: [Color(hex: 0xFF431407), Color(hex: 0xFF7C2D12), Color(hex: 0xFF1E1B4B)], startPoint: .top, endPoint: .bottom)
        case "ocean":
            LinearGradient(colors: [Color(hex: 0xFF082F49), Color(hex: 0xFF0C4A6E), Color(hex: 0xFF0F172A)], startPoint: .topLeading, endPoint: .bottomTrailing)
        case "forest":
            LinearGradient(colors: [Color(hex: 0xFF052E16), Color(hex: 0xFF064E3B), Color(hex: 0xFF0F172A)], startPoint: .top, endPoint: .bottom)
        case "midnight":
            LinearGradient(colors: [Color(hex: 0xFF020617), Color(hex: 0xFF1E1B4B)], startPoint: .top, endPoint: .bottom)
        case "rose":
            LinearGradient(colors: [Color(hex: 0xFF4C0519), Color(hex: 0xFF831843), Color(hex: 0xFF1F2937)], startPoint: .topLeading, endPoint: .bottomTrailing)
        default:
            if let custom = Color(hexString: clean) {
                custom
            } else {
                Color(.systemBackground)
            }
        }
    }
}

// MARK: - Date Separator & Typing Dots

struct DateSeparatorPill: View {
    let label: String

    var body: some View {
        Text(label)
            .font(.caption2.weight(.semibold))
            .foregroundColor(.secondary)
            .padding(.horizontal, 12)
            .padding(.vertical, 4)
            .background(Color(.secondarySystemBackground).opacity(0.85))
            .clipShape(Capsule())
            .frame(maxWidth: .infinity)
            .padding(.vertical, 6)
    }
}

struct TypingDotsView: View {
    @State private var phase = 0
    @State private var timer: Timer?

    var body: some View {
        HStack(spacing: 5) {
            ForEach(0..<3, id: \.self) { idx in
                Circle()
                    .fill(Color.secondary)
                    .frame(width: 7, height: 7)
                    .opacity(phase == idx ? 1.0 : 0.35)
                    .scaleEffect(phase == idx ? 1.15 : 0.85)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(Color(.secondarySystemBackground))
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .onAppear {
            timer?.invalidate()
            timer = Timer.scheduledTimer(withTimeInterval: 0.35, repeats: true) { _ in
                withAnimation(.easeInOut(duration: 0.25)) {
                    phase = (phase + 1) % 3
                }
            }
        }
        .onDisappear {
            timer?.invalidate()
            timer = nil
        }
    }
}

// MARK: - Swipe To Reply

struct SwipeToReplyRow<Content: View>: View {
    let enabled: Bool
    let onReply: () -> Void
    @ViewBuilder let content: () -> Content

    @State private var offsetX: CGFloat = 0
    @State private var triggered = false

    var body: some View {
        ZStack(alignment: .leading) {
            if offsetX > 10 {
                Image(systemName: "arrowshape.turn.up.left.fill")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(.accentColor)
                    .frame(width: 32, height: 32)
                    .background(Color.accentColor.opacity(0.18))
                    .clipShape(Circle())
                    .padding(.leading, 8)
            }

            content()
                .offset(x: offsetX)
                .simultaneousGesture(
                    DragGesture(minimumDistance: 16)
                        .onChanged { value in
                            guard enabled else { return }
                            guard abs(value.translation.width) > abs(value.translation.height) * 1.25 else { return }
                            let clamped = min(max(0, value.translation.width), 72)
                            offsetX = clamped
                            if !triggered && clamped >= 52 {
                                triggered = true
                                UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                            }
                        }
                        .onEnded { _ in
                            if triggered || offsetX >= 52 {
                                onReply()
                            }
                            withAnimation(.spring(response: 0.25, dampingFraction: 0.8)) {
                                offsetX = 0
                            }
                            triggered = false
                        }
                )
        }
    }
}

// MARK: - Quick Emoji Picker Bar

struct QuickEmojiBar: View {
    let onPick: (String) -> Void
    private let emojis = ["😀","😂","🥰","😎","😭","😡","👍","❤️","🔥","🎉","🙏","👏","🤔","🥳","😮","😢","💯","✨"]

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(emojis, id: \.self) { emoji in
                    Button {
                        onPick(emoji)
                    } label: {
                        Text(emoji)
                            .font(.title3)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 5)
                            .background(Color(.tertiarySystemBackground))
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
        }
        .background(Color(.secondarySystemBackground).opacity(0.85))
    }
}

// MARK: - Rich Message Text (URL Links)

struct RichMessageText: View {
    let text: String
    let textColor: Color
    let fontSize: CGFloat

    var body: some View {
        if let attr = try? AttributedString(markdown: text, options: .init(interpretedSyntax: .inlineOnlyPreservingWhitespace)) {
            Text(attr)
                .font(.system(size: fontSize))
                .foregroundColor(textColor)
                .tint(textColor)
        } else {
            Text(text)
                .font(.system(size: fontSize))
                .foregroundColor(textColor)
        }
    }
}

// MARK: - Fullscreen In-App Image & Video Viewers

struct InAppImageViewer: View {
    let url: URL
    let fileName: String
    @Environment(\.dismiss) private var dismiss

    @State private var scale: CGFloat = 1.0
    @State private var lastScale: CGFloat = 1.0
    @State private var saveToast: String?

    var body: some View {
        ZStack(alignment: .top) {
            Color.black.ignoresSafeArea()

            AsyncImage(url: url) { phase in
                switch phase {
                case .success(let img):
                    img
                        .resizable()
                        .scaledToFit()
                        .scaleEffect(scale)
                        .gesture(
                            MagnificationGesture()
                                .onChanged { val in
                                    scale = min(max(1.0, lastScale * val), 5.0)
                                }
                                .onEnded { _ in
                                    lastScale = scale
                                    if scale <= 1.02 { scale = 1.0; lastScale = 1.0 }
                                }
                        )
                        .onTapGesture(count: 2) {
                            withAnimation(.spring(response: 0.25)) {
                                if scale > 1.0 {
                                    scale = 1.0; lastScale = 1.0
                                } else {
                                    scale = 2.5; lastScale = 2.5
                                }
                            }
                        }
                case .failure:
                    VStack(spacing: 8) {
                        Image(systemName: "photo.badge.exclamationmark")
                            .font(.largeTitle)
                            .foregroundColor(.white.opacity(0.7))
                        Text("Không thể tải ảnh").foregroundColor(.white.opacity(0.8))
                    }
                default:
                    ProgressView().tint(.white)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            HStack {
                Text(fileName)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(.white)
                    .lineLimit(1)
                Spacer()
                Button {
                    Task { await saveImageToPhotos() }
                } label: {
                    Image(systemName: "square.and.arrow.down")
                        .font(.title3)
                        .foregroundColor(.white)
                        .padding(8)
                }
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.title2)
                        .foregroundColor(.white.opacity(0.9))
                        .padding(8)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .background(Color.black.opacity(0.45))

            if let saveToast {
                Text(saveToast)
                    .font(.caption.weight(.semibold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                    .background(Color.black.opacity(0.8))
                    .clipShape(Capsule())
                    .padding(.top, 64)
            }
        }
    }

    private func saveImageToPhotos() async {
        do {
            let (data, _) = try await URLSession.shared.data(from: url)
            if let uiImage = UIImage(data: data) {
                UIImageWriteToSavedPhotosAlbum(uiImage, nil, nil, nil)
                saveToast = "Đã lưu ảnh vào Thư viện"
            } else {
                saveToast = "Không đọc được dữ liệu ảnh"
            }
        } catch {
            saveToast = "Lưu ảnh thất bại"
        }
        try? await Task.sleep(nanoseconds: 2_000_000_000)
        saveToast = nil
    }
}

struct InAppVideoViewer: View {
    let url: URL
    let fileName: String
    @Environment(\.dismiss) private var dismiss
    @State private var player: AVPlayer?

    var body: some View {
        ZStack(alignment: .top) {
            Color.black.ignoresSafeArea()

            if let player {
                VideoPlayer(player: player)
                    .ignoresSafeArea()
            } else {
                ProgressView().tint(.white)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }

            HStack {
                Text(fileName)
                    .font(.subheadline.weight(.medium))
                    .foregroundColor(.white)
                    .lineLimit(1)
                Spacer()
                ShareLink(item: url) {
                    Image(systemName: "square.and.arrow.up")
                        .font(.title3)
                        .foregroundColor(.white)
                        .padding(8)
                }
                Button {
                    player?.pause()
                    dismiss()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.title2)
                        .foregroundColor(.white.opacity(0.9))
                        .padding(8)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .background(Color.black.opacity(0.45))
        }
        .onAppear {
            let av = AVPlayer(url: url)
            self.player = av
            av.play()
        }
        .onDisappear {
            player?.pause()
            player = nil
        }
    }
}

// MARK: - 3-Tab Media Gallery Sheet

struct ThreeTabGallerySheet: View {
    let items: [GalleryMediaItem]
    let links: [(String, Int64)]
    let resolveURL: (String) -> URL?
    let onOpenImage: (URL, String) -> Void
    let onOpenVideo: (URL, String) -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL

    @State private var tab = 0

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Danh mục", selection: $tab) {
                    Text("Ảnh & Video").tag(0)
                    Text("Tệp tin").tag(1)
                    Text("Liên kết").tag(2)
                }
                .pickerStyle(.segmented)
                .padding()

                if tab == 0 {
                    let media = items.filter { $0.type == .image || $0.type == .video }
                    if media.isEmpty {
                        Spacer()
                        Text("Chưa có ảnh hoặc video nào.").foregroundColor(.secondary)
                        Spacer()
                    } else {
                        ScrollView {
                            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: 3), spacing: 6) {
                                ForEach(media) { item in
                                    if let url = resolveURL(item.fileId) {
                                        Button {
                                            dismiss()
                                            if item.type == .image {
                                                onOpenImage(url, item.fileName)
                                            } else {
                                                onOpenVideo(url, item.fileName)
                                            }
                                        } label: {
                                            ZStack {
                                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                                    .fill(Color(.secondarySystemBackground))
                                                if item.type == .image {
                                                    AsyncImage(url: url) { phase in
                                                        if case .success(let img) = phase {
                                                            img.resizable().scaledToFill()
                                                        } else {
                                                            ProgressView()
                                                        }
                                                    }
                                                } else {
                                                    VStack(spacing: 4) {
                                                        Image(systemName: "play.circle.fill")
                                                            .font(.title)
                                                            .foregroundColor(.accentColor)
                                                        Text(item.fileName)
                                                            .font(.caption2)
                                                            .lineLimit(1)
                                                            .padding(.horizontal, 4)
                                                    }
                                                }
                                            }
                                            .frame(height: 112)
                                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                            .padding(.horizontal)
                        }
                    }
                } else if tab == 1 {
                    let files = items.filter { $0.type == .file || $0.type == .audio }
                    if files.isEmpty {
                        Spacer()
                        Text("Chưa có tệp tin nào.").foregroundColor(.secondary)
                        Spacer()
                    } else {
                        List(files) { item in
                            Button {
                                if let url = resolveURL(item.fileId) { openURL(url) }
                            } label: {
                                HStack {
                                    Image(systemName: item.type == .audio ? "waveform" : "doc.fill")
                                        .foregroundColor(.accentColor)
                                    VStack(alignment: .leading) {
                                        Text(item.fileName).lineLimit(1)
                                        Text(ZagerFormatters.formatFileSize(item.fileSizeBytes))
                                            .font(.caption)
                                            .foregroundColor(.secondary)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if links.isEmpty {
                        Spacer()
                        Text("Chưa có liên kết nào.").foregroundColor(.secondary)
                        Spacer()
                    } else {
                        List(Array(links.enumerated()), id: \.offset) { _, pair in
                            Button {
                                if let u = URL(string: pair.0) { openURL(u) }
                            } label: {
                                HStack {
                                    Image(systemName: "link").foregroundColor(.accentColor)
                                    VStack(alignment: .leading) {
                                        Text(pair.0).lineLimit(2).font(.subheadline)
                                        Text(ZagerFormatters.formatTimeShort(pair.1))
                                            .font(.caption2).foregroundColor(.secondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Kho phương tiện")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") { dismiss() }
                }
            }
        }
    }
}

// MARK: - Message Action Sheet (Long-Press)

struct MessageActionDialogSheet: View {
    let previewText: String
    let isMine: Bool
    let isText: Bool
    let isDeleted: Bool
    let isPinned: Bool
    let myReaction: String?
    let onReact: (String, Bool) -> Void
    let onReply: () -> Void
    let onTogglePin: () -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void
    @Environment(\.dismiss) private var dismiss

    private let quickReactions = ["❤️", "👍", "😂", "😮", "😢"]

    var body: some View {
        NavigationStack {
            List {
                if !isDeleted {
                    Section {
                        HStack(spacing: 12) {
                            ForEach(quickReactions, id: \.self) { emoji in
                                let active = myReaction == emoji
                                Button {
                                    onReact(emoji, active)
                                    dismiss()
                                } label: {
                                    Text(emoji)
                                        .font(.title2)
                                        .padding(8)
                                        .background(active ? Color.accentColor.opacity(0.25) : Color(.secondarySystemBackground))
                                        .clipShape(Circle())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.vertical, 4)
                    } header: {
                        Text(previewText).lineLimit(1)
                    }
                }

                Section {
                    if !isDeleted {
                        Button { onReply(); dismiss() } label: {
                            Label("Trả lời", systemImage: "arrowshape.turn.up.left")
                        }
                        Button { onTogglePin(); dismiss() } label: {
                            Label(isPinned ? "Bỏ ghim tin nhắn" : "Ghim tin nhắn", systemImage: isPinned ? "pin.slash" : "pin")
                        }
                        if isMine && isText {
                            Button { onEdit(); dismiss() } label: {
                                Label("Chỉnh sửa", systemImage: "pencil")
                            }
                        }
                    }
                    if isMine && !isDeleted {
                        Button(role: .destructive) { onDelete(); dismiss() } label: {
                            Label("Thu hồi tin nhắn", systemImage: "trash")
                        }
                    }
                }
            }
            .navigationTitle("Tùy chọn tin nhắn")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Đóng") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium])
    }
}
