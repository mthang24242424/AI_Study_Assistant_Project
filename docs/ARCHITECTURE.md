# TÀI LIỆU THIẾT KẾ KIẾN TRÚC HỆ THỐNG
## Hệ thống Trợ lý ôn thi thông minh tích hợp AI (AI Study Assistant)

| Thuộc tính | Giá trị |
|---|---|
| Tên dự án | Hệ thống Trợ lý ôn thi thông minh tích hợp AI |
| Tên tài liệu | System Architecture Document |
| Tên file | `ARCHITECTURE.md` |
| Phiên bản | 1.3 |
| Trạng thái | Bản thiết kế cập nhật, đang triển khai |
| Tài liệu liên quan | SRS phiên bản 1.4 |
| Loại hệ thống | Ứng dụng Web – đồ án môn học cá nhân |

---

## Lịch sử phiên bản

| Phiên bản | Nội dung |
|---|---|
| 1.0 | Xây dựng kiến trúc tổng thể, kiến trúc Frontend/Backend, luồng nghiệp vụ, tích hợp AI, bảo mật và triển khai dựa trên SRS 1.1. |
| 1.1 | Đồng bộ với SRS 1.2; chốt JWT cookie/CSRF, chính sách xóa bảo toàn lịch sử, AI preview, snapshot review, storage và PDFBox. |
| 1.2 | Đồng bộ với SRS 1.3; bổ sung cơ chế auto-batching 2 đợt cho đề 26–60 câu (tối ưu Gemini Free Tier), nâng trần văn bản nguồn lên 60.000 ký tự, `GEMINI_TIMEOUT=PT90S`, `maxOutputTokens=32768`, và luồng sinh thêm câu hỏi nối vào bộ đề đã có bằng `targetQuizId` trong JSONB preview (không đổi schema DB). |
| 1.3 | Đồng bộ với SRS 1.4; mở rộng hỗ trợ ảnh (`PNG`, `JPG`, `WEBP`), upload đa tệp (≤20 tệp/đợt), dán ảnh `Ctrl+V`, streaming I/O ≤50 MB/tệp qua `DocumentContentResolver`, module `googledrive` tích hợp Google Drive OAuth 2 chiều (mã hóa token AES-256-GCM, `state` ký HMAC-SHA256 dùng một lần), AI đa phương thức nhiều tệp qua `GeminiFileService` streaming và `GeminiClient.generateFromFiles`. |

# 1. Giới thiệu

## 1.1. Mục đích tài liệu

Tài liệu này mô tả kiến trúc kỹ thuật của hệ thống Trợ lý ôn thi thông minh tích hợp AI. Tài liệu xác định các thành phần chính, trách nhiệm của từng thành phần, cách các thành phần giao tiếp và các nguyên tắc thiết kế được sử dụng trong quá trình phát triển.

Tài liệu là cơ sở để:

- Tổ chức mã nguồn Frontend và Backend.
- Xác định ranh giới giữa các module nghiệp vụ.
- Thiết kế REST API và luồng trao đổi dữ liệu.
- Tích hợp PostgreSQL, lưu trữ tài liệu và Gemini API.
- Triển khai các yêu cầu bảo mật, kiểm soát quyền sở hữu dữ liệu.
- Hỗ trợ kiểm thử, bảo trì và mở rộng hệ thống.

## 1.2. Phạm vi hệ thống

Hệ thống hỗ trợ một người học quản lý không gian học tập cá nhân, bao gồm:

- Đăng ký, đăng nhập và đăng xuất.
- Quản lý môn học.
- Tải lên, lưu trữ (máy chủ cục bộ hoặc Google Drive cá nhân), trích xuất nội dung và quản lý tối đa 20 tệp/đợt (`PDF`, `TXT`, `PNG`, `JPG`, `WEBP`; ≤50 MB/tệp, hỗ trợ kéo-thả và dán ảnh `Ctrl+V`).
- Sinh câu hỏi trắc nghiệm từ một hoặc nhiều tài liệu (`PDF`, `TXT`, ảnh) bằng AI đa phương thức.
- Kiểm tra, xem trước, chỉnh sửa và xác nhận lưu bộ đề.
- Quản lý bộ đề và câu hỏi.
- Làm bài thi thử, lưu đáp án, nộp bài và chấm điểm.
- Xem kết quả, lời giải và ôn tập câu trả lời sai.
- Thống kê tiến độ học tập.
- Xuất bộ đề ra PDF.

Các chức năng ngoài phạm vi phiên bản 1.3 gồm hệ thống lớp học nhiều người dùng, vai trò giáo viên/quản trị viên, giám sát thi bằng camera, thanh toán, đồng bộ OneDrive, định dạng `.docx`/`.pptx`/`.zip`, Flashcard và Study Streak.

## 1.3. Đối tượng sử dụng và nguyên tắc dữ liệu

Hệ thống có một vai trò người dùng là **Student/User**. Mỗi người dùng quản lý dữ liệu cá nhân của mình.

Nguyên tắc Data Isolation:

- Backend lấy danh tính người dùng từ JWT đã xác thực.
- Mọi thao tác với môn học, tài liệu, bộ đề và lượt thi phải kiểm tra quyền sở hữu.
- Không sử dụng `user_id` do Frontend gửi lên làm căn cứ xác định chủ sở hữu.
- Không được coi việc ẩn nút hoặc bảo vệ route ở Frontend là cơ chế phân quyền.

## 1.4. Thuật ngữ

| Thuật ngữ | Ý nghĩa |
|---|---|
| Frontend | Ứng dụng giao diện chạy trên trình duyệt |
| Backend | Ứng dụng Spring Boot xử lý API và nghiệp vụ |
| REST API | Giao diện giao tiếp HTTP giữa Frontend và Backend |
| JWT | JSON Web Token dùng xác thực request |
| LLM | Mô hình ngôn ngữ lớn |
| Gemini API | Dịch vụ AI bên ngoài dùng để tạo câu hỏi |
| Quiz | Bộ đề trắc nghiệm |
| Question | Câu hỏi thuộc một bộ đề |
| Attempt | Một lượt làm bài |
| Snapshot | Bản sao dữ liệu câu hỏi tại thời điểm bắt đầu lượt thi |
| Data Isolation | Nguyên tắc người dùng chỉ truy cập dữ liệu thuộc sở hữu của mình |

