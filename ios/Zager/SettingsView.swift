import SwiftUI
import PhotosUI
import UIKit

struct SettingsView: View {
    @EnvironmentObject var store: ZagerStore
    @Environment(\.dismiss) private var dismiss

    @State private var selectedAvatarItem: PhotosPickerItem?
    @State private var healthStatus: String?
    @State private var checkingHealth = false

    var body: some View {
        NavigationStack {
            List {
                if let user = store.currentUser {
                    Section("Tài khoản của bạn") {
                        HStack(spacing: 14) {
                            AvatarBadgeView(
                                name: user.displayName,
                                color: Color(hex: user.avatarColor),
                                size: 60,
                                avatarURL: store.fileURL(user.avatarFileId)
                            )
                            VStack(alignment: .leading, spacing: 3) {
                                Text(user.displayName).font(.headline)
                                Text("@\(user.username)").font(.subheadline).foregroundColor(.secondary)
                                if !user.bio.isEmpty {
                                    Text(user.bio).font(.caption).foregroundColor(.secondary).lineLimit(2)
                                }
                            }
                        }
                        .padding(.vertical, 4)

                        PhotosPicker(selection: $selectedAvatarItem, matching: .images) {
                            Label("Đổi ảnh đại diện", systemImage: "photo")
                        }
                        .onChange(of: selectedAvatarItem) { newItem in
                            guard let newItem else { return }
                            Task {
                                if let data = try? await newItem.loadTransferable(type: Data.self) {
                                    let jpeg = compressJPEG(data: data) ?? data
                                    await store.uploadAndSetMyAvatar(imageData: jpeg)
                                }
                                selectedAvatarItem = nil
                            }
                        }

                        if user.avatarFileId != nil {
                            Button(role: .destructive) {
                                Task { await store.removeMyAvatar() }
                            } label: {
                                Label("Gỡ ảnh đại diện", systemImage: "trash")
                            }
                        }
                    }
                }

                Section("Giao diện & Cỡ chữ") {
                    Toggle("Chế độ tối (Dark Mode)", isOn: $store.darkMode)

                    VStack(alignment: .leading, spacing: 10) {
                        Text("Màu chủ đạo: \(store.accentPreset.labelVi)")
                            .font(.subheadline)
                        HStack(spacing: 14) {
                            ForEach(AccentPreset.allCases) { preset in
                                let selected = preset == store.accentPreset
                                Button {
                                    store.accentPreset = preset
                                } label: {
                                    ZStack {
                                        Circle()
                                            .fill(preset.color)
                                            .frame(width: 34, height: 34)
                                            .overlay(Circle().stroke(selected ? Color.primary : .clear, lineWidth: 2.5))
                                        if selected {
                                            Image(systemName: "checkmark")
                                                .font(.caption.bold())
                                                .foregroundColor(Color(hex: 0x071014))
                                        }
                                    }
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(.vertical, 4)

                    Picker("Cỡ chữ tin nhắn", selection: $store.chatFontSize) {
                        ForEach(ChatFontSizeOption.allCases) { opt in
                            Text(opt.labelVi).tag(opt)
                        }
                    }
                }

                Section("Máy chủ Cloudflare") {
                    Text(ZagerAPIClient.defaultServerURL)
                        .font(.caption)
                        .foregroundColor(.secondary)
                    Button {
                        checkingHealth = true
                        Task {
                            healthStatus = (try? await store.api.checkHealth()) ?? "Không kết nối được"
                            checkingHealth = false
                        }
                    } label: {
                        HStack {
                            Text("Kiểm tra kết nối máy chủ")
                            Spacer()
                            if checkingHealth { ProgressView() }
                        }
                    }
                    if let healthStatus {
                        Text(healthStatus).font(.caption).foregroundColor(.green)
                    }
                }

                Section {
                    Button(role: .destructive) {
                        store.logout()
                        dismiss()
                    } label: {
                        Label("Đăng xuất", systemImage: "rectangle.portrait.and.arrow.right")
                    }
                }
            }
            .navigationTitle("Cài đặt")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Xong") { dismiss() }
                }
            }
        }
    }

    private func compressJPEG(data: Data) -> Data? {
        guard let img = UIImage(data: data) else { return nil }
        return img.jpegData(compressionQuality: 0.78)
    }
}
