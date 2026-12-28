# HANDOVER.md — Báo Cáo Nghiệm Thu & Bàn Giao Dự Án (AI Study Assistant)

## 1. Hiện trạng Ban đầu (Kết quả Chẩn đoán Bước 1)

Qua kiểm toán toàn bộ mã nguồn Frontend, Backend, cấu hình và đối chiếu với `docs/SRS.md` (v1.2), `docs/ARCHITECTURE.md` (v1.1) và `AGENTS.md`, dự án ban đầu tồn tại các vấn đề chính sau:

1. **Lỗi Biên dịch TypeScript & Linter Frontend:**
   - `npx tsc --noEmit` lỗi **33 lỗi** (thiếu import `Bell` trong `PageLayout.tsx`, lỗi strict index/undefined tại `Widgets.tsx`, `QuizGenerationComponents.tsx`, `vite.config.ts`, `ExamTakingPage.test.tsx`, và 21 lỗi từ các component mock cũ).
   - `npm run lint` (`oxlint`) lỗi **20 lỗi** (`react(purity)` gọi `new Date()` khi render ở `Widgets.tsx`, `QuizGeneratorPage.tsx` dài 1.064 dòng vượt giới hạn 600 dòng, `no-unsafe-type-assertion`, `no-unnecessary-type-conversion`).
2. **Bảo mật & Cấu hình:**
   - `.env.example` bị dán nhầm một `GEMINI_API_KEY` thật (vi phạm NFR-06).
   - Giới hạn upload bị lệch lên **50 MB** ở cả Frontend và Backend dù `SRS.md` (mục 9.2) và `AGENTS.md` chốt **10 MB**; Frontend có `docx-extractor.ts` tự giải nén `.docx` giả danh `.txt` và bỏ qua kiểm tra dung lượng (vi phạm BR-15).
3. **Code dang dở, Mock Data & Tính năng chưa nối giao diện:**
   - Còn tồn đọng `mockData.ts` và 4 file/component mock tiếng Anh không còn route nào gọi (`QuizPages.tsx`, `ExamPages.tsx`, `AnalyticsPage.tsx`, `SubjectDetailPage` trong `SubjectPages.tsx`).
   - API **Sao chép bộ đề** (`duplicateQuiz` — FR-5.5) và tùy chọn **Trộn thứ tự câu hỏi** (`shuffle_questions` — FR-6.3) đã viết sẵn ở Backend & API Client nhưng chưa có nút/checkbox trên giao diện `QuizDetailPage` & `QuizLibraryPage`.
   - Giao diện Dashboard (`Widgets.tsx`), Auth (`SettingsAuthPages.tsx`), Root/Error (`__root.tsx`, `error-page.ts`) còn lẫn tiếng Anh, 2 dropdown giả không bấm được và trục Y biểu đồ lệch tỷ lệ; các tùy chọn `weeklyGoalHours` và `studyReminders` chưa nối vào Dashboard & Header.
4. **Lỗi Nghiệp vụ & Ngoại lệ Backend:**
   - `ApiExceptionHandler` chưa bắt `AIResponseValidationException` và `MethodArgumentTypeMismatchException` / `MissingServletRequestParameterException`, dẫn đến trả về **HTTP 500** thay vì **HTTP 400**.
   - `SubjectService.delete` chưa dọn metadata và file vật lý `study_documents` khi xóa mềm môn học (vi phạm BR-05); `DocumentService.upload` mở `@Transactional` DB xuyên suốt lúc trích xuất file & ghi đĩa.
   - `AiRateLimitService` chưa khóa `last_request_at` ngay khi tiếp nhận yêu cầu (BR-02) và không hoàn lượt khi Gemini lỗi.
   - `AttemptEngineService` ném `409` ở `GET /api/attempts/{id}/result` kể cả khi lượt thi đã quá hạn `deadline_at` thay vì tự chấm `TIMEOUT` (BR-04), và chưa cập nhật cột `attempt_answers.is_correct`.
   - `AnalyticsService` chưa làm tròn `ROUND(AVG(score), 2)`, chưa phân tách rõ chỉ số `NORMAL` vs `WRONG_ANSWER_REVIEW` ở `overview` (BR-12), và `commonMistakes` chưa lọc môn/bộ đề đã xóa mềm.
   - `PdfExportService` có thể văng `IllegalArgumentException` (HTTP 500) khi gặp ký tự Unicode ngoài glyph `NotoSans.ttf` hoặc làm mất ngắt dòng `\n`.
   - `DevDemoDataSeeder` làm "sống lại" môn/đề demo đã bị xóa mềm sau khi khởi động lại và có tài liệu mẫu < 150 ký tự (BR-01), bộ đề mẫu 4 câu (BR-08).

---

## 2. Toàn bộ Các Hạng mục Đã Hoàn thiện & Sửa lỗi

