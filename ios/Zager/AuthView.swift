import SwiftUI

struct AuthView: View {
    @EnvironmentObject var store: ZagerStore

    @State private var isRegisterMode = true
    @State private var displayName = ""
    @State private var username = ""
    @State private var password = ""
    @State private var bio = ""
    @State private var showPassword = false
    @State private var isLoading = false
    @State private var errorMessage: String?

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [
                    store.accentPreset.color.opacity(0.22),
                    Color(.systemBackground),
                    Color(.systemBackground)
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            ScrollView {
                VStack(spacing: 20) {
                    VStack(alignment: .leading, spacing: 18) {
                        HStack(spacing: 14) {
                            ZStack {
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .fill(store.accentPreset.color)
                                    .frame(width: 52, height: 52)
                                Text("Z")
                                    .font(.system(size: 28, weight: .black))
                                    .foregroundColor(Color(hex: 0x071014))
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Zager")
                                    .font(.title.bold())
                                Text("Nhắn tin, gọi video HD & gửi tệp nhanh")
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            }
                        }

                        Picker("Chế độ", selection: $isRegisterMode) {
                            Text("Tạo tài khoản").tag(true)
                            Text("Đăng nhập").tag(false)
                        }
                        .pickerStyle(.segmented)
                        .onChange(of: isRegisterMode) { _ in errorMessage = nil }

                        VStack(spacing: 12) {
                            if isRegisterMode {
                                TextField("Tên hiển thị (VD: Minh Tuấn)", text: $displayName)
                                    .textFieldStyle(.roundedBorder)
                            }

                            HStack(spacing: 6) {
                                Text("@").foregroundColor(.secondary)
                                TextField("Tên đăng nhập", text: $username)
                                    .textInputAutocapitalization(.never)
                                    .autocorrectionDisabled()
                            }
                            .padding(10)
                            .background(Color(.tertiarySystemBackground))
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                            HStack {
                                if showPassword {
                                    TextField("Mật khẩu (tối thiểu 4 ký tự)", text: $password)
                                } else {
                                    SecureField("Mật khẩu (tối thiểu 4 ký tự)", text: $password)
                                }
                                Button {
                                    showPassword.toggle()
                                } label: {
                                    Image(systemName: showPassword ? "eye.slash" : "eye")
                                        .foregroundColor(.secondary)
                                }
                            }
                            .padding(10)
                            .background(Color(.tertiarySystemBackground))
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                            if isRegisterMode {
                                TextField("Giới thiệu ngắn (tùy chọn)", text: $bio)
                                    .textFieldStyle(.roundedBorder)

                                VStack(alignment: .leading, spacing: 8) {
                                    Text("Màu chủ đạo & đại diện")
                                        .font(.caption.weight(.medium))
                                        .foregroundColor(.secondary)
                                    HStack(spacing: 12) {
                                        ForEach(AccentPreset.allCases) { preset in
                                            let selected = preset == store.accentPreset
                                            Button {
                                                store.accentPreset = preset
                                            } label: {
                                                ZStack {
                                                    Circle()
                                                        .fill(preset.color)
                                                        .frame(width: 34, height: 34)
                                                        .overlay(
                                                            Circle().stroke(selected ? Color.primary : .clear, lineWidth: 2.5)
                                                        )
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
                            }
                        }

                        if let errorMessage {
                            Text(errorMessage)
                                .font(.caption)
                                .foregroundColor(.red)
                        }

                        Button {
                            submit()
                        } label: {
                            Group {
                                if isLoading {
                                    ProgressView()
                                        .tint(Color(hex: 0x071014))
                                } else {
                                    Text(isRegisterMode ? "Tạo tài khoản Zager" : "Đăng nhập")
                                        .font(.headline)
                                }
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 13)
                            .background(store.accentPreset.color)
                            .foregroundColor(Color(hex: 0x071014))
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                        .disabled(isLoading)
                    }
                    .padding(20)
                    .background(.ultraThinMaterial)
                    .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 24, style: .continuous)
                            .stroke(Color.primary.opacity(0.08), lineWidth: 1)
                    )
                    .shadow(color: .black.opacity(0.18), radius: 20, y: 10)
                }
                .padding(.horizontal, 20)
                .padding(.vertical, 36)
            }
        }
    }

    private func submit() {
        isLoading = true
        errorMessage = nil
        Task {
            let err: String?
            if isRegisterMode {
                err = await store.register(username: username, displayName: displayName, password: password, bio: bio)
            } else {
                err = await store.login(username: username, password: password)
            }
            errorMessage = err
            isLoading = false
        }
    }
}