# 2. Các quyết định kiến trúc

## 2.1. Mô hình kiến trúc tổng thể

Hệ thống sử dụng mô hình **Client–Server**, trong đó:

- Frontend là ứng dụng ReactJS chạy trên trình duyệt.
- Backend là ứng dụng Spring Boot cung cấp REST API.
- PostgreSQL là hệ quản trị cơ sở dữ liệu quan hệ.
- Local File Storage lưu file PDF/TXT trong giai đoạn đồ án.
- Google Gemini API là dịch vụ AI bên ngoài.

Frontend và Backend được phát triển, chạy độc lập trong môi trường phát triển nhưng giao tiếp qua REST API.

## 2.2. Kiến trúc Backend

Backend sử dụng **Modular Monolith kết hợp Layered Architecture**.

- **Modular Monolith:** Các module nghiệp vụ nằm trong cùng một ứng dụng Spring Boot và được triển khai như một đơn vị.
- **Layered Architecture:** Mỗi module được tổ chức theo trách nhiệm Controller, Service, Repository và các thành phần hỗ trợ.

Không triển khai Microservices trong phiên bản này vì quy mô và phạm vi đồ án chưa yêu cầu triển khai nhiều dịch vụ độc lập. Cách tiếp cận hiện tại giảm độ phức tạp vận hành, giao tiếp mạng và xử lý dữ liệu phân tán.

## 2.3. Các quyết định công nghệ

| Thành phần | Công nghệ đề xuất | Vai trò |
|---|---|---|
| Frontend | ReactJS + Vite | Xây dựng ứng dụng giao diện |
| UI Library | Ant Design hoặc Material UI | Thành phần giao diện |
| Routing | React Router | Điều hướng trang |
| HTTP Client | Axios hoặc Fetch API | Gọi REST API |
| Backend | Java Spring Boot | Xử lý nghiệp vụ và cung cấp API |
| Security | Spring Security + JWT | Xác thực và bảo vệ API |
| ORM | Spring Data JPA / Hibernate | Truy cập dữ liệu |
| Database | PostgreSQL | Lưu dữ liệu nghiệp vụ |
| AI | Google Gemini API | Sinh câu hỏi từ nội dung tài liệu |
| API Documentation | Swagger / OpenAPI | Tài liệu hóa API |
| Chart | Recharts | Biểu đồ thống kê |
| File Storage | Local File Storage | Lưu PDF/TXT trong giai đoạn đồ án |
| PDF Export | Thư viện PDF tương thích Java | Xuất bộ đề PDF |

Các thư viện cụ thể ở những vị trí có lựa chọn (Ant Design/Material UI, Axios/Fetch, thư viện PDF) cần được chốt khi khởi tạo dự án. Việc thay thư viện giao diện hoặc PDF không làm thay đổi kiến trúc nghiệp vụ.

## 2.4. Nguyên tắc thiết kế

1. **Separation of Concerns:** Mỗi tầng và module có trách nhiệm riêng.
2. **Single Source of Truth:** Backend là nguồn dữ liệu chính thức cho trạng thái lượt thi, điểm số, quyền sở hữu và dữ liệu đã lưu.
3. **Security by Design:** Kiểm tra xác thực, quyền sở hữu và dữ liệu đầu vào tại Backend.
4. **AI Output Validation:** Không lưu trực tiếp kết quả AI khi chưa kiểm tra cấu trúc và nội dung.
5. **Data Integrity:** Các thao tác ghi nhiều bảng có liên quan phải sử dụng transaction phù hợp.
6. **Maintainability:** Ưu tiên cấu trúc đơn giản, dễ đọc, không tạo abstraction không cần thiết.
7. **Configuration Separation:** API Key, mật khẩu Database và cấu hình môi trường không được hard-code trong mã nguồn.

# 3. Kiến trúc tổng thể

## 3.1. Sơ đồ kiến trúc logic

```mermaid
flowchart TB
    User["Người học"]
    Browser["Web Browser"]

    subgraph FRONTEND["FRONTEND - ReactJS + Vite"]
        Pages["Pages / Layouts"]
        Components["Reusable Components"]
        State["Application State"]
        ApiClient["API Client"]
    end

    subgraph BACKEND["BACKEND - Spring Boot Application"]
        Security["Spring Security + JWT"]
        Controller["Controller Layer"]
        Service["Service Layer"]
        Repository["Repository Layer"]

        subgraph MODULES["Business Modules"]
            Auth["Auth"]
            Subject["Subject"]
            Document["Document"]
            AI["AI Quiz Generator"]
            Quiz["Quiz"]
            Attempt["Attempt / Review"]
            Analytics["Analytics"]
            Export["PDF Export"]
        end

        Storage["Local File Storage"]
    end

    Database[("PostgreSQL")]
    Gemini["Google Gemini API"]

    User --> Browser
    Browser --> Pages
    Pages <--> Components
    Pages <--> State
    Pages --> ApiClient
    ApiClient -->|"HTTPS / REST / JSON"| Security
    Security --> Controller
    Controller --> Service
    Service --> MODULES
    MODULES --> Repository
    Repository --> Database
    Document --> Storage
    AI -->|"HTTPS API"| Gemini
```

**Giải thích:** Đây là sơ đồ kiến trúc logic. Các module nghiệp vụ không phải các ứng dụng hoặc server độc lập. Chúng được triển khai bên trong cùng một Spring Boot Application.

## 3.2. Trách nhiệm các thành phần

| Thành phần | Trách nhiệm |
|---|---|
| Web Browser | Môi trường chạy ứng dụng Frontend |
| Pages / Layouts | Hiển thị các trang và bố cục |
| Components | Các thành phần giao diện có thể tái sử dụng |
| Application State | Quản lý trạng thái giao diện và dữ liệu cần chia sẻ |
| API Client | Gửi request, nhận response và xử lý lỗi HTTP |
| Spring Security | Xác thực request và áp dụng chính sách bảo vệ |
| Controller | Nhận request, kiểm tra dữ liệu đầu vào ở mức API, gọi Service và trả response |
| Service | Thực hiện nghiệp vụ và điều phối các thành phần |
| Repository | Truy vấn và ghi dữ liệu PostgreSQL |
| Local File Storage | Lưu file tài liệu trên máy chủ |
| Gemini API | Phân tích nội dung và sinh câu hỏi theo prompt |
| PostgreSQL | Lưu dữ liệu nghiệp vụ có cấu trúc |