### Backend (`BE-01`, `BE-02`, `BE-03` + Fix Review Sâu)
- **Bảo mật & Exception Handler:** Đã xóa sạch key lộ trong `.env.example`; bổ sung handler trả `HTTP 400` cho `AIResponseValidationException`, `MethodArgumentTypeMismatchException`, `MissingServletRequestParameterException`; `AuthService.updateFullName` dùng `saveAndFlush`.
- **AI Rate Limit & Nhận diện môn học:** `AiRateLimitService` khóa cooldown 30s ngay lúc `checkAndReserve` và hoàn lại lượt ngày (`releaseOnFailure`) nếu Gemini lỗi; `SubjectDetectionService` dùng cơ chế cooldown độc lập (5s/user, fallback mượt về từ khóa) để **không** làm xung đột cooldown 30s hay tiêu tốn lượt sinh đề của `QuizGenerationService`.
- **Subject, Document (10 MB) & PDF Export:** `SubjectService.delete` xóa metadata `study_documents` và dọn file vật lý sau khi commit (`afterCommit`); đồng bộ giới hạn **10 MB** ở `application-dev.yml` và `DocumentExtractionService`; `DocumentService.upload` dùng `TransactionTemplate` tách bước trích xuất/lưu đĩa ra ngoài transaction DB; `PdfExportService` giữ ngắt dòng `\n`, bẻ từ dài và thay thế an toàn ký tự ngoài bảng glyph `NotoSans.ttf`.
- **Attempt Auto-Timeout & Analytics:** `AttemptEngineService` cập nhật `attempt_answers.is_correct` khi chấm bài, tự động chốt `TIMEOUT` cho lượt quá hạn trên `/result`, `/attempts` và `AnalyticsService`; `AnalyticsService` và `QuizManagementService` làm tròn `ROUND(AVG(score), 2)`, tách rõ chỉ số `normal_*` / `review_*` trong `AnalyticsOverviewResponse` và lọc bỏ môn/đề đã xóa mềm trong `commonMistakes`.
- **Demo Seeder:** Đổi sang `ON CONFLICT DO NOTHING`, mở rộng 4 tài liệu mẫu ≥ 150 ký tự và nâng toàn bộ 8 bộ đề mẫu lên 5 câu/đề.

### Frontend (`FE-01`, `FE-02`, `FE-03`, `FE-04`)
- **Dọn sạch Mock Data & Fix `tsc`/`oxlint`:** Xóa hoàn toàn `mockData.ts`, `QuizPages.tsx`, `ExamPages.tsx`, `AnalyticsPage.tsx`, `docx-extractor.ts` và hàm chết `SubjectDetailPage`; tách `QuizGeneratorPage.tsx` sang `QuizPreviewSection.tsx` dưới 600 dòng; sửa toàn bộ 33 lỗi `tsc` và 20 lỗi `oxlint`.
- **Việt hóa 100% & Nối luồng dữ liệu thật:** Việt hóa Shell (`__root.tsx`, `error-page.ts`), Dashboard (`Widgets.tsx` — đồng bộ trục Y theo mục tiêu học hàng tuần `weeklyGoalHours`, bỏ dropdown giả), `AppHeader.tsx` (tôn trọng `studyReminders`, điều hướng tìm kiếm thông minh), `SettingsAuthPages.tsx` (đồng bộ `fullName`, active tab, Việt hóa `AuthFrame`) và `AnalyticsDashboardPage.tsx` (hiển thị phân tách lượt thi thường vs ôn câu sai).
- **Chuẩn hóa Upload PDF/TXT 10 MB:** Đồng bộ `document-helpers.ts`, `subject-detect.ts`, `DocumentDialogs.tsx`, `DocumentsPage.tsx`, `SubjectDocumentsPage.tsx`, `QuizGeneratorPage.tsx` chỉ nhận `PDF`/`TXT` tối đa `10 MB`.
- **Nối tính năng Sao chép đề & Trộn câu hỏi:** Gắn nút **Sao chép đề** (`duplicateQuiz`) và checkbox **Trộn thứ tự câu hỏi** (`shuffle_questions`) trên cả `QuizDetailPage.tsx` và `QuizLibraryPage.tsx`.

### Kết quả Nghiệm thu Tự động (100% PASS)
- **Backend (`.\mvnw.cmd test`):** `66/66` tests passed (`0 failures`, `0 errors`).
- **Frontend TypeScript (`npx tsc --noEmit`):** `0` errors.
- **Frontend Linter (`npm run lint`):** `0` errors, `0` warnings trên `121` files.
- **Frontend Tests (`npm test`):** `22/22` tests passed (`5` test files).
- **Frontend Production Build (`npm run build`):** Thành công (exit code `0`).

---

## 3. Hướng dẫn Cách Chạy Dự án Hoàn chỉnh

### Bước 1: Chuẩn bị file môi trường `.env`
Nếu chưa có file `.env` ở thư mục gốc dự án:
```powershell
Copy-Item .env.example .env
```
Mở `.env` và điền `DB_PASSWORD`, `JWT_SECRET` (tối thiểu 32 ký tự ngẫu nhiên) và `GEMINI_API_KEY` (nếu dùng chức năng sinh đề AI).

### Bước 2: Khởi động PostgreSQL (Docker)
```powershell
docker compose up -d postgres
docker compose ps
```

### Bước 3: Khởi động Backend (Cổng `8081`)
Mở PowerShell thứ nhất:
```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```
- API & Swagger UI: `http://localhost:8081/swagger-ui.html`
- Tài khoản demo tạo sẵn ở profile `dev`: `demo@lumilearn.local` / `Demo1234!` (hoặc đăng ký tài khoản mới trên giao diện).

### Bước 4: Khởi động Frontend (Cổng `8080`)
Mở PowerShell thứ hai:
```powershell
Set-Location .\frontend
npm install
npm run dev
```
- Truy cập ứng dụng tại: `http://localhost:8080` (tự động proxy `/api` sang `http://localhost:8081`).

### Các lệnh Kiểm thử & Build lại khi cần
```powershell
# Backend (yêu cầu PostgreSQL đang chạy)
Set-Location .\backend
.\mvnw.cmd test

# Frontend
Set-Location .\frontend
npx tsc --noEmit
npm run lint
npm test
npm run build
```
