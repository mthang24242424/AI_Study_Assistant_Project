# DESIGN SYSTEM — AI Study Assistant

Tài liệu chuẩn hóa giao diện (UI/UX) cho hệ thống **AI Study Assistant**, phiên bản **1.2**, tổng hợp theo [SRS.md](./SRS.md) (v1.3), [ARCHITECTURE.md](./ARCHITECTURE.md) (v1.2) và định hướng **Clean SaaS / Modern EdTech Workspace**.

---

## 1. Tech Stack UI đã chốt
- **Framework:** ReactJS + TypeScript + Vite
- **Component Library:** Ant Design (`antd`) — dùng `ConfigProvider` + Design Tokens làm chuẩn duy nhất (không trộn Tailwind/shadcn để tránh xung đột style).
- **Icons:** `lucide-react` kết hợp icon trạng thái của Ant Design khi cần.
- **Charts (Analytics):** `recharts`.
- **State:** React Context + `useState` (ADR-02).

---

## 2. Bảng màu (Color Palette)

| Vai trò | Hex | Ghi chú |
|---|---|---|
| Primary (Brand / CTA) | `#2563EB` | Indigo/Blue hiện đại cho nút chính, link, active menu |
| Primary Hover | `#1D4ED8` | Trạng thái hover cho action chính |
| Ink / Dark | `#0F172A` | Tiêu đề, chữ chính, điểm nhấn thương hiệu |
| Muted Text | `#64748B` | Phụ đề, mô tả, metadata |
| App Background | `#F8FAFC` | Nền tổng thể vùng nội dung |
| Subtle Surface | `#F1F5F9` | Nền badge, hover item, vùng phụ |
| Card / Surface | `#FFFFFF` | Nền thẻ, modal, sidebar, header |
| Border | `#E2E8F0` | Viền mảnh cho card, header, sidebar |
| Success / Warning / Error | `#16A34A` / `#D97706` / `#DC2626` | Trạng thái đúng/sai, cảnh báo hạn nộp, lỗi |

---

## 3. Typography & Spacing

- **Font chữ:** `'Inter', ui-sans-serif, system-ui, -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif`
- **Thang khoảng cách (8px-aligned):** `4px`, `8px`, `12px`, `16px`, `24px`, `32px`
- **Bo góc (Border Radius):**
  - Input / Button / Menu item: `8px–10px`
  - Card / Modal / Auth Panel: `12px–14px`
- **Độ nổi (Elevation):** Ưu tiên viền mảnh (`1px solid #E2E8F0`) kết hợp bóng đổ rất nhẹ (`0 1px 2px rgba(15, 23, 42, 0.04)`).

---

## 4. Kiến trúc Layout & Màn hình

1. **Auth Pages (`/login`, `/register`):**
   - Bố cục 2 cột trên Desktop (panel giới thiệu hệ thống bên trái + card form đăng nhập/đăng ký sạch sẽ bên phải), tự thu gọn thành 1 cột trên Mobile (`375×812`).
2. **Main App Layout (Sau đăng nhập):**
   - **Sidebar cố định bên trái (`240px`):** Logo *AI Study Assistant*, điều hướng chính: *Tổng quan*, *Môn học*, *Bộ đề*, *Lịch sử thi*, *Hồ sơ cá nhân*. Tự chuyển thành `Drawer` trên Mobile (`< 768px`).
   - **Top Header (`64px`):** Nút mở menu (Mobile), tiêu đề ngữ cảnh, menu người dùng (Avatar chữ cái đầu, họ tên, email, đi tới Hồ sơ, nút Đăng xuất).
   - **Content Area:** Nền `#F8FAFC`, padding `24px` (Desktop) / `16px` (Mobile), max-width hợp lý để đọc thoải mái.
3. **Nguyên tắc riêng cho màn hình Thi thử (`/exam/:attemptId`):**
   - Không thiết kế giống Dashboard nhiều widget; ưu tiên **tập trung tuyệt đối** vào câu hỏi, 4 lựa chọn A/B/C/D, đồng hồ đếm ngược, trạng thái đồng bộ đáp án và bảng điều hướng câu.

---

## 5. Yêu cầu trạng thái UX (NFR-03, NFR-14, NFR-15, NFR-16)
- Mọi thao tác bất đồng bộ có trạng thái `loading` rõ ràng (spin/button loading).
- Luôn xử lý đủ `empty`, `error` (thông báo tiếng Việt rõ ràng, không lộ stack trace), và `success`.
- Mọi thao tác xóa có hộp thoại xác nhận (`Modal.confirm`).
- Hỗ trợ responsive tối thiểu ở `1920×1080` (Desktop) và `375×812` (Mobile).

---

## 6. Lịch sử cập nhật giao diện
- **v1.2 (đồng bộ SRS v1.3 / ARCHITECTURE v1.2):**
  - **Tech stack thực tế:** Triển khai bằng React 19 + TypeScript + Vite 8 + TanStack Router + Tailwind CSS v4 + shadcn/ui (Radix).
  - **Chọn số câu hỏi linh hoạt:** Đổi dropdown `5/10/15` thành hàng nút chọn nhanh **`5, 10, 15, 20, 30, 40, 50, 60`** kèm ô nhập số tùy chọn (`1–60`), hiển thị ghi chú tự động chia 2 đợt khi chọn trên 25 câu; đồng bộ ở trang Cài đặt.
  - **Xem trước đề dài:** Bảng số thứ tự câu hỏi trong màn hình Xem trước có vùng cuộn (`max-h-72 overflow-y-auto`) để hiển thị gọn bộ đề 40–60 câu.
  - **Hộp thoại “Sinh thêm câu (AI)” trên trang Chi tiết bộ đề:** Cho phép chọn tài liệu đã có, tải file mới hoặc dán văn bản; lọc theo chương/chủ đề; xem trước, chỉnh sửa, xóa bớt câu rồi nối trực tiếp vào cuối bộ đề (tối đa 300 câu/bộ đề).
