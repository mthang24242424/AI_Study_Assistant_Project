# AGENTS.md — AI Study Assistant

## 1. Tổng quan & Cấu trúc thư mục

**Dự án:** Web app hỗ trợ học tập — người dùng upload tài liệu (PDF/TXT), AI
sinh đề quiz tự động, làm bài, xem kết quả/phân tích và xuất PDF.

**Monorepo layout:**

```
/
├── frontend/          React 19 + Vite 8 + TanStack Router + Tailwind CSS v4 + shadcn/ui
│   └── src/
│       ├── routes/        Các page: dashboard, subjects, quizzes, documents,
│       │                  quiz-generator, exam, result, analytics, settings, auth
│       ├── components/    dashboard/, layout/, pages/, ui/ (shadcn)
│       ├── contexts/      React Context (auth, state toàn cục)
│       ├── hooks/         Custom hooks
│       ├── lib/           Axios client (base URL /api, withCredentials)
│       └── types/         TypeScript interfaces
│
├── backend/           Spring Boot 4.2 + Java 21, modular monolith
│   └── src/main/java/vn/studyassistant/
│       ├── auth/          Đăng ký/đăng nhập, JWT cookie, CSRF
│       ├── subject/       Môn học (soft-delete)
│       ├── document/      Upload & trích xuất nội dung PDF/TXT
│       ├── aigeneration/  Gọi Gemini API, validate, preview tạm
│       ├── quiz/          Quizzes (soft-delete)
│       ├── attempt/       Lượt làm bài + chấm điểm
│       ├── review/        Snapshot ôn tập từ câu sai
│       ├── analytics/     Thống kê kết quả
│       ├── export/        Xuất PDF (Apache PDFBox 3.x, font tiếng Việt)
│       ├── ai/            (placeholder)
│       └── common/        Shared utilities, exception handler, base classes
│   └── src/main/resources/
│       ├── application-dev.yml   Config chính (DB, JWT, Gemini, upload path)
│       └── db/migration/         Flyway migrations (V1__init_schema.sql, ...)
│
├── docs/              SRS.md, ARCHITECTURE.md, DESIGN.md — đặc tả & quyết định KT
├── storage/uploads/   File PDF/TXT upload — không public, không commit
├── docker-compose.yml PostgreSQL 17-alpine
├── .env               Biến môi trường local — không commit
└── .env.example       Mẫu biến môi trường — được commit
```

---

## 2. Quy ước code & Định dạng

- **Ngôn ngữ giao diện:** Tiếng Việt (label, placeholder, thông báo lỗi)
- **Backend package:** `vn.studyassistant.<module>` — mỗi module tự chứa
  controller, dto, service, repository, entity
- **API prefix:** tất cả endpoint bắt đầu bằng `/api/`
- **Auth:** JWT trong cookie `HttpOnly, SameSite=Lax`; CSRF token qua header
- **ID:** UUID cho mọi entity
- **Soft delete:** `deleted_at TIMESTAMPTZ` trên `subjects` và `quizzes`; không
  xóa vật lý
- **File type:** chỉ chấp nhận `PDF` và `TXT` (uppercase trong DB)
- **Độ khó quiz:** `EASY | MEDIUM | HARD` (uppercase)
- **Frontend:** TypeScript strict, format bằng Prettier, lint bằng oxlint
- **State:** React Context + useState; không dùng Redux/Zustand
- **UI components:** shadcn/ui (Radix + Tailwind) — không dùng Ant Design

---

## 3. Vùng cấm — Không được tự ý sửa

| File / Thư mục | Lý do |
|---|---|
| `backend/src/main/resources/db/migration/*.sql` | Flyway migration — chỉ thêm file mới, không sửa file đã có |
| `docs/SRS.md`, `docs/ARCHITECTURE.md` | Đặc tả gốc — chỉ cập nhật khi người dùng yêu cầu |
| `.env` | Secret thật — không đọc, không log, không commit |
| `storage/uploads/` | Dữ liệu người dùng — không xóa, không di chuyển |
| `frontend/src/routeTree.gen.ts` | File tự sinh bởi TanStack Router — không sửa tay |

---

## 4. Lệnh chạy & Kiểm thử

```powershell
# 1. Khởi động PostgreSQL
docker compose up -d postgres

# 2. Backend (cổng 8081; frontend dev server dùng cổng 8080)
Set-Location .\backend
.\mvnw.cmd spring-boot:run

# 3. Frontend (cổng 8080, proxy /api → localhost:8081)
Set-Location .\frontend
npm install       # lần đầu hoặc sau khi thêm dependency
npm run dev

# OpenAPI / Swagger UI
http://localhost:8081/swagger-ui.html
```

