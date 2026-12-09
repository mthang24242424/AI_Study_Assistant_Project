# AI Study Assistant

Bộ khung monorepo theo SRS 1.1 và ARCHITECTURE: React + Vite + Ant Design, Spring Boot modular monolith, PostgreSQL, local file storage và Gemini API chỉ được gọi từ backend.

## Thư mục

- `frontend/` — giao diện, chia theo feature/nghiệp vụ; `app/` cho route/provider/layout, `shared/` cho phần dùng chung.
- `backend/` — API Spring Boot. Mỗi module nghiệp vụ giữ controller, DTO, service, repository và entity của module đó.
- `backend/src/main/resources/db/migration/` — migration schema PostgreSQL (Flyway).
- `storage/uploads/` — file PDF/TXT nội bộ khi chạy local; không phục vụ tĩnh công khai.
- `docs/` — SRS, kiến trúc và các quyết định triển khai.
- `work/` — scratch/intermediate, không phải mã nguồn.

## Quyết định kiến trúc đã chốt

- UI: Ant Design; state: React Context/useState.
- Auth: JWT trong cookie HttpOnly, SameSite=Lax, Secure trên production; CSRF token qua header.
- Xóa Subject/Quiz theo soft delete; giữ lịch sử Attempt và snapshot.
- Attempt review tạo snapshot độc lập từ các câu sai của lượt nguồn.
- AI preview lưu tạm trong PostgreSQL có owner và thời hạn.
- Upload ở `storage/uploads/` qua cấu hình `UPLOAD_DIR`, không public.
- PDF: Apache PDFBox 3.x, nhúng font TrueType hỗ trợ tiếng Việt.

## Trình tự triển khai

1. Khởi tạo Vite và Spring Boot; thêm cấu hình môi trường mẫu và PostgreSQL/Flyway.
2. Tạo migration schema theo SRS, bổ sung bảng AI preview, soft-delete và snapshot review.
3. Triển khai auth/CSRF và kiểm tra quyền sở hữu, sau đó subject/document.
4. Làm sinh đề AI theo luồng validate → preview → người dùng xác nhận lưu.
5. Xây quiz, attempt/snapshot/chấm điểm, review, analytics và PDF export.

## Chạy môi trường phát triển (Windows PowerShell)

Yêu cầu: Git, Java 21, Node.js/npm và Docker Desktop.

1. Tạo file môi trường local và khởi động PostgreSQL:

   ```powershell
   Copy-Item .env.example .env
   docker compose up -d postgres
   ```

2. Chạy Spring Boot từ thư mục `backend/` (Maven Wrapper tự tải Maven khi cần):

   ```powershell
   Set-Location .\backend
   .\mvnw.cmd spring-boot:run
   ```

   Backend chạy tại `http://localhost:8080`; OpenAPI UI ở
   `http://localhost:8080/swagger-ui.html`.

3. Mở terminal khác để chạy Vite:

   ```powershell
   Set-Location .\frontend
   npm install
   npm run dev
   ```

   Vite chạy tại `http://localhost:5173` và proxy các request `/api` đến
   Backend trên cổng 8080. Axios client dùng base URL `/api` và gửi cookie
   cùng request để hỗ trợ auth cookie/CSRF theo kiến trúc.

Không commit `.env`, `storage/uploads/*` hoặc thư mục `target/`. Chỉ đưa
`.env.example` (không chứa secret thật) vào Git.

## Bảo mật

Không commit secret thật. API key Gemini và JWT secret phải nằm ngoài Git. Backend là nơi kiểm tra ownership, deadline, rate limit và nội dung file.