# 4. Kiến trúc Frontend

## 4.1. Mô hình tổ chức

Frontend được xây dựng bằng ReactJS + Vite theo hướng component-based. Các trang chịu trách nhiệm kết hợp component và gọi API thông qua lớp API Client.

Các nhóm thành phần chính:

| Nhóm | Trách nhiệm |
|---|---|
| Pages | Các trang Login, Dashboard, Subjects, Documents, Quizzes, Exam, Result |
| Components | Form, modal, bảng dữ liệu, câu hỏi, bộ đếm thời gian, biểu đồ |
| Layouts | Bố cục chung sau đăng nhập và bố cục xác thực |
| API | Khai báo các hàm giao tiếp với Backend |
| Hooks | Đóng gói logic giao diện có thể tái sử dụng |
| Context / State | Chia sẻ trạng thái đăng nhập và trạng thái ứng dụng cần thiết |
| Utils | Hàm định dạng, kiểm tra dữ liệu và tiện ích dùng chung |
| Routes | Khai báo route và route cần xác thực |

## 4.2. Nguyên tắc giao tiếp API

- Frontend chỉ giao tiếp với Backend thông qua API Client.
- Base URL được cấu hình theo môi trường, không rải URL API ở nhiều component.
- Request nghiệp vụ đính kèm JWT theo cơ chế lưu trữ token đã chọn.
- API Client xử lý thống nhất các lỗi phổ biến như `400`, `401`, `403`, `404`, `409`, `413`, `429` và `500`.
- Giao diện cần có trạng thái loading, empty, error và retry khi phù hợp.
- Không đặt Gemini API Key hoặc gọi Gemini trực tiếp từ Frontend.

## 4.3. Route và bảo vệ giao diện

Frontend có thể sử dụng route guard để điều hướng người chưa đăng nhập về trang Login. Đây chỉ là cơ chế trải nghiệm người dùng; Backend vẫn phải xác thực JWT trên mọi API được bảo vệ.

Các trang chính dự kiến:

| Route | Trang |
|---|---|
| `/login` | Đăng nhập |
| `/register` | Đăng ký |
| `/dashboard` | Tổng quan và thống kê |
| `/subjects` | Danh sách môn học |
| `/subjects/:id` | Chi tiết môn học và tài liệu |
| `/quizzes` | Danh sách bộ đề |
| `/quizzes/:id` | Chi tiết bộ đề |
| `/exam/:attemptId` | Màn hình làm bài |
| `/attempts/:id/result` | Kết quả lượt thi |

Tên route có thể điều chỉnh khi thiết kế UI, miễn là không làm thay đổi nghiệp vụ và API contract.

# 5. Kiến trúc Backend

## 5.1. Mô hình phân lớp

```mermaid
flowchart TB
    Request["HTTP Request"]
    Filter["Security Filter Chain / JWT Filter"]
    Controller["Controller"]
    Service["Service"]
    Repository["Repository"]
    Database[("PostgreSQL")]

    Request --> Filter
    Filter -->|"Authenticated request"| Controller
    Controller --> Service
    Service --> Repository
    Repository --> Database

    Database -.-> Repository
    Repository -.-> Service
    Service -.-> Controller
    Controller -.-> Response["HTTP Response"]
```

### Controller Layer

- Tiếp nhận HTTP request.
- Ánh xạ request sang DTO.
- Kích hoạt validation đầu vào.
- Gọi Service tương ứng.
- Trả response và HTTP status phù hợp.
- Không chứa logic nghiệp vụ phức tạp hoặc truy vấn Database trực tiếp.

### Service Layer

- Chứa logic nghiệp vụ.
- Kiểm tra quyền sở hữu tài nguyên.
- Điều phối Repository, AI Client và File Storage.
- Quản lý transaction ở các thao tác cần tính toàn vẹn.
- Chuyển đổi lỗi nghiệp vụ thành exception phù hợp.

### Repository Layer

- Sử dụng Spring Data JPA để truy vấn và ghi dữ liệu.
- Không chứa logic nghiệp vụ.
- Các truy vấn dữ liệu cần giới hạn theo người dùng hiện tại hoặc được Service kiểm tra quyền sở hữu trước khi thao tác.

### Entity và DTO

- Entity ánh xạ cấu trúc dữ liệu trong Database.
- DTO định nghĩa dữ liệu request/response.
- Không trả Entity trực tiếp ra API.
- Không đưa các trường nhạy cảm như `password_hash` hoặc đáp án đúng trong response làm bài thi.

## 5.2. Các module nghiệp vụ

| Module | Trách nhiệm chính | Thành phần tiêu biểu |
|---|---|---|
| Auth | Đăng ký, đăng nhập, thông tin người dùng hiện tại | AuthController, AuthService |
| Subject | CRUD môn học và kiểm tra chủ sở hữu | SubjectController, SubjectService |
| Document | Upload, kiểm tra, lưu file, trích xuất văn bản và xóa tài liệu | DocumentController, DocumentService, FileStorageService |
| AI Quiz Generator | Gửi nội dung đến Gemini, phân tích kết quả, validate và tạo preview | QuizGenerationService, GeminiClient, AIResponseValidator |
| Quiz | CRUD bộ đề, câu hỏi, sao chép và xuất dữ liệu bộ đề | QuizController, QuizService, QuestionService |
| Attempt | Bắt đầu lượt thi, lưu đáp án, nộp bài và chấm điểm | AttemptController, AttemptService, GradingService |
| Review | Tạo lượt luyện tập từ các câu trả lời sai | ReviewService |
| Analytics | Tổng hợp dữ liệu và thống kê tiến độ | AnalyticsController, AnalyticsService |
| Export | Tạo file PDF từ bộ đề hoặc đáp án | PdfExportService |

## 5.3. Quy tắc phụ thuộc giữa các tầng

Luồng xử lý thông thường:

`Controller → Service → Repository → Database`

Các nguyên tắc:

- Controller không gọi Repository trực tiếp.
- Repository không gọi ngược Service.
- Service có thể sử dụng nhiều Repository để hoàn thành một nghiệp vụ.
- Tích hợp Gemini và File Storage được đóng gói thành các service/client riêng.
- Module không truy cập trực tiếp chi tiết nội bộ của module khác nếu có thể gọi qua Service nghiệp vụ phù hợp.
- Không tạo quá nhiều interface hoặc tầng trung gian nếu chưa có nhu cầu thay thế hoặc kiểm thử cụ thể.