**Kiểm thử:**

```powershell
# Backend unit tests
Set-Location .\backend
.\mvnw.cmd test

# Frontend (single run, không watch)
Set-Location .\frontend
npm test          # = vitest run
```

**Build production frontend:**

```powershell
Set-Location .\frontend
npm run build
```

---

## 5. Trạng thái hiện tại (Tiến độ)

| Module | Trạng thái |
|---|---|
| Khung monorepo, cấu hình môi trường, Docker Compose | ✅ Xong |
| Schema DB (Flyway V1) — users, subjects, documents, quizzes, questions, attempts, review_snapshots, ai_previews | ✅ Xong |
| Auth (đăng ký / đăng nhập / JWT cookie / CSRF, bảo vệ route, hồ sơ, đăng xuất) | ✅ Hoàn thiện frontend và backend; bootstrap `/me`, CSRF cookie/header, báo lỗi form và cập nhật họ tên |
| Subject CRUD (soft-delete) | ✅ CRUD API và frontend tìm kiếm/tạo/sửa/xóa; ownership theo user hiện tại; soft delete Subject/Quiz cùng transaction, giữ Attempt/snapshot |
| Document upload & trích xuất PDF/TXT | ✅ Lưu file UUID trong `UPLOAD_DIR`, giới hạn 10 MB, kiểm tra MIME/nội dung/đuôi file, PDFBox + UTF-8, API ownership; trang chi tiết môn học có upload/xem/xóa và kiểm thử |
| AI generation — Gemini API, prompt tách biệt, kiểm tra 150–60.000 ký tự, rate limit, parse/validate JSON, retry một lần, auto-batching 2 đợt cho 26–60 câu và preview có ownership/expiry | ✅ Backend lưu/xác nhận preview trong PostgreSQL (`targetQuizId` trong JSONB cho luồng nối câu); `GEMINI_TIMEOUT=PT90S`, bỏ ép cứng `maxOutputTokens` (cấu hình tùy chọn `GEMINI_MAX_OUTPUT_TOKENS`), retry HTTP 5xx, fallback PDF File API → text trích xuất, lọc trùng mềm giữa các đợt; frontend chọn nhanh 5–60 câu hoặc nhập tay, xem và sửa câu hỏi trước khi lưu |
| Quiz/Question management | ✅ API danh sách phân trang, chi tiết owner, cập nhật metadata, xóa mềm bảo toàn snapshot, thống kê, sao chép bộ đề và sinh thêm/nối câu hỏi AI (tối đa 300 câu/bộ đề); owner sửa/xóa câu hỏi, chặn xóa câu cuối; frontend danh sách/lọc môn/chi tiết/sửa/xóa/sao chép/sinh thêm câu AI |
| Attempt — làm bài, kết quả & lịch sử | ✅ Backend snapshot, deadline 60 giây/câu, khôi phục, TIMEOUT/nộp idempotent, API kết quả chi tiết và lịch sử phân trang/lọc; frontend `/exam/:attemptId`, `/attempts/:id/result` và `/attempts` |
| Review snapshot (ôn tập câu sai) | ✅ Tạo lượt WRONG_ANSWER_REVIEW từ câu sai của snapshot nguồn, answer snapshot mới độc lập với Question gốc; frontend kết quả có nút bắt đầu ôn và điều hướng làm bài |
| Analytics | ✅ API overview/progress/thống kê theo môn và câu thường sai; dashboard có KPI, biểu đồ lọc môn/loại lượt, bảng theo môn và top câu sai |
| PDF export (Apache PDFBox, font tiếng Việt) | ✅ Xuất đề trắng/đề kèm đáp án, nhúng Noto Sans, ngắt dòng và phân trang; endpoint kiểm tra quyền sở hữu |
| Frontend pages (routes) | ✅ Đã dọn sạch mock data/trang mẫu cũ, Việt hóa 100%, sửa sạch lỗi `tsc` và `oxlint` |
| Kết nối Frontend ↔ Backend thực tế | ✅ Đã nối đầy đủ API thật cho toàn bộ luồng Auth, Subject, Document (PDF/TXT 10 MB), AI Generation, Quiz (kèm Sao chép đề & Trộn câu hỏi), Exam/Timeout, Review câu sai, Analytics và PDF Export |

> Cập nhật bảng này khi hoàn thành từng module.
