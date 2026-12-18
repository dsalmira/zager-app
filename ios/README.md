# Zager iOS (SwiftUI)

Ứng dụng iOS cho hệ thống nhắn tin **Zager**, dùng chung backend Cloudflare Worker (`https://zager-server.24hpage.workers.dev`).

## Tính năng Giai đoạn 1
- Đăng nhập / Đăng ký (`@username`) & giữ phiên tự động.
- Danh sách hội thoại gộp **Bạn bè + Nhóm**, bộ lọc (`Tất cả`, `Chưa đọc`, `Có tệp`, `Nhóm`), tìm kiếm bạn bè & tin nhắn, menu nhấn giữ (ghim, tắt thông báo, xóa phía mình, đổi tên/rời nhóm).
- Chat 1-1 & Chat Nhóm realtime qua WebSocket (`URLSessionWebSocketTask`):
  - Tự động đánh dấu đã đọc khi mở khung chat và khi nhận tin nhắn trong lúc đang mở chat.
  - Mở khung chat neo thẳng ở tin nhắn cuối, cuộn bám đáy theo bàn phím iOS.
  - Gửi ảnh, video, tệp tin (chunked upload 512KB/chunk); xem ảnh (pinch/double-tap zoom, lưu về Photos) & phát video (`AVPlayer`) ngay trong app.
  - Vuốt để trả lời, nhấn giữ để thả cảm xúc/sửa/thu hồi/ghim, bảng emoji nhanh, `@mention` trong nhóm, kho media 3 tab, đổi biệt danh 1-1, ảnh đại diện cá nhân/nhóm & phân quyền QTV nhóm.

## Build file `.ipa` (Unsigned) bằng GitHub Actions
1. Push mã nguồn lên GitHub (nhánh `main` hoặc `master`, hoặc chạy thủ công qua `workflow_dispatch`).
2. Workflow `.github/workflows/build.yml` (`build-ios` trên `macos-latest`) sẽ tự chạy `xcodegen generate` và `xcodebuild` với `CODE_SIGNING_ALLOWED=NO`.
3. Tải artifact **`Zager-iOS-ipa`** (`ios/Zager-iOS.ipa`) về và cài lên iPhone bằng **Sideloadly**, **AltStore**, **SideStore** hoặc **TrollStore**.