## 5.4. Transaction

Sử dụng transaction cho các nghiệp vụ cập nhật nhiều bản ghi có liên quan, ví dụ:

- Tạo Quiz và danh sách Questions sau khi người dùng xác nhận.
- Bắt đầu Attempt và tạo các bản ghi Attempt Answers snapshot.
- Nộp bài, chấm điểm, cập nhật trạng thái Attempt và kết quả từng câu.
- Xóa môn học và các dữ liệu phụ thuộc theo chính sách xóa đã thống nhất.

Không giữ transaction Database mở trong suốt thời gian gọi Gemini API hoặc xử lý file lâu. Các thao tác bên ngoài Database cần được tổ chức riêng, có xử lý lỗi và dọn dẹp phù hợp.

# 6. Kiến trúc dữ liệu và lưu trữ

## 6.1. PostgreSQL

PostgreSQL lưu dữ liệu nghiệp vụ có cấu trúc. Các nhóm dữ liệu chính:

| Nhóm | Bảng |
|---|---|
| Người dùng | `USERS` |
| Môn học | `SUBJECTS` |
| Tài liệu | `STUDY_DOCUMENTS` |
| Bộ đề | `QUIZZES` |
| Câu hỏi | `QUESTIONS` |
| Lượt thi | `ATTEMPTS` |
| Câu trả lời trong lượt thi | `ATTEMPT_ANSWERS` |

Thiết kế chi tiết, thuộc tính, PK/FK và ràng buộc được quy định trong tài liệu SRS mục 6 – Database Design.

## 6.2. Local File Storage

Trong phiên bản đồ án, file PDF/TXT được lưu trên máy chủ ứng dụng. Database lưu metadata và đường dẫn file, không lưu nội dung nhị phân của file.

Thông tin lưu trữ dự kiến:

- Tên file gốc.
- Tên file lưu nội bộ được sinh an toàn.
- Loại file.
- Kích thước file.
- Đường dẫn lưu trữ.
- Nội dung văn bản đã trích xuất.
- Người sở hữu và môn học liên quan.

Nguyên tắc:

- Không dùng trực tiếp tên file do người dùng cung cấp làm đường dẫn lưu.
- File được lưu ngoài thư mục public của Frontend.
- Backend kiểm tra quyền sở hữu trước khi đọc hoặc xóa file.
- Kiểm tra dung lượng, định dạng khai báo và MIME type/nội dung thực tế.
- Không cho phép đường dẫn do Client gửi quyết định vị trí đọc/ghi file.
- Khi xóa tài liệu, phải xử lý bản ghi và file vật lý có kiểm soát.
- Có cơ chế dọn file mồ côi nếu thao tác Database hoặc File Storage thất bại một phần.

## 6.3. Snapshot dữ liệu lượt thi

Khi bắt đầu Attempt, Backend tạo snapshot câu hỏi, lựa chọn, đáp án đúng và giải thích cho lượt thi đó.

Mục đích:

- Nội dung lượt thi không thay đổi khi chủ sở hữu chỉnh sửa bộ đề.
- Kết quả lịch sử có thể xem lại độc lập với trạng thái hiện tại của Quiz.
- Có thể giữ lịch sử nếu câu hỏi gốc hoặc bộ đề bị xóa theo chính sách lưu trữ.

API làm bài chỉ trả nội dung câu hỏi và lựa chọn; không trả `correct_answer_snapshot` hoặc `explanation_snapshot` trước khi Attempt kết thúc.

`ATTEMPT_ANSWERS` là dữ liệu lịch sử quan trọng, cần có chính sách khóa/xóa phù hợp với chính sách lưu trữ trong SRS.

# 7. Tích hợp Gemini AI

## 7.1. Nguyên tắc tích hợp

- Chỉ Backend được phép gọi Gemini API.
- API Key được đọc từ biến môi trường hoặc cấu hình bí mật của môi trường triển khai.
- Không hard-code API Key trong source code hoặc đưa vào Git.
- Prompt, tham số model và giới hạn đầu vào được quản lý ở Backend.
- Kết quả AI luôn được coi là dữ liệu chưa đáng tin cậy cho đến khi validate thành công.
- Tách phần gọi nhà cung cấp AI khỏi logic nghiệp vụ để có thể thay đổi model/provider trong tương lai mà không phải sửa toàn bộ module sinh đề.

## 7.2. Thành phần AI

| Thành phần | Trách nhiệm |
|---|---|
| QuizGenerationService | Điều phối quy trình sinh đề |
| GeminiClient | Gửi request đến Gemini API và nhận response |
| PromptBuilder | Xây dựng prompt theo nội dung và cấu hình người dùng |
| AIResponseParser | Phân tích response thành cấu trúc dữ liệu |
| AIResponseValidator | Kiểm tra schema và quy tắc câu hỏi |
| QuizPreviewService | Quản lý bản xem trước trước khi lưu chính thức |

Các thành phần có thể được tổ chức gọn hơn khi lập trình, nhưng trách nhiệm xử lý cần được phân biệt rõ.

## 7.3. Luồng sinh đề

Với yêu cầu **≤ 25 câu**, Backend gọi Gemini trong **1 request duy nhất** để tiết kiệm RPD/TPM trên Gemini API Free Tier. Với yêu cầu **26–60 câu** (ví dụ 40 câu = `20 + 20`, 60 câu = `30 + 30`), Backend tự động chia thành **2 đợt** gọi tuần tự có khoảng nghỉ cấu hình (`app.gemini.batch-delay-ms`, mặc định `2000ms`), truyền danh sách tóm tắt các câu đã sinh ở đợt 1 (tối đa 120 câu gần nhất) sang đợt 2 để tránh lặp ý, lọc trùng mềm và gộp thành **1 bản xem trước duy nhất** (chỉ tính 1 lượt rate limit phía người dùng). Khi sinh đề ≥ 25 câu, `PromptBuilder` bổ sung chỉ dẫn viết giải thích súc tích 1–2 câu để tối ưu độ dài JSON.

