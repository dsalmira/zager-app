import SwiftUI

@main
struct ZagerApp: App {
    @StateObject private var store = ZagerStore()

    var body: some Scene {
        WindowGroup {
            RootContentView()
                .environmentObject(store)
                .preferredColorScheme(store.darkMode ? .dark : .light)
                .tint(store.accentPreset.color)
        }
    }
}

struct RootContentView: View {
    @EnvironmentObject var store: ZagerStore

    var body: some View {
        Group {
            if store.restoringSession {
                ZStack {
                    Color(.systemBackground).ignoresSafeArea()
                    VStack(spacing: 14) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 18, style: .continuous)
                                .fill(store.accentPreset.color)
                                .frame(width: 64, height: 64)
                            Text("Z")
                                .font(.system(size: 32, weight: .black))
                                .foregroundColor(Color(hex: 0x071014))
                        }
                        ProgressView()
                        Text("Đang kết nối Zager...")
                            .font(.subheadline)
                            .foregroundColor(.secondary)
                    }
                }
            } else if store.authToken == nil || store.currentUser == nil {
                AuthView()
                    .transition(.opacity)
            } else {
                ConversationsView()
                    .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.22), value: store.restoringSession)
        .animation(.easeInOut(duration: 0.22), value: store.authToken != nil)
        .alert("Thông báo", isPresented: Binding(
            get: { store.alertMessage != nil },
            set: { if !$0 { store.alertMessage = nil } }
        )) {
            Button("Đóng", role: .cancel) { store.alertMessage = nil }
        } message: {
            Text(store.alertMessage ?? "")
        }
    }
}
