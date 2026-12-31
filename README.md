# AI Study Assistant

Ứng dụng web hỗ trợ học tập: quản lý môn học và tài liệu PDF/TXT, sinh câu hỏi bằng Gemini, làm bài và ôn câu sai, theo dõi thống kê, xuất PDF tiếng Việt.

## 1. Yêu cầu

- Windows 10/11 (các lệnh bên dưới dùng PowerShell), Git.
- Docker Desktop đang chạy.
- Java 21 JDK (`java -version`).
- Node.js 22 LTS và npm (`node --version`, `npm --version`).
- API key Gemini để dùng luồng sinh đề AI. Có thể chạy các phần còn lại khi chưa cấu hình AI.

## 2. Cài đặt lần đầu trên máy mới

Mở PowerShell tại thư mục dự án sau khi clone:

```powershell
git clone <URL_REPOSITORY> ai-study-assistant
Set-Location .\ai-study-assistant
Copy-Item .env.example .env
```

Mở `.env` bằng editor và đặt `DB_PASSWORD` cùng `JWT_SECRET` riêng cho máy. `JWT_SECRET` cần tối thiểu 32 ký tự; có thể tạo giá trị ngẫu nhiên bằng:

```powershell
$bytes = New-Object byte[] 48
[System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
[Convert]::ToBase64String($bytes)
```

Dán kết quả vào `.env` dưới `JWT_SECRET=`. Điền `GEMINI_API_KEY` nếu cần sinh đề. Không commit hoặc gửi file `.env`.

Khởi động PostgreSQL:

```powershell
docker compose up -d postgres
docker compose ps
```

Chạy backend ở terminal thứ nhất (Flyway tự tạo/cập nhật schema khi khởi động):

```powershell
Set-Location .\backend
.\mvnw.cmd spring-boot:run
```

Backend: `http://localhost:8081`. Mở Swagger UI tại `http://localhost:8081/swagger-ui.html`; OpenAPI JSON tại `http://localhost:8081/v3/api-docs`.

Chạy frontend ở terminal thứ hai:

```powershell
Set-Location .\frontend
npm install
npm run dev
```

Vite: `http://localhost:8080` và proxy `/api` sang backend `localhost:8081`. Đăng ký tài khoản mới trong giao diện.

### Cấu hình local

`.env` nằm ở thư mục gốc và được backend đọc khi chạy từ `backend/`. Mặc định `UPLOAD_DIR=../storage/uploads`, tức `storage/uploads/` trong repo. Giữ thư mục này ở ổ đĩa bền vững và không phục vụ nó như static web content. Giới hạn upload hiện tại là 10 MB/tệp.

## 3. Swagger / OpenAPI (NFR-25)

Swagger UI chia API thành các nhóm: Tài khoản & xác thực, Môn học, Tài liệu, Sinh đề AI, Bộ đề & câu hỏi, Lượt thi & ôn tập, Thống kê, Xuất PDF. JSON OpenAPI có thể tải tại `/v3/api-docs`.

Các endpoint nghiệp vụ cần JWT cookie; request thay đổi dữ liệu cần CSRF header `X-XSRF-TOKEN`. Để xem toàn bộ đặc tả, mở Swagger khi backend đã chạy. Để thực hiện demo end-to-end, dùng giao diện frontend vì frontend tự lấy cookie CSRF và đính kèm thông tin phiên. Kiểm tra nhanh sau khi bật backend:

```powershell
Invoke-RestMethod http://localhost:8081/v3/api-docs | Select-Object -ExpandProperty paths
```

## 4. Sao lưu và phục hồi (NFR-27, NFR-28)

PostgreSQL và `storage/uploads/` phải được sao lưu cùng một thời điểm để metadata tài liệu không bị tách khỏi file vật lý. Khi phục hồi, dùng đúng cặp backup database + uploads. Trước backup/restore, dừng backend (Ctrl+C ở terminal đang chạy Spring Boot) để tránh upload hoặc ghi DB trong lúc chụp dữ liệu.

### Tạo backup trên Windows

Chạy từ thư mục gốc repo. Lệnh tạo `database.dump` (định dạng PostgreSQL custom) và `uploads.zip` trong cùng thư mục có timestamp:

```powershell
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$backupDir = Join-Path (Get-Location) "backups/$stamp"
New-Item -ItemType Directory -Path $backupDir -Force | Out-Null
$container = (docker compose ps -q postgres).Trim()
if (-not $container) { throw 'PostgreSQL container chưa chạy' }
docker compose exec -T postgres sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc -f /tmp/ai-study.dump'
if ($LASTEXITCODE -ne 0) { throw 'pg_dump thất bại' }
docker cp "${container}:/tmp/ai-study.dump" (Join-Path $backupDir 'database.dump')
Compress-Archive -Path .\storage\uploads\* -DestinationPath (Join-Path $backupDir 'uploads.zip') -Force
Get-ChildItem $backupDir
```

Lưu cả thư mục backup ra ổ đĩa/máy khác được bảo vệ. Dump database có dữ liệu cá nhân; giới hạn người được truy cập và mã hóa khi chuyển/lưu ngoài máy.

### Phục hồi từ một cặp backup

1. Dừng backend và xác nhận chọn đúng thư mục backup.
2. Chép `database.dump` vào container rồi phục hồi vào database đã cấu hình trong `.env`:

```powershell
$backupDir = 'C:\duong-dan\backups\20261215-120000' # sửa thành đúng thư mục backup
$container = (docker compose ps -q postgres).Trim()
if (-not (Test-Path (Join-Path $backupDir 'database.dump'))) { throw 'Không tìm thấy database.dump' }
if (-not (Test-Path (Join-Path $backupDir 'uploads.zip'))) { throw 'Không tìm thấy uploads.zip' }
docker cp (Join-Path $backupDir 'database.dump') "${container}:/tmp/ai-study.dump"
docker compose exec -T postgres sh -c 'pg_restore --clean --if-exists --no-owner -U "$POSTGRES_USER" -d "$POSTGRES_DB" /tmp/ai-study.dump'
if ($LASTEXITCODE -ne 0) { throw 'pg_restore thất bại; kiểm tra log trước khi tiếp tục' }
```

3. Giữ bản `storage/uploads/` hiện tại làm bản dự phòng, sau đó giải nén đúng cặp uploads. Lệnh dưới đây ghi đè file trùng tên trong thư mục đích:

```powershell
$restoreDir = Join-Path (Get-Location) 'storage\uploads'
New-Item -ItemType Directory -Path $restoreDir -Force | Out-Null
Expand-Archive -LiteralPath (Join-Path $backupDir 'uploads.zip') -DestinationPath $restoreDir -Force
```

4. Khởi động backend, đăng nhập và kiểm tra môn học/tài liệu cùng việc mở nội dung file; kiểm tra lại số lượng file. Không chạy restore lên DB đang có dữ liệu cần giữ. Thử quy trình phục hồi định kỳ trên một DB/checkout riêng.

## 5. Kịch bản demo đồ án

Thời lượng đề xuất: 8–12 phút. Chuẩn bị Docker/PostgreSQL, backend, frontend và `GEMINI_API_KEY`; mở sẵn `docs/demo-samples/`.

1. **Đăng ký/đăng nhập:** tạo tài khoản mới để thể hiện mỗi người dùng có dữ liệu riêng.
2. **Môn học:** tạo môn “Khoa học môi trường”.
3. **Upload:** vào tài liệu môn học, tải `docs/demo-samples/moi-truong-viet-nam.txt` hoặc `moi-truong-viet-nam.pdf`; mở phần xem nội dung đã trích xuất.
4. **Sinh đề AI:** chọn tài liệu/môn vừa tạo, sinh 5 câu mức độ trung bình; xem và xác nhận preview để lưu bộ đề.
5. **Thi thử:** bắt đầu bộ đề, chọn cố ý sai ít nhất một câu rồi nộp; mở kết quả để xem điểm và đáp án/giải thích.
6. **Ôn câu sai:** bấm “Ôn tập câu sai”, làm lượt review mới; lượt này lấy snapshot độc lập từ câu sai nguồn.
7. **Dashboard:** quay lại tổng quan để chỉ số lượt thi, điểm và hoạt động phản ánh dữ liệu tài khoản vừa tạo.
8. **Xuất PDF:** mở bộ đề, tải cả “Đề trắng” và “Kèm đáp án”; mở PDF kiểm tra dấu tiếng Việt, lựa chọn và đáp án.

Nếu Gemini chưa cấu hình hoặc quota/rate limit đã hết, luồng sinh đề cần API key hoạt động; phần còn lại có thể demo bằng bộ đề đã tạo sẵn. Tài liệu mẫu được thiết kế để nội dung tiếng Việt vượt ngưỡng tối thiểu của API sinh đề. Không dùng tài khoản demo chung nếu cần thể hiện tính riêng tư dữ liệu.

### Dữ liệu mẫu

- `docs/demo-samples/moi-truong-viet-nam.txt`: nội dung nguồn tiếng Việt để upload và sinh quiz.
- `docs/demo-samples/moi-truong-viet-nam.pdf`: cùng nội dung ở dạng PDF để trình diễn trích xuất PDF.

## 6. Lệnh phát triển thường dùng

```powershell
# Backend
Set-Location .\backend
.\mvnw.cmd spring-boot:run
.\mvnw.cmd test

# Frontend (terminal riêng)
Set-Location .\frontend
npm run dev
npm run build
```

Không commit `.env`, `storage/uploads/*`, backup, `target/`, `node_modules/` hoặc output build. `.env.example` chỉ chứa cấu hình mẫu, không chứa secret thật.

## 7. Lịch sử cập nhật

- **v1.3 (đồng bộ SRS v1.3 / ARCHITECTURE v1.2 / DESIGN v1.2):**
  - Tăng giới hạn sinh đề AI từ `5/10/15` lên **`1–60` câu/lần** (chọn nhanh `5, 10, 15, 20, 30, 40, 50, 60` hoặc nhập tay), đồng bộ trong trang Cài đặt.
  - Tự động chia 2 đợt phía Backend cho đề từ 26–60 câu (nghỉ ngắn 2 giây giữa 2 đợt, truyền danh sách câu đã sinh để tránh lặp ý, lọc trùng mềm, gộp thành 1 bản xem trước duy nhất và chỉ tính 1 lượt rate limit — tối ưu cho Gemini API Free Tier).
  - Nâng giới hạn văn bản nguồn (dán tay / TXT) từ `15.000` lên **`60.000` ký tự**.
  - Thêm nút **“Sinh thêm câu (AI)”** ngay trên trang Chi tiết bộ đề để nối thêm câu hỏi vào đề đã có (tối đa **300 câu/bộ đề**, phục vụ làm đề cương ôn tập) với xem trước & chỉnh sửa trước khi lưu.
  - Nâng `GEMINI_TIMEOUT` mặc định từ `PT45S` lên **`PT90S`**; bỏ ép cứng `maxOutputTokens` (cấu hình tùy chọn qua `GEMINI_MAX_OUTPUT_TOKENS`), thêm tự động retry lỗi HTTP 5xx từ Gemini và fallback từ PDF File API sang văn bản đã trích xuất khi File API gặp lỗi.