```mermaid
sequenceDiagram
    actor User as Người học
    participant FE as ReactJS
    participant BE as Spring Boot
    participant File as File / Text Processor
    participant AI as Gemini API
    participant DB as PostgreSQL

    User->>FE: Chọn tài liệu và cấu hình đề
    FE->>BE: Gửi yêu cầu sinh đề
    BE->>BE: Xác thực JWT, quyền sở hữu, rate limit
    BE->>File: Lấy nội dung đã trích xuất
    File-->>BE: Văn bản chuẩn hóa
    BE->>BE: Kiểm tra độ dài và tham số
    BE->>AI: Gửi prompt và nội dung
    AI-->>BE: Kết quả sinh câu hỏi
    BE->>BE: Parse JSON và validate
    BE->>DB: Lưu dữ liệu preview tạm thời
    BE-->>FE: Trả previewId và nội dung xem trước
    User->>FE: Xác nhận lưu bộ đề
    FE->>BE: Gửi yêu cầu xác nhận preview
    BE->>DB: Đọc preview, kiểm tra quyền và trạng thái
    BE->>DB: Tạo Quiz và Questions
    BE-->>FE: Trả thông tin bộ đề đã lưu
```

## 7.4. Kiểm tra kết quả AI

Trước khi tạo preview, Backend phải kiểm tra tối thiểu:

- Response có thể phân tích theo định dạng yêu cầu.
- Số lượng câu hỏi phù hợp cấu hình hoặc quy tắc xử lý thiếu câu.
- Mỗi câu có nội dung.
- Mỗi câu có đúng 4 lựa chọn A/B/C/D.
- Có đúng một đáp án đúng và đáp án nằm trong A/B/C/D.
- Có phần giải thích.
- Có thể lưu source reference nếu kết quả có dữ liệu tham chiếu hợp lệ.
- Không chấp nhận trường dữ liệu thiếu hoặc sai kiểu.

Nếu kết quả không hợp lệ, Backend không lưu Quiz chính thức. Hệ thống trả lỗi phù hợp hoặc thực hiện chiến lược thử lại có giới hạn.

## 7.5. Quản lý preview

Bản preview phải được quản lý phía Backend, không coi dữ liệu do Client gửi lại là dữ liệu đáng tin cậy.

Đề xuất:

- Backend tạo `previewId` duy nhất.
- Preview gắn với user sở hữu, thời điểm tạo và trạng thái.
- Preview có thời hạn tồn tại cấu hình được.
- Khi xác nhận, Backend kiểm tra preview thuộc user hiện tại và chưa được sử dụng/hết hạn.
- Backend tạo Quiz và Questions từ dữ liệu preview đã được validate.
- Preview được đánh dấu đã sử dụng hoặc xóa theo chính sách.
- Nếu người dùng chỉnh sửa nội dung preview trên giao diện, Backend phải nhận và validate lại phần thay đổi trước khi lưu.
- **Mở rộng v1.2 — Preview nối thêm câu (`confirmAppend`):** Không cần migration schema mới; `validated_payload` JSONB lưu thêm trường tùy chọn `targetQuizId`. Khi xác nhận qua `POST /api/quizzes/{quizId}/questions/append`, Backend khóa cả preview và quiz (`FOR UPDATE`), xác minh `targetQuizId` khớp `quizId`, kiểm tra tổng số câu không vượt 300, và gán `order_index` bắt đầu từ `COALESCE(MAX(order_index), 0) + 1` (tránh xung đột unique index khi bộ đề từng xóa câu hỏi ở giữa). Preview nối thêm không được dùng để tạo mới bộ đề qua `confirm`, và ngược lại.

Cách lưu preview (Database hoặc bộ nhớ tạm có thời hạn) là quyết định triển khai. Với đồ án, có thể dùng bảng lưu preview trong PostgreSQL để đơn giản hóa việc quản lý trạng thái và quyền sở hữu.

## 7.6. Giới hạn và lỗi AI

- Áp dụng giới hạn số lần gọi theo BR-02 của SRS (đề 26–60 câu chia 2 đợt vẫn chỉ tính 1 lượt đặt chỗ).
- Không gọi AI nếu văn bản trích xuất không thỏa BR-01 (150–60.000 ký tự).
- Có timeout cho request ra ngoài (`GEMINI_TIMEOUT`, mặc định `PT90S`). Không ép cứng `maxOutputTokens` mặc định (dùng trần gốc của model; cấu hình tùy chọn qua `GEMINI_MAX_OUTPUT_TOKENS`) để tránh HTTP 400 trên các model giới hạn 8K/16K output tokens. Tự động retry tối đa 3 lần khi gặp lỗi tạm thời HTTP 5xx từ Gemini và ghi log chi tiết lỗi HTTP.
- Với tài liệu PDF, nếu Gemini File API trả lỗi (không phải `429`), Backend tự xóa cache `GeminiFileService` và fallback sang nội dung văn bản đã trích xuất (`study_documents.extracted_content`, cắt cân đối tối đa 60.000 ký tự) trong cùng một lượt đặt chỗ rate limit.
- Lọc trùng câu hỏi nhẹ nhàng qua `AIResponseValidator.validateAndDeduplicate` khi gom đợt; nếu đợt 2 thất bại sau khi đợt 1 đã có câu hợp lệ, giữ lại kết quả đợt 1 trả về preview thay vì hủy toàn bộ và lãng phí quota Free Tier.
- Xử lý các trường hợp API Key sai, hết quota, lỗi mạng, timeout và response không hợp lệ.
- Không trả API Key hoặc thông tin bí mật trong thông báo lỗi.
- Không tự động retry vô hạn.
- Ghi log mã lỗi và thông tin vận hành cần thiết, tránh ghi toàn bộ nội dung tài liệu nhạy cảm nếu không cần.

# 8. Các luồng nghiệp vụ chính

## 8.1. Luồng xác thực

```mermaid
sequenceDiagram
    actor User as Người học
    participant FE as ReactJS
    participant BE as Spring Boot
    participant DB as PostgreSQL

    User->>FE: Nhập email và mật khẩu
    FE->>BE: POST /api/auth/login
    BE->>DB: Tìm tài khoản theo email
    DB-->>BE: Thông tin tài khoản
    BE->>BE: Kiểm tra mật khẩu BCrypt
    BE->>BE: Tạo JWT
    BE-->>FE: Set-Cookie JWT và trả thông tin người dùng
    FE-->>User: Điều hướng vào ứng dụng
```

Sau khi đăng nhập, Backend đặt cookie JWT HttpOnly và trả thông tin người dùng. Frontend gửi CSRF token trong header cho request thay đổi dữ liệu. Đăng xuất gọi `POST /api/auth/logout` để xóa cookie xác thực và CSRF. JWT stateless bị đánh cắp vẫn có thể dùng đến hết hạn; SRS 1.2 không triển khai thu hồi tức thời.

## 8.2. Luồng upload tài liệu

```mermaid
flowchart TD
    A["Người dùng chọn PDF/TXT"]
    B["Frontend gửi multipart/form-data"]
    C["Backend xác thực JWT và quyền sở hữu môn học"]
    D["Kiểm tra dung lượng, MIME type và nội dung thực tế"]
    E{"File hợp lệ?"}
    F["Sinh tên file nội bộ và lưu file"]
    G["Trích xuất nội dung văn bản"]
    H["Lưu metadata và extracted_content"]
    I["Trả thông tin tài liệu"]
    J["Trả lỗi validation"]

    A --> B --> C --> D --> E
    E -->|Có| F --> G --> H --> I
    E -->|Không| J
```

Nếu lưu file thành công nhưng lưu metadata thất bại, Backend cần có bước dọn file vừa tạo. Nếu xóa bản ghi thành công nhưng xóa file thất bại, cần ghi nhận để dọn dẹp lại, tránh file mồ côi.

## 8.3. Luồng làm bài thi

```mermaid
sequenceDiagram
    actor User as Người học
    participant FE as ReactJS
    participant BE as Spring Boot
    participant DB as PostgreSQL

    User->>FE: Chọn bộ đề và bắt đầu
    FE->>BE: POST /api/quizzes/{id}/start
    BE->>BE: Xác thực và kiểm tra quyền sở hữu
    BE->>DB: Tạo Attempt và snapshot câu hỏi
    DB-->>BE: Attempt và snapshot
    BE-->>FE: Attempt ID, deadline và câu hỏi không có đáp án

    loop Trong thời gian làm bài
        User->>FE: Chọn đáp án
        FE->>BE: PUT /api/attempts/{id}/answers
        BE->>BE: Kiểm tra trạng thái và deadline
        BE->>DB: Lưu đáp án
        DB-->>BE: Xác nhận lưu
        BE-->>FE: Trạng thái đồng bộ
    end

    User->>FE: Nộp bài
    FE->>BE: POST /api/attempts/{id}/submit
    BE->>DB: Đọc snapshot và đáp án đã lưu
    BE->>BE: Chấm điểm và xác định trạng thái
    BE->>DB: Lưu điểm, kết quả và completed_at
    BE-->>FE: Kết quả và giải thích
```

Nguyên tắc:

- Backend xác định `deadline_at` và là nguồn thời gian chính thức.
- Backend không nhận đáp án đến muộn sau deadline.
- Attempt đã kết thúc không được sửa đáp án hoặc chấm lại tùy tiện.
- Request nộp bài lặp lại phải trả kết quả đã lưu thay vì tạo kết quả mới.
- Câu trả lời chưa đồng bộ trên Frontend không được coi là đã lưu thành công trên Server.
- Snapshot được dùng để chấm bài, không lấy đáp án từ nội dung Quiz hiện tại sau khi Attempt bắt đầu.

## 8.4. Luồng ôn tập câu sai

1. Người dùng mở kết quả Attempt đã kết thúc.
2. Frontend gửi yêu cầu tạo lượt ôn câu sai.
3. Backend kiểm tra quyền sở hữu Attempt.
4. Backend lấy các câu sai từ `ATTEMPT_ANSWERS`.
5. Backend tạo một Attempt mới có loại `WRONG_ANSWER_REVIEW`.
6. Backend tạo snapshot câu hỏi cho lượt ôn mới.
7. Frontend hiển thị các câu hỏi để người dùng làm lại.

Lượt ôn câu sai phải dựa trên snapshot của lượt thi gốc, không phụ thuộc việc Quiz hoặc Question gốc còn tồn tại hay đã bị chỉnh sửa. Vì vậy, mô hình dữ liệu cần hỗ trợ tạo câu hỏi của Attempt mới từ dữ liệu snapshot.

## 8.5. Luồng thống kê

1. Frontend gọi API Analytics.
2. Backend xác định người dùng hiện tại từ JWT.
3. Analytics Service truy vấn các Attempt thuộc người dùng.
4. Chỉ tính các lượt đã kết thúc theo quy tắc trong SRS.
5. Phân biệt `NORMAL` và `WRONG_ANSWER_REVIEW` theo BR-12.
6. Trả dữ liệu tổng hợp cho Frontend hiển thị.

Không tính Attempt `IN_PROGRESS` vào điểm trung bình. Attempt `TIMEOUT` được tính nếu Backend đã chấm điểm.

# 9. Thiết kế bảo mật

## 9.1. Authentication

- Sử dụng Spring Security và JWT.
- Mật khẩu được hash bằng BCrypt trước khi lưu.
- API nghiệp vụ và logout yêu cầu JWT cookie hợp lệ.
- Đăng ký, đăng nhập và cấp CSRF token được phép truyակցի công khai; mọi thao tác thay đổi dữ liệu phải qua CSRF kiểm tra.
- Backend xác định người dùng hiện tại từ Security Context sau khi JWT được xác thực.

JWT cookie có thời hạn 24 giờ theo SRS 1.2.

## 9.2. Authorization và Data Isolation

Mọi thao tác đọc, tạo, sửa và xóa tài nguyên phải kiểm tra quyền sở hữu.

Ví dụ:

- Subject phải thuộc user hiện tại.
- Document phải thuộc user hiện tại và môn học hợp lệ.
- Quiz phải thuộc môn học của user hiện tại.
- Attempt phải thuộc user hiện tại.
- Attempt Answers chỉ được truy cập thông qua Attempt hợp lệ.

Không được chỉ kiểm tra ID có tồn tại. Phải kiểm tra quan hệ sở hữu giữa tài nguyên và người dùng.

## 9.3. Bảo vệ dữ liệu nhạy cảm

- Không trả `password_hash` trong bất kỳ API nào.
- Không trả đáp án đúng hoặc giải thích trong API bắt đầu/làm bài.
- Không ghi JWT, API Key hoặc mật khẩu vào log.
- Không commit file cấu hình chứa secret lên Git.
- Dùng biến môi trường cho thông tin kết nối và API Key.

## 9.4. Bảo mật file

- Chỉ chấp nhận PDF/TXT theo SRS.
- Kiểm tra dung lượng và nội dung file thực tế.
- Tạo tên lưu trữ nội bộ, tránh path traversal.
- Lưu file ở vị trí không được public trực tiếp.
- Kiểm tra quyền sở hữu trước khi tải, đọc hoặc xóa.
- Không thực thi hoặc render nội dung file như mã nguồn.
- Giới hạn nội dung trích xuất và xử lý lỗi parser.

## 9.5. CORS và HTTPS

- Cấu hình CORS chỉ cho phép các origin Frontend được xác định trong từng môi trường.
- Không sử dụng wildcard origin khi triển khai production nếu có thông tin xác thực.
- Môi trường production phải sử dụng HTTPS.
- Không bật cấu hình debug hoặc hiển thị stack trace cho người dùng production.

## 9.6. Chính sách lưu JWT

SRS 1.2 quy định JWT cookie HttpOnly và CSRF; đây là hợp đồng xác thực chuẩn. Không dùng Bearer token trong header.

JWT dùng cookie `study_access` HttpOnly, SameSite=Lax, Secure ở production, thời hạn 24 giờ. CSRF token nằm trong cookie đọc được `XSRF-TOKEN` và phải được gửi lại qua header `X-XSRF-TOKEN` cho mọi request thay đổi dữ liệu, gồm login/logout. Backend xác minh token; không tắt CSRF khi dùng cookie xác thực. Development dùng Vite proxy cùng origin; production dùng reverse proxy cùng site. Logout xóa cookie xác thực và CSRF. JWT stateless bị đánh cắp vẫn có thể dùng đến khi hết hạn theo giới hạn SRS 1.2.

# 10. Xử lý lỗi và tính ổn định

## 10.1. Quy ước xử lý lỗi

Backend sử dụng cơ chế xử lý exception tập trung, ví dụ `@RestControllerAdvice`, để trả response lỗi thống nhất.

Response lỗi đề xuất:

```json
{
  "timestamp": "2026-12-09T10:00:00Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "Dữ liệu đầu vào không hợp lệ",
  "fieldErrors": {
    "email": "Email không đúng định dạng"
  }
}
```

Không trả stack trace, SQL, đường dẫn nội bộ hoặc secret cho Frontend.

## 10.2. Các nhóm lỗi

| HTTP Status | Trường hợp |
|---|---|
| 400 | Request sai định dạng hoặc validation thất bại |
| 401 | JWT thiếu, không hợp lệ hoặc hết hạn |
| 403 | Không đủ quyền truy cập |
| 404 | Không tìm thấy tài nguyên |
| 409 | Xung đột trạng thái hoặc dữ liệu |
| 413 | File vượt dung lượng cho phép |
| 429 | Vượt giới hạn gọi AI |
| 502 / 503 | Dịch vụ AI bên ngoài lỗi hoặc tạm thời không khả dụng |
| 500 | Lỗi không xác định phía Server |

## 10.3. Tính ổn định của thao tác

- Dùng transaction cho các thao tác Database nhiều bước.
- Không giữ transaction mở trong thời gian gọi API AI.
- Có timeout khi gọi Gemini.
- Retry chỉ áp dụng có giới hạn cho lỗi tạm thời phù hợp.
- Các thao tác submit Attempt cần xử lý request lặp để không chấm điểm hoặc ghi nhận kết quả nhiều lần.
- Các thao tác file cần có cơ chế dọn dẹp khi Database và File Storage không đồng bộ.
- Frontend phải phân biệt dữ liệu đã lưu trên Server và dữ liệu đang chờ đồng bộ.

# 11. Kiến trúc triển khai

## 11.1. Môi trường phát triển

| Thành phần | Cách chạy |
|---|---|
| Frontend | Vite Development Server |
| Backend | Spring Boot Application |
| Database | PostgreSQL local hoặc Docker |
| File Storage | Thư mục upload trên máy phát triển |
| AI | Gemini API qua Internet |

Frontend và Backend có thể chạy trên hai cổng khác nhau trong môi trường phát triển. Vite có thể cấu hình proxy `/api` đến Backend để đơn giản hóa việc gọi API và xử lý CORS khi phát triển.

## 11.2. Sơ đồ triển khai

```mermaid
flowchart TB
    User["Người dùng"]
    Browser["Chrome / Edge / Firefox"]

    subgraph APP_SERVER["Máy chủ ứng dụng"]
        Web["Frontend Build"]
        API["Spring Boot Application"]
        Uploads["Upload Directory"]
    end

    DB[("PostgreSQL Server")]
    Gemini["Google Gemini API"]

    User --> Browser
    Browser --> Web
    Browser -->|"HTTPS REST API"| API
    API --> DB
    API --> Uploads
    API -->|"HTTPS"| Gemini
```

## 11.3. Cấu hình môi trường

Tách cấu hình theo môi trường, ví dụ:

- `application-dev.yml`
- `application-prod.yml`
- `.env` hoặc biến môi trường cho Frontend build và Backend runtime.

Các giá trị cần cấu hình bên ngoài source code:

- Database URL, username, password.
- JWT secret.
- Gemini API Key.
- Đường dẫn thư mục upload.
- Giới hạn dung lượng file.
- Cấu hình CORS.
- Thời gian timeout và giới hạn gọi AI.

Không đưa giá trị secret thật vào file mẫu hoặc repository. Có thể cung cấp `.env.example` với giá trị giả để hướng dẫn cấu hình.

## 11.4. Sao lưu và phục hồi

Đối với môi trường triển khai có dữ liệu cần giữ:

- Sao lưu PostgreSQL định kỳ.
- Sao lưu thư mục upload tương ứng với dữ liệu Database.
- Kiểm tra khả năng khôi phục dữ liệu.
- Không chỉ sao lưu Database mà bỏ qua file vật lý.
- Xác định chính sách lưu trữ và xóa dữ liệu trước khi vận hành thực tế.

# 12. Yêu cầu phi chức năng liên quan kiến trúc

| Nhóm | Định hướng thiết kế |
|---|---|
| Security | JWT, BCrypt, kiểm tra quyền sở hữu, bảo vệ API Key và file |
| Performance | Phân trang danh sách, giới hạn kích thước file và nội dung AI |
| Reliability | Transaction, timeout, xử lý lỗi tích hợp và đồng bộ đáp án |
| Maintainability | Phân lớp và chia module theo nghiệp vụ |
| Usability | Frontend có loading, empty, error và trạng thái đồng bộ |
| Compatibility | Hỗ trợ trình duyệt hiện đại theo phạm vi SRS |
| Data Integrity | Ràng buộc Database, snapshot lượt thi và kiểm tra dữ liệu AI |

Các chỉ tiêu định lượng như thời gian phản hồi tối đa, số người dùng đồng thời và mức độ sẵn sàng cần được xác định riêng nếu môn học yêu cầu kiểm thử hiệu năng. Không tự suy diễn các con số này khi SRS chưa quy định.

# 13. Ánh xạ yêu cầu SRS với thành phần kiến trúc

| Nhóm yêu cầu SRS | Thành phần chịu trách nhiệm |
|---|---|
| FR-1 – Authentication | Auth Module, Spring Security, JWT |
| Quản lý môn học | Subject Module |
| Quản lý tài liệu | Document Module, File Storage |
| Sinh đề AI | AI Quiz Generator, Gemini Client |
| Quản lý bộ đề và câu hỏi | Quiz Module |
| Làm bài và chấm điểm | Attempt Module, Grading Service |
| Ôn tập câu sai | Review Service, Attempt Snapshot |
| Thống kê | Analytics Module |
| Xuất PDF | PDF Export Module |
| Data Isolation | Spring Security, Service Layer, Repository queries |
| Lưu lịch sử thi | Attempt Module, PostgreSQL |

# 14. Các quyết định cần xác nhận trước khi triển khai

Các quyết định triển khai dưới đây đã được chốt để làm cơ sở khởi tạo code. Nếu thay đổi sau này, cập nhật ADR và các migration/API liên quan.

| Mã | Quyết định | Lựa chọn đã chốt |
|---|---|---|
| ADR-01 | UI Library | Ant Design (`antd`) cho giao diện quản lý dữ liệu và biểu mẫu; Vite có hướng dẫn tích hợp chính thức. |
| ADR-02 | State Management | React Context/useState cho auth và state giao diện vừa đủ; chưa thêm thư viện state toàn cục. |
| ADR-03 | JWT Storage | Cookie `HttpOnly`, `Secure` trên production, `SameSite=Lax`, 24 giờ; CSRF token gửi qua header. |
| ADR-04 | AI Preview | Bảng PostgreSQL gắn với user, có `expires_at` và `used_at`; xác nhận lưu lấy dữ liệu preview phía server và validate lại thay đổi từ client. |
| ADR-05 | Review Snapshot | Attempt lưu snapshot câu hỏi/đáp án; review tạo snapshot mới từ câu sai của attempt nguồn, có `source_attempt_id`; không phụ thuộc Question còn tồn tại. |
| ADR-06 | Xóa dữ liệu | Subject và Quiz dùng soft delete; giữ Attempt, Answer và snapshot để bảo toàn lịch sử. Xóa Document gỡ metadata/file nhưng giữ source reference dạng văn bản trong Quiz. |
| ADR-07 | File Storage | Local storage ở `storage/uploads/` trong dev; đường dẫn cấu hình bằng `UPLOAD_DIR`, file đặt tên nội bộ và không public. Dọn file sau khi transaction xóa metadata thành công; ghi nhận lỗi dọn để xử lý lại. |
| ADR-08 | PDF Library | Apache PDFBox 3.x để dựng PDF trực tiếp và nhúng font TrueType có glyph tiếng Việt; giữ layout đề/đáp án đơn giản, phân trang rõ. |
## 14.1. Chính sách xóa đã chốt (ADR-06)

- Xóa Subject là soft delete (`deleted_at`): subject bị ẩn khỏi danh sách và không nhận nội dung mới. Giữ bản ghi để lịch sử Attempt còn liên kết được.
- Các Quiz thuộc Subject bị xóa được đánh dấu không hoạt động/soft delete. Không tạo lượt thi mới từ chúng; Attempt đang làm và đã kết thúc vẫn đọc/nộp/xem kết quả theo snapshot.
- Xóa Document xóa metadata và file vật lý theo quy trình dọn file; Quiz không bị xóa. `source_reference` dạng văn bản đã lưu trong câu hỏi được giữ.
- Không cấu hình cascade vật lý từ Subject/Quiz xuống Attempt hoặc snapshot. Chỉ xóa vật lý theo quy trình retention riêng nếu có quyết định sản phẩm sau này.

Cách này ưu tiên tính nhất quán của BR-10/BR-17 và giải quyết xung đột với BR-05 bằng cách hiểu “xóa dữ liệu liên quan” là ẩn/ngừng sử dụng dữ liệu nghiệp vụ, không phá hủy lịch sử đã chấm.

## 14.2. Snapshot lượt ôn câu sai đã chốt (ADR-05)

`Attempt` có `source_attempt_id` nullable. Khi tạo lượt `WRONG_ANSWER_REVIEW`, Review Service đọc các câu sai từ snapshot/answers của lượt nguồn, sao chép nội dung, lựa chọn, đáp án đúng và giải thích vào snapshot của lượt mới. Snapshot mới không cần Question gốc còn tồn tại; `question_id` trong answer có thể nullable.
# 15. Kết luận

Kiến trúc được đề xuất cho hệ thống Trợ lý ôn thi thông minh là mô hình Client–Server, với Frontend ReactJS + Vite, Backend Spring Boot theo Modular Monolith kết hợp Layered Architecture, PostgreSQL làm cơ sở dữ liệu, Local File Storage lưu tài liệu và Gemini API hỗ trợ sinh câu hỏi.

Kiến trúc ưu tiên sự đơn giản, phân chia trách nhiệm rõ ràng, bảo vệ dữ liệu cá nhân, kiểm soát chất lượng đầu ra AI và bảo toàn lịch sử làm bài. Đây là nền tảng để tiếp tục thiết kế cấu trúc thư mục, hoàn thiện ERD chi tiết, đặc tả API và triển khai hệ thống.







