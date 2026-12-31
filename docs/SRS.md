# TÀI LIỆU ĐẶC TẢ YÊU CẦU PHẦN MỀM (SRS)

**Tên dự án:** Hệ thống Trợ lý ôn thi thông minh tích hợp AI (AI Study
Assistant)\
**Phiên bản:** 1.4\
**Loại hình dự án:** Ứng dụng Web -- Đồ án môn học cá nhân\
**Trạng thái:** Bản đặc tả cập nhật, làm cơ sở phân tích, thiết kế, phát
triển và kiểm thử

------------------------------------------------------------------------

## LỊCH SỬ PHIÊN BẢN

  -----------------------------------------------------------------------
  Phiên bản                           Nội dung thay đổi
  ----------------------------------- -----------------------------------
  1.0                                 Đặc tả phạm vi ban đầu: tài khoản,
                                      môn học, sinh đề AI, thi thử, thống
                                      kê và xuất PDF.

  1.1                                 Làm rõ nghiệp vụ; bổ sung quản lý
                                      tài liệu, phiên thi phía Backend,
                                      lịch sử làm bài, kiểm tra chất
                                      lượng dữ liệu AI, nguồn tham chiếu
                                      câu hỏi, API, bảo mật file, quy tắc
                                      thống kê và các yêu cầu phi chức
                                      năng.

  1.2                                 Đồng bộ xác thực JWT bằng cookie
                                      và CSRF; chốt chính sách soft
                                      delete bảo toàn lịch sử thi,
                                      snapshot ôn câu sai, preview AI,
                                      file storage và PDFBox.

  1.3                                 Nâng giới hạn sinh đề AI lên
                                      1–60 câu/lần (preset 5, 10, 15,
                                      20, 30, 40, 50, 60 hoặc nhập tay)
                                      với cơ chế chia 2 đợt tự động
                                      phía Backend cho đề trên 25 câu
                                      (tối ưu Gemini API Free Tier);
                                      nâng giới hạn văn bản nguồn BR-01
                                      lên 150–60.000 ký tự; bổ sung
                                      tính năng Sinh thêm câu hỏi vào
                                      bộ đề đã có (tối đa 300 câu/bộ
                                      đề, hỗ trợ đề cương ôn tập) với
                                      chống trùng lặp và xem trước
                                      trước khi nối.

  1.4                                 Mở rộng quản lý tài liệu & AI đa
                                      phương thức: hỗ trợ thêm ảnh
                                      (`PNG`, `JPG`, `WEBP`), dán ảnh
                                      `Ctrl+V`, kéo-thả & tải lên nhiều
                                      tệp (tối đa 20 tệp/đợt), nâng
                                      giới hạn dung lượng lên 50 MB/tệp
                                      với streaming I/O; cho phép AI
                                      đọc ảnh trực tiếp trong hỏi đáp
                                      và tổng hợp nhiều tài liệu khi
                                      sinh đề; tích hợp Google Drive 2
                                      chiều (OAuth 2.0 `drive.file`,
                                      chọn/nhập từ Drive, tải lên Drive
                                      cá nhân, mã hóa token AES-256-GCM).
  -----------------------------------------------------------------------

## MỤC LỤC

1.  Giới thiệu
2.  Mô tả tổng quan hệ thống
3.  Quy tắc nghiệp vụ
4.  Yêu cầu chức năng
5.  Đặc tả Use Case
6.  Thiết kế cơ sở dữ liệu
7.  Đặc tả API
8.  Yêu cầu phi chức năng
9.  Xử lý lỗi và ngoại lệ
10. Phạm vi triển khai và tiêu chí nghiệm thu
11. Phụ lục: JSON Schema và System Prompt

------------------------------------------------------------------------

# 1. GIỚI THIỆU (INTRODUCTION)

## 1.1. Mục đích tài liệu

Tài liệu này mô tả các yêu cầu chức năng, yêu cầu phi chức năng, quy tắc
nghiệp vụ, mô hình dữ liệu và giao tiếp API của hệ thống **Trợ lý ôn thi
thông minh tích hợp AI**. Đây là cơ sở để phân tích, thiết kế, lập
trình, kiểm thử và đánh giá đồ án.

## 1.2. Phạm vi sản phẩm

Hệ thống là một ứng dụng web hỗ trợ người học tổ chức tài liệu theo môn
học, sử dụng mô hình ngôn ngữ lớn (LLM) để tạo câu hỏi trắc nghiệm từ
tài liệu, chỉnh sửa và quản lý bộ đề, làm bài thi thử, xem giải thích
đáp án và theo dõi tiến độ học tập.

Các chức năng chính:

-   Đăng ký, đăng nhập và quản lý phiên truy cập.
-   Tạo và quản lý môn học.
-   Tải lên, lưu trữ và quản lý tài liệu học tập định dạng PDF/TXT/PNG/JPG/WEBP (tối đa 20 tệp/đợt, 50 MB/tệp; hỗ trợ dán ảnh `Ctrl+V` và kết nối Google Drive 2 chiều).
-   Trích xuất văn bản từ PDF/TXT và đọc trực tiếp ảnh/PDF đa phương thức qua AI.
-   Tạo bộ câu hỏi trắc nghiệm bằng AI dựa trên nội dung người dùng cung
    cấp.
-   Kiểm tra cấu trúc và tính hợp lệ của kết quả AI trước khi lưu.
-   Cho phép người dùng xem trước, chỉnh sửa và xác nhận lưu bộ đề.
-   Tổ chức thi thử, lưu đáp án, chấm điểm và xem lại kết quả.
-   Ôn tập các câu trả lời sai.
-   Xuất bộ đề PDF.
-   Thống kê kết quả và tiến độ học tập.

## 1.3. Đối tượng sử dụng và phân quyền

Hệ thống sử dụng mô hình một vai trò:

**Người học (Student/User):** Có thể quản lý không gian học tập cá nhân,
bao gồm môn học, tài liệu, bộ đề, lượt thi và thống kê.

**Nguyên tắc cô lập dữ liệu (Data Isolation):** Người dùng chỉ được phép
truy cập dữ liệu do chính mình sở hữu. Backend phải xác minh quyền sở
hữu ở mọi API nghiệp vụ; không được chỉ dựa vào ID do Frontend gửi lên.

Phiên bản 1.2 không triển khai vai trò quản trị viên riêng.

## 1.4. Môi trường và công nghệ định hướng

  Thành phần     Công nghệ định hướng
  -------------- --------------------------------------------------------
  Frontend       ReactJS + Vite
  UI             Ant Design hoặc Material UI
  Backend        Java Spring Boot
  Bảo mật        Spring Security + JWT cookie + CSRF
  ORM            Spring Data JPA / Hibernate
  Database       PostgreSQL
  AI             Google Gemini API (nhà cung cấp chính ở phiên bản đầu)
  Biểu đồ        Recharts
  Tài liệu API   Swagger / OpenAPI
  Lưu file       Lưu trên máy chủ ứng dụng trong giai đoạn đồ án
  Xuất PDF       Apache PDFBox 3.x, nhúng font TrueType hỗ trợ tiếng Việt

Các công nghệ trên là định hướng triển khai. Có thể thay đổi thư viện
giao diện hoặc thư viện PDF mà không làm thay đổi yêu cầu nghiệp vụ.
PostgreSQL được chọn thống nhất cho phiên bản này để sử dụng UUID và
JSONB.

## 1.5. Thuật ngữ và định nghĩa

  -----------------------------------------------------------------------
  Thuật ngữ                           Định nghĩa
  ----------------------------------- -----------------------------------
  LLM                                 Mô hình ngôn ngữ lớn dùng để xử lý
                                      và tạo nội dung.

  Quiz                                Bộ đề trắc nghiệm thuộc một môn
                                      học.

  Question                            Một câu hỏi trong bộ đề.

  Attempt                             Một lượt người dùng thực hiện bài
                                      thi.

  Source reference                    Thông tin tham chiếu đến phần tài
                                      liệu làm căn cứ tạo câu hỏi.

  Data Isolation                      Nguyên tắc người dùng chỉ truy cập
                                      được dữ liệu của mình.

  Structured Output                   Cơ chế yêu cầu AI trả kết quả theo
                                      cấu trúc dữ liệu quy định.
  -----------------------------------------------------------------------

------------------------------------------------------------------------

# 2. MÔ TẢ TỔNG QUAN HỆ THỐNG

## 2.1. Các phân hệ

1.  Authentication: đăng ký, đăng nhập, đăng xuất.
2.  Subject Management: quản lý môn học.
3.  Document Management: tải lên, xem và xóa tài liệu.
4.  AI Quiz Generator: tạo, kiểm tra và chỉnh sửa bộ đề bằng AI.
5.  Quiz Management: xem, cập nhật, xóa và sao chép bộ đề.
6.  Quiz Engine: bắt đầu thi, lưu đáp án, nộp bài và chấm điểm.
7.  Review: xem lời giải và luyện tập câu sai.
8.  Analytics: thống kê kết quả học tập.
9.  PDF Export: xuất đề thi và đáp án.

## 2.2. Tác nhân và Use Case tổng quát

![Sơ đồ tổng quan các ca sử dụng của hệ thống](images/use-case-overview.svg)

<details>
<summary>Mã Mermaid gốc (mở để xem hoặc chỉnh sửa)</summary>

```mermaid
flowchart LR
    User([Người học])

    subgraph System[Hệ thống Trợ lý Ôn thi AI]
        UC1(Đăng ký / Đăng nhập / Đăng xuất)
        UC2(Quản lý môn học)
        UC3(Quản lý tài liệu)
        UC4(Sinh bộ đề bằng AI)
        UC5(Xem trước và chỉnh sửa bộ đề)
        UC6(Quản lý bộ đề)
        UC7(Thi thử trực tuyến)
        UC8(Xem kết quả và giải thích)
        UC9(Ôn tập câu sai)
        UC10(Xuất PDF)
        UC11(Xem thống kê tiến độ)
    end

    User --> UC1
    User --> UC2
    User --> UC3
    User --> UC4
    User --> UC5
    User --> UC6
    User --> UC7
    User --> UC8
    User --> UC9
    User --> UC10
    User --> UC11
```
</details>

## 2.3. Phạm vi ngoài hệ thống

Phiên bản 1.2 không bắt buộc triển khai:

-   Hệ thống lớp học, giáo viên và quản lý nhiều người dùng chung.
-   Thi trực tuyến có giám sát bằng camera hoặc chống gian lận chuyên
    sâu.
-   Thanh toán, gói thuê bao hoặc quản lý hạn mức trả phí.
-   Đồng bộ tài liệu với Google Drive/OneDrive.
-   RAG Chatbot hỏi đáp tự do trên toàn bộ kho tài liệu.
-   Flashcard, Study Streak và mục tiêu học tập hằng ngày.

Các nội dung trên có thể xem xét ở phiên bản tiếp theo.

------------------------------------------------------------------------

# 3. QUY TẮC NGHIỆP VỤ (BUSINESS RULES)

  ------------------------------------------------------------------------
  Mã                      Tên quy tắc             Mô tả
  ----------------------- ----------------------- ------------------------
  BR-01                   Độ dài văn bản đầu vào  Nội dung văn bản dùng để
                          AI                      sinh đề phải có từ 150
                                                  đến 60.000 ký tự sau khi
                                                  trích xuất và chuẩn hóa.
                                                  Nếu ngoài giới hạn, hệ
                                                  thống không gửi yêu cầu
                                                  đến AI. (Tệp PDF được
                                                  gửi trực tiếp qua Gemini
                                                  File API.)

  BR-02                   Giới hạn sinh đề AI     Mỗi tài khoản phải chờ
                                                  tối thiểu 30 giây giữa
                                                  hai yêu cầu sinh đề
                                                  thành công hoặc được
                                                  tiếp nhận xử lý; tối đa
                                                  15 yêu cầu trong một
                                                  ngày. Khi vượt giới hạn,
                                                  API trả lỗi giới hạn
                                                  tương ứng và thời điểm
                                                  có thể thử lại nếu xác
                                                  định được.

  BR-03                   Tính điểm               Điểm thang 10 = (số câu
                                                  đúng / tổng số câu được
                                                  chấm) × 10, làm tròn đến
                                                  2 chữ số thập phân. Nếu
                                                  không có câu được chấm,
                                                  điểm bằng 0.

  BR-04                   Hết thời gian thi       Backend là nguồn xác
                                                  định thời hạn. Khi quá
                                                  `deadline_at`, lượt thi
                                                  được chấm với các đáp án
                                                  đã lưu gần nhất; câu
                                                  chưa trả lời được tính
                                                  sai.

  BR-05                   Xóa môn học             Subject được soft delete,
                                                  ẩn khỏi danh sách và
                                                  chặn tạo nội dung mới.
                                                  Quiz thuộc Subject bị
                                                  xóa cũng soft delete.
                                                  Attempt, answers và
                                                  snapshot được giữ để
                                                  bảo toàn lịch sử thi.
                                                  Document metadata/file
                                                  được dọn an toàn; source
                                                  reference dạng văn bản
                                                  trong Quiz vẫn được giữ.

  BR-06                   Quyền sở hữu            Mọi thao tác đọc, tạo,
                                                  sửa, xóa tài liệu, môn
                                                  học, bộ đề và lượt thi
                                                  phải xác minh người dùng
                                                  hiện tại có quyền sở hữu
                                                  tài nguyên.

  BR-07                   Cấu trúc câu hỏi        Mỗi câu hỏi có nội dung,
                                                  đúng 4 lựa chọn A/B/C/D,
                                                  một đáp án đúng duy nhất
                                                  và phần giải thích.

  BR-08                   Số lượng câu hỏi        Người dùng được chọn từ
                                                  1 đến 60 câu/lần (mức
                                                  nhanh: 5, 10, 15, 20,
                                                  30, 40, 50, 60 hoặc nhập
                                                  tay). Đề trên 25 câu tự
                                                  động chia 2 đợt phía
                                                  Backend và gộp thành 1
                                                  bản xem trước duy nhất.
                                                  Hỗ trợ nối thêm câu hỏi
                                                  vào bộ đề đã có tối đa
                                                  300 câu/bộ đề. Bộ đề chỉ
                                                  được lưu nếu có số câu
                                                  hợp lệ theo cấu hình
                                                  hoặc người dùng xác nhận
                                                  số câu thực tế được AI
                                                  tạo ra sau khi hệ thống
                                                  thông báo thiếu dữ liệu.

  BR-09                   Trạng thái lượt thi     Một lượt thi có trạng
                                                  thái `IN_PROGRESS`,
                                                  `COMPLETED` hoặc
                                                  `TIMEOUT`. Lượt thi đã
                                                  kết thúc không được sửa
                                                  đáp án hoặc nộp lại.

  BR-10                   Bảo toàn kết quả thi    Kết quả và nội dung câu
                                                  hỏi tại thời điểm thi
                                                  phải được bảo toàn để
                                                  việc chỉnh sửa bộ đề sau
                                                  này không làm thay đổi
                                                  lịch sử đã chấm.

  BR-11                   Điểm trung bình         Điểm trung bình tích lũy
                                                  là trung bình cộng điểm
                                                  của các lượt thi đã được
                                                  chấm và kết thúc; không
                                                  tính lượt `IN_PROGRESS`.
                                                  Lượt `TIMEOUT` được tính
                                                  nếu Backend đã chấm
                                                  điểm.

  BR-12                   Phân biệt loại lượt thi Lượt thi thông thường có
                                                  `NORMAL`; lượt luyện tập
                                                  câu sai có
                                                  `WRONG_ANSWER_REVIEW`.
                                                  Dashboard phải phân biệt
                                                  hai loại.

  BR-13                   Lưu đáp án đúng         Đáp án đúng và giải
                                                  thích không được trả về
                                                  trong API bắt đầu/làm
                                                  bài. Chỉ được trả về sau
                                                  khi lượt thi kết thúc
                                                  hoặc trong chức năng
                                                  quản lý bộ đề dành cho
                                                  chủ sở hữu.

  BR-14                   Xóa tài liệu nguồn      Xóa tài liệu không xóa
                                                  các bộ đề đã được tạo từ
                                                  tài liệu đó. Nội dung
                                                  câu hỏi đã lưu và nguồn
                                                  tham chiếu dạng văn bản
                                                  vẫn được giữ trong bộ
                                                  đề.

  BR-15                   File upload             Chỉ chấp nhận PDF/TXT;
                                                  phải kiểm tra dung
                                                  lượng, loại nội dung
                                                  thực tế và quyền sở hữu.
                                                  Không tin cậy riêng phần
                                                  mở rộng file.

  BR-16                   Lưu bộ đề AI            Kết quả AI được kiểm tra
                                                  và hiển thị ở bước xem
                                                  trước. Chỉ lưu chính
                                                  thức khi người dùng xác
                                                  nhận.

  BR-17                   Chỉnh sửa bộ đề đang có Việc sửa hoặc xóa bộ đề
                          lượt thi                không được làm thay đổi
                                                  dữ liệu snapshot của các
                                                  lượt thi đã bắt đầu hoặc
                                                  đã kết thúc.
  ------------------------------------------------------------------------

**Quy định thống kê bổ sung:** Các chỉ số tổng quan gồm tổng môn học,
tổng bộ đề đang tồn tại, tổng lượt thi đã kết thúc và điểm trung bình.
Lượt ôn câu sai được hiển thị riêng hoặc có bộ lọc để tránh nhầm lẫn với
lượt thi thông thường.

------------------------------------------------------------------------

# 4. ĐẶC TẢ YÊU CẦU CHỨC NĂNG (FUNCTIONAL REQUIREMENTS)

## 4.1. Phân hệ 1: Quản lý tài khoản (Authentication)

-   **FR-1.1 -- Đăng ký:** Người dùng đăng ký bằng họ tên, email và mật
    khẩu. Email phải đúng định dạng và duy nhất. Mật khẩu tối thiểu 8 ký
    tự và tối đa 72 byte UTF-8 theo giới hạn của BCrypt. Mật khẩu được
    mã hóa bằng BCrypt trước khi lưu.
-   **FR-1.2 -- Đăng nhập:** Người dùng đăng nhập bằng email và mật
    khẩu. Backend xác thực và cấp JWT có thời hạn 24 giờ trong cookie
    `study_access` với thuộc tính `HttpOnly`, `SameSite=Lax`; bật
    `Secure` ở production. Backend cấp CSRF token riêng để Frontend gửi
    qua header `X-XSRF-TOKEN`; cookie `XSRF-TOKEN` được phép đọc bởi JS. JWT không được trả trong JSON hoặc đọc
    bởi JavaScript.
-   **FR-1.3 -- Đăng xuất:** Frontend gọi `POST /api/auth/logout`;
    Backend xóa cookie xác thực và CSRF cookie. JWT stateless đã bị
    đánh cắp vẫn có thể còn hiệu lực đến khi hết hạn; phiên bản này
    không triển khai thu hồi JWT tức thời.
-   **FR-1.4 -- Bảo vệ API:** API nghiệp vụ và logout yêu cầu JWT hợp lệ. Đăng ký, đăng nhập và cấp CSRF token không yêu cầu JWT; mọi request thay đổi dữ liệu đều phải qua CSRF validation.
-   **FR-1.5 -- Thông tin cá nhân:** Người dùng có thể xem và cập nhật
    họ tên. Không cho phép cập nhật email nếu chưa có quy trình xác minh
    email.

## 4.2. Phân hệ 2: Quản lý môn học (Subject Management)

-   **FR-2.1 -- Tạo môn học:** Nhập tên môn học bắt buộc, tối đa 100 ký
    tự; mô tả tùy chọn, tối đa 500 ký tự.
-   **FR-2.2 -- Danh sách môn học:** Hiển thị các môn học thuộc người
    dùng hiện tại, số lượng tài liệu và số lượng bộ đề.
-   **FR-2.3 -- Tìm kiếm môn học:** Tìm theo tên môn học.
-   **FR-2.4 -- Cập nhật môn học:** Cho phép cập nhật tên và mô tả.
-   **FR-2.5 -- Xóa môn học:** Yêu cầu xác nhận; áp dụng soft delete theo
    BR-05. Môn học đã xóa bị ẩn và không thể nhận tài liệu/bộ đề mới.
    Lịch sử Attempt được giữ nguyên.

## 4.3. Phân hệ 3: Quản lý tài liệu (Document Management)

-   **FR-3.1 -- Tải tài liệu:** Người dùng tải file PDF hoặc TXT vào một
    môn học. Hệ thống kiểm tra quyền sở hữu môn học, loại file và dung
    lượng.
-   **FR-3.2 -- Trích xuất văn bản:** Backend trích xuất nội dung văn
    bản từ PDF/TXT. Nếu PDF không có lớp văn bản hoặc là bản scan không
    thể trích xuất, hệ thống thông báo rõ và không sử dụng nội dung rỗng
    để sinh đề.
-   **FR-3.3 -- Lưu tài liệu:** Lưu metadata, đường dẫn file và nội dung
    đã trích xuất. File được lưu trong thư mục do ứng dụng quản lý,
    không lưu trực tiếp byte file trong Database.
-   **FR-3.4 -- Danh sách tài liệu:** Hiển thị tên file, định dạng, dung
    lượng và thời điểm tải lên.
-   **FR-3.5 -- Xem nội dung trích xuất:** Cho phép xem trước nội dung
    văn bản đã trích xuất.
-   **FR-3.6 -- Xóa tài liệu:** Người dùng có thể xóa tài liệu thuộc môn
    học của mình. Các bộ đề đã tạo trước đó vẫn được giữ.
-   **FR-3.7 -- Sử dụng tài liệu để sinh đề:** Người dùng có thể chọn
    tài liệu đã tải lên để làm nguồn tạo đề, không cần tải lại.

## 4.4. Phân hệ 4: Sinh và quản lý bộ đề AI (AI Quiz Generator)

-   **FR-4.1 -- Cấu hình sinh đề:** Người dùng chọn môn học, tên bộ đề,
    số câu (5/10/15), độ khó (EASY/MEDIUM/HARD) và nguồn dữ liệu. Nguồn
    dữ liệu gồm văn bản dán trực tiếp hoặc một tài liệu đã tải lên.
-   **FR-4.2 -- Kiểm tra đầu vào:** Backend kiểm tra độ dài nội dung
    theo BR-01, định dạng và quyền sở hữu nguồn tài liệu, cấu hình số
    câu và độ khó.
-   **FR-4.3 -- Gọi AI:** Backend gửi nội dung và System Prompt đến
    Gemini API. API Key chỉ được lưu trong cấu hình môi trường phía
    Backend.
-   **FR-4.4 -- Structured Output:** Yêu cầu AI trả về JSON theo schema
    quy định tại Phụ lục. Backend không tin cậy trực tiếp nội dung AI
    trả về.
-   **FR-4.5 -- Kiểm tra kết quả AI:** Backend kiểm tra cú pháp JSON, số
    lượng câu, nội dung không rỗng, đủ 4 lựa chọn, đáp án đúng thuộc
    A/B/C/D, giải thích không rỗng và dữ liệu không trùng lặp rõ ràng.
    Kết quả không hợp lệ được thử lại tối đa một lần nếu lỗi có thể khắc
    phục bằng cách gọi lại.
-   **FR-4.6 -- Xem trước:** Hệ thống trả kết quả hợp lệ về Frontend để
    người dùng xem trước. Kết quả chưa được lưu chính thức.
-   **FR-4.7 -- Xác nhận lưu:** Người dùng xác nhận lưu bộ đề. Backend
    tạo bản ghi QUIZZES và QUESTIONS trong một transaction.
-   **FR-4.8 -- Chỉnh sửa câu hỏi:** Người dùng có thể sửa nội dung câu
    hỏi, lựa chọn, đáp án đúng, giải thích và nguồn tham chiếu; có thể
    xóa câu hỏi trước khi lưu hoặc sau khi lưu.
-   **FR-4.9 -- Xuất PDF:** Hỗ trợ hai chế độ: đề thi trắng và đề kèm
    đáp án/giải thích.

**Quy tắc về độ tin cậy:** Hệ thống kiểm tra cấu trúc và các điều kiện
nghiệp vụ có thể xác minh tự động. Việc kiểm tra một đáp án có thực sự
đúng về mặt kiến thức vẫn cần người dùng xem lại; không cam kết AI luôn
chính xác tuyệt đối.

## 4.5. Phân hệ 5: Quản lý bộ đề (Quiz Management)

-   **FR-5.1 -- Danh sách bộ đề:** Hiển thị bộ đề theo môn học, có phân
    trang và thông tin số câu, độ khó, ngày tạo.
-   **FR-5.2 -- Chi tiết bộ đề:** Hiển thị nội dung câu hỏi, các lựa
    chọn, đáp án đúng, giải thích và nguồn tham chiếu cho chủ sở hữu.
-   **FR-5.3 -- Cập nhật bộ đề:** Cho phép sửa tên và độ khó.
-   **FR-5.4 -- Xóa bộ đề:** Yêu cầu xác nhận trước khi xóa. Lịch sử thi
    được xử lý theo BR-10 và chính sách xóa dữ liệu đã công bố.
-   **FR-5.5 -- Sao chép bộ đề:** Cho phép tạo bản sao bộ đề và các câu
    hỏi thuộc bản sao. Bản sao có ID mới và thuộc cùng môn học.
-   **FR-5.6 -- Thống kê bộ đề:** Hiển thị số lượt thi và điểm trung
    bình của bộ đề nếu có dữ liệu.

## 4.6. Phân hệ 6: Thi thử và chấm điểm (Quiz Engine)

-   **FR-6.1 -- Khởi tạo lượt thi:** Người dùng chọn bộ đề và nhấn bắt
    đầu. Backend tạo Attempt với trạng thái `IN_PROGRESS`, `started_at`,
    `deadline_at` và loại lượt thi.
-   **FR-6.2 -- Thời gian làm bài:** Thời gian mặc định bằng số câu × 60
    giây. Backend xác định deadline; Frontend chỉ hiển thị đồng hồ đếm
    ngược.
-   **FR-6.3 -- Trộn câu hỏi:** Người dùng có thể bật/tắt trộn thứ tự
    câu hỏi trước khi bắt đầu. Thứ tự được cố định cho lượt thi đó.
-   **FR-6.4 -- Hiển thị câu hỏi:** API làm bài không trả về
    `correct_answer` và `explanation`.
-   **FR-6.5 -- Điều hướng:** Hiển thị danh sách câu hỏi, trạng thái
    chưa làm/đã chọn/đang xem.
-   **FR-6.6 -- Lưu đáp án:** Frontend lưu tạm đáp án ở LocalStorage để
    hỗ trợ tải lại trang. Đồng thời, đáp án được đồng bộ lên Backend
    thông qua API lưu đáp án.
-   **FR-6.7 -- Nộp bài:** Người dùng xác nhận nộp bài. Backend kiểm tra
    trạng thái và deadline, chấm điểm, lưu kết quả và chuyển trạng thái
    lượt thi.
-   **FR-6.8 -- Tự động kết thúc:** Khi quá deadline, Backend đánh dấu
    `TIMEOUT` và chấm dựa trên các đáp án đã lưu gần nhất.
-   **FR-6.9 -- Kết quả:** Hiển thị điểm, số câu đúng/sai, thời gian làm
    bài, lựa chọn của người dùng, đáp án đúng và giải thích.
-   **FR-6.10 -- Khôi phục lượt thi:** Khi tải lại trang, Frontend có
    thể lấy trạng thái Attempt và đáp án đã lưu từ Backend để tiếp tục
    nếu lượt thi còn `IN_PROGRESS`.
-   **FR-6.11 -- Chống nộp lặp:** Một Attempt chỉ được chấm một lần. Yêu
    cầu nộp lặp không được tạo thêm kết quả hoặc thay đổi điểm đã chấm.

## 4.7. Phân hệ 7: Xem lại và ôn tập (Review)

-   **FR-7.1 -- Xem lịch sử:** Người dùng xem danh sách lượt thi của
    mình, lọc theo môn học, bộ đề, thời gian và loại lượt thi.
-   **FR-7.2 -- Chi tiết lượt thi:** Hiển thị câu trả lời đã chọn, đáp
    án đúng, trạng thái đúng/sai và giải thích tại thời điểm làm bài.
-   **FR-7.3 -- Ôn câu sai:** Tạo lượt luyện tập mới chỉ gồm những câu
    người dùng trả lời sai trong một Attempt đã kết thúc.
-   **FR-7.4 -- Không có câu sai:** Nếu tất cả câu đều đúng, hệ thống
    thông báo và không tạo lượt ôn tập rỗng.
-   **FR-7.5 -- Phân biệt lượt luyện tập:** Lượt ôn câu sai được lưu với
    `attempt_type = WRONG_ANSWER_REVIEW` và không bị tính chung với lượt
    thi thông thường nếu Dashboard đang hiển thị số lượt thi NORMAL.

## 4.8. Phân hệ 8: Thống kê tiến độ (Analytics Dashboard)

-   **FR-8.1 -- Chỉ số tổng quan:** Hiển thị tổng số môn học, tổng số bộ
    đề, tổng lượt thi đã kết thúc và điểm trung bình tích lũy.
-   **FR-8.2 -- Biểu đồ tiến bộ:** Biểu đồ đường thể hiện điểm theo thời
    gian, có bộ lọc theo môn học và loại lượt thi.
-   **FR-8.3 -- Thống kê theo môn:** Hiển thị số lượt thi, điểm trung
    bình và tỷ lệ trả lời đúng theo môn học.
-   **FR-8.4 -- Thống kê câu sai:** Tổng hợp các câu hoặc chủ đề người
    dùng thường trả lời sai khi có đủ dữ liệu.
-   **FR-8.5 -- Quy tắc tính toán:** Các chỉ số tuân theo BR-11 và
    BR-12. API phải trả dữ liệu nhất quán với lịch sử Attempt.

## 4.9. Phân hệ 9: Xuất PDF (PDF Export)

-   **FR-9.1 -- Xuất đề trắng:** Xuất tên bộ đề, thông tin môn học và
    câu hỏi với bốn lựa chọn; không hiển thị đáp án đúng hoặc giải
    thích.
-   **FR-9.2 -- Xuất đáp án:** Xuất bộ đề kèm đáp án đúng và giải thích.
-   **FR-9.3 -- Định dạng:** PDF phải hỗ trợ tiếng Việt, xuống dòng hợp
    lý và không cắt mất nội dung câu hỏi.
-   **FR-9.4 -- Quyền truy cập:** Chỉ chủ sở hữu bộ đề được xuất file.

------------------------------------------------------------------------

# 5. ĐẶC TẢ USE CASE CHÍNH

## 5.1. UC03 -- Sinh bộ câu hỏi bằng AI

  -----------------------------------------------------------------------
  Thuộc tính                          Nội dung
  ----------------------------------- -----------------------------------
  Tác nhân chính                      Người học

  Tiền điều kiện                      Đã đăng nhập; môn học tồn tại và
                                      thuộc người dùng.

  Kích hoạt                           Người dùng chọn chức năng tạo đề
                                      bằng AI.

  Hậu điều kiện thành công            Kết quả được hiển thị ở màn hình
                                      xem trước; chỉ được lưu Database
                                      sau khi người dùng xác nhận.
  -----------------------------------------------------------------------

**Luồng chính**

1.  Người học mở một môn học và chọn "Tạo đề mới bằng AI".
2.  Hệ thống hiển thị form gồm tên đề, số câu, độ khó và nguồn dữ liệu.
3.  Người học dán văn bản hoặc chọn tài liệu đã tải lên.
4.  Frontend gửi yêu cầu đến Backend.
5.  Backend kiểm tra quyền sở hữu, độ dài nội dung và giới hạn tần suất.
6.  Backend gửi nội dung và prompt đến Gemini API.
7.  AI trả về JSON.
8.  Backend parse JSON và kiểm tra schema, số lượng câu, lựa chọn và đáp
    án.
9.  Nếu hợp lệ, Backend trả bản xem trước cho Frontend.
10. Người học xem lại, chỉnh sửa nếu cần và nhấn "Lưu bộ đề".
11. Backend lưu bộ đề và câu hỏi trong transaction.
12. Hệ thống thông báo thành công và chuyển đến trang chi tiết bộ đề.

**Luồng thay thế**

-   3a. Người dùng chọn tài liệu đã tải lên: Backend lấy nội dung trích
    xuất (hoặc PDF gốc qua Gemini File API) và tiếp tục bước 5.
-   6b. Đề có trên 25 câu (26–60 câu): Backend tự động chia thành 2 đợt
    gọi Gemini (nghỉ ngắn giữa 2 đợt để tránh vượt RPM Free Tier), gửi
    kèm danh sách câu hỏi đợt 1 để tránh lặp ý, lọc trùng mềm và gộp
    thành một bản xem trước duy nhất; toàn bộ chỉ tính 1 lượt rate limit.
    Nếu đợt 2 gặp lỗi sau khi đợt 1 đã thành công, hệ thống giữ lại các
    câu hợp lệ của đợt 1 và thông báo số câu thực tế.
-   6c. Sinh thêm câu hỏi vào bộ đề đã có (làm đề cương ôn tập tối đa
    300 câu/bộ đề): Từ trang chi tiết bộ đề, người học chọn tài liệu/văn
    bản và số câu bổ sung; Backend nạp danh sách câu hiện có để tránh
    trùng lặp, tạo preview gắn `targetQuizId`, cho phép chỉnh sửa trước
    khi nối tiếp `order_index` vào cuối bộ đề.
-   9a. AI tạo ít câu hơn yêu cầu nhưng vẫn có câu hợp lệ: Hệ thống
    thông báo số câu thực tế và cho phép người dùng quyết định tiếp tục
    hoặc hủy.
-   10a. Người dùng hủy xem trước: Không lưu bộ đề.

**Luồng ngoại lệ**

-   5a. Văn bản quá ngắn/quá dài: Trả lỗi validation và không gọi AI.
-   5b. Vượt giới hạn: Trả lỗi rate limit và thời điểm có thể thử lại.
-   6a. AI timeout hoặc không khả dụng: Trả lỗi dịch vụ AI; không lưu dữ
    liệu.
-   8a. JSON sai hoặc không đạt kiểm tra: Thử lại tối đa một lần; nếu
    vẫn lỗi, thông báo người dùng.
-   11a. Lưu Database thất bại: Rollback transaction; không tạo bộ đề dở
    dang.

## 5.2. UC05 -- Làm bài thi trắc nghiệm

  -----------------------------------------------------------------------
  Thuộc tính                          Nội dung
  ----------------------------------- -----------------------------------
  Tác nhân chính                      Người học

  Tiền điều kiện                      Đã đăng nhập; bộ đề thuộc quyền sở
                                      hữu và có ít nhất một câu hỏi.

  Hậu điều kiện                       Attempt được chấm và lưu với trạng
                                      thái kết thúc.
  -----------------------------------------------------------------------

**Luồng chính**

1.  Người học chọn bộ đề và nhấn "Bắt đầu làm bài".
2.  Frontend gửi yêu cầu tạo Attempt.
3.  Backend kiểm tra quyền sở hữu, tạo Attempt và xác định deadline.
4.  Backend trả ID Attempt, thời gian bắt đầu, deadline và câu hỏi không
    có đáp án đúng/giải thích.
5.  Người học trả lời và điều hướng giữa các câu.
6.  Frontend lưu tạm LocalStorage và đồng bộ đáp án lên Backend.
7.  Người học nhấn "Nộp bài" và xác nhận.
8.  Backend kiểm tra Attempt còn `IN_PROGRESS` và chưa quá deadline.
9.  Backend đối chiếu đáp án, tính điểm, lưu kết quả và chuyển trạng
    thái `COMPLETED`.
10. Frontend hiển thị kết quả và giải thích.

**Luồng thay thế và ngoại lệ**

-   6a. Mất mạng: Giữ đáp án ở LocalStorage, hiển thị trạng thái chưa
    đồng bộ và cho phép thử đồng bộ lại. Không khẳng định đáp án đã được
    lưu trên Server khi chưa nhận xác nhận.
-   7a. Người dùng không xác nhận: Tiếp tục lượt thi.
-   8a. Deadline đã qua: Backend xử lý kết thúc theo BR-04, không chấp
    nhận đáp án đến muộn.
-   8b. Attempt đã kết thúc: Trả kết quả đã lưu, không chấm lại.
-   10a. Tải lại trang: Frontend gọi API lấy trạng thái Attempt; nếu còn
    thời gian thì tiếp tục từ dữ liệu Server.

## 5.3. UC02 -- Quản lý môn học và tài liệu

1.  Người học mở danh sách môn học.
2.  Chọn tạo môn học và nhập tên, mô tả.
3.  Backend xác thực dữ liệu và lưu môn học.
4.  Người học mở chi tiết môn học và tải tài liệu PDF/TXT.
5.  Backend kiểm tra file, lưu file và trích xuất văn bản.
6.  Hệ thống hiển thị tài liệu trong danh sách.
7.  Người học có thể xem nội dung trích xuất hoặc xóa tài liệu.

## 5.4. UC07 -- Ôn tập câu trả lời sai

1.  Người học mở kết quả của một lượt thi đã kết thúc.
2.  Chọn "Ôn tập câu sai".
3.  Backend lấy danh sách câu sai từ dữ liệu Attempt.
4.  Nếu không có câu sai, hệ thống thông báo.
5.  Nếu có, Backend tạo lượt luyện tập mới với loại
    `WRONG_ANSWER_REVIEW`.
6.  Người học làm lại các câu đó và xem kết quả.

------------------------------------------------------------------------

# 6. THIẾT KẾ CƠ SỞ DỮ LIỆU (DATABASE DESIGN)

## 6.1. Quy ước dữ liệu

-   Database: PostgreSQL.
-   Khóa chính: UUID.
-   Thời gian: lưu theo UTC ở Backend/Database; Frontend hiển thị theo
    múi giờ thiết bị.
-   Các bảng nghiệp vụ cần có `created_at`; các bảng có thể chỉnh sửa
    cần có `updated_at`.
-   Các trường trạng thái và loại dữ liệu có tập giá trị được quy định
    rõ.
-   Dữ liệu JSONB chỉ dùng cho cấu trúc linh hoạt; dữ liệu cần truy vấn
    và ràng buộc thường xuyên nên tách thành cột/bảng riêng.

## 6.2. ERD

![Sơ đồ ERD và các bảng dữ liệu trong SRS phiên bản 1.2](images/database-erd.svg)

<details>
<summary>Mã sơ đồ Mermaid (mở để xem hoặc chỉnh sửa)</summary>

```mermaid
erDiagram
    USERS ||--o{ SUBJECTS : owns
    USERS ||--o{ STUDY_DOCUMENTS : uploads
    USERS ||--o{ ATTEMPTS : performs
    USERS ||--o{ AI_GENERATION_PREVIEWS : owns
    SUBJECTS ||--o{ AI_GENERATION_PREVIEWS : targets
    STUDY_DOCUMENTS o|--o{ AI_GENERATION_PREVIEWS : source
    SUBJECTS ||--o{ STUDY_DOCUMENTS : contains
    SUBJECTS ||--o{ QUIZZES : contains
    QUIZZES ||--o{ QUESTIONS : contains
    QUIZZES ||--o{ ATTEMPTS : has
    ATTEMPTS ||--o{ ATTEMPT_ANSWERS : records
    ATTEMPTS o|--o{ ATTEMPTS : source_for_review
    QUESTIONS ||--o{ ATTEMPT_ANSWERS : answered

    USERS {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        timestamp created_at
        timestamp updated_at
    }
    SUBJECTS {
        uuid id PK
        uuid user_id FK
        varchar name
        text description
        timestamp created_at
        timestamp updated_at
        timestamp deleted_at
    }
    STUDY_DOCUMENTS {
        uuid id PK
        uuid subject_id FK
        uuid user_id FK
        varchar title
        varchar file_name
        varchar file_type
        varchar file_path
        bigint file_size
        text extracted_content
        timestamp created_at
        timestamp updated_at
    }
    QUIZZES {
        uuid id PK
        uuid subject_id FK
        varchar title
        varchar difficulty
        int question_count
        timestamp created_at
        timestamp updated_at
        timestamp deleted_at
    }
    QUESTIONS {
        uuid id PK
        uuid quiz_id FK
        text content
        jsonb options
        char correct_answer
        text explanation
        text source_reference
        int order_index
        timestamp created_at
        timestamp updated_at
    }
    ATTEMPTS {
        uuid id PK
        uuid quiz_id FK
        uuid source_attempt_id FK
        uuid user_id FK
        varchar status
        varchar attempt_type
        timestamp started_at
        timestamp deadline_at
        timestamp completed_at
        decimal score
        int correct_count
        int total_questions
        int duration_seconds
        timestamp created_at
    }
    AI_GENERATION_PREVIEWS {
        uuid id PK
        uuid user_id FK
        uuid subject_id FK
        uuid document_id FK
        jsonb validated_payload
        timestamp expires_at
        timestamp used_at
        timestamp created_at
    }
    ATTEMPT_ANSWERS {
        uuid id PK
        uuid attempt_id FK
        uuid question_id FK
        text question_snapshot
        jsonb options_snapshot
        char correct_answer_snapshot
        text explanation_snapshot
        char selected_option
        boolean is_correct
        int order_index
    }
```
</details>

**Ghi chú:** `ATTEMPT_ANSWERS` lưu snapshot nội dung câu hỏi, lựa chọn,
đáp án đúng và giải thích tại thời điểm bắt đầu/ghi nhận lượt thi.
Snapshot giúp lịch sử không bị thay đổi khi chủ sở hữu chỉnh sửa bộ đề
sau này. API làm bài không được trả các trường snapshot chứa đáp án đúng
trước khi nộp.

## 6.3. Từ điển dữ liệu

### Bảng USERS

  Cột             Kiểu           Ràng buộc          Mô tả
  --------------- -------------- ------------------ -----------------
  id              UUID           PK                 ID người dùng
  email           VARCHAR(255)   UNIQUE, NOT NULL   Email đăng nhập
  password_hash   VARCHAR(255)   NOT NULL           Mật khẩu BCrypt
  full_name       VARCHAR(100)   NOT NULL           Họ tên
  created_at      TIMESTAMP      NOT NULL           Ngày tạo
  updated_at      TIMESTAMP      NOT NULL           Ngày cập nhật

### Bảng SUBJECTS

  Cột           Kiểu           Ràng buộc                 Mô tả
  ------------- -------------- ------------------------- ---------------
  id            UUID           PK                        ID môn học
  user_id       UUID           FK → USERS.id, NOT NULL   Chủ sở hữu
  name          VARCHAR(100)   NOT NULL                  Tên môn
  description   VARCHAR(500)   NULL                      Mô tả
  created_at    TIMESTAMP      NOT NULL                  Ngày tạo
  updated_at    TIMESTAMP      NOT NULL                  Ngày cập nhật
  deleted_at    TIMESTAMP      NULL                      Thời điểm soft delete

### Bảng STUDY_DOCUMENTS

  Cột                 Kiểu           Ràng buộc                    Mô tả
  ------------------- -------------- ---------------------------- ---------------------
  id                  UUID           PK                           ID tài liệu
  subject_id          UUID           FK → SUBJECTS.id, NOT NULL   Môn học
  user_id             UUID           FK → USERS.id, NOT NULL      Người tải
  title               VARCHAR(200)   NOT NULL                     Tên hiển thị
  file_name           VARCHAR(255)   NOT NULL                     Tên file gốc
  file_type           VARCHAR(20)    NOT NULL                     PDF/TXT
  file_path           VARCHAR(500)   NOT NULL                     Đường dẫn lưu file
  file_size           BIGINT         NOT NULL                     Dung lượng byte
  extracted_content   TEXT           NOT NULL                     Nội dung trích xuất
  created_at          TIMESTAMP      NOT NULL                     Ngày tải
  updated_at          TIMESTAMP      NOT NULL                     Ngày cập nhật

### Bảng QUIZZES

  Cột              Kiểu           Ràng buộc                    Mô tả
  ---------------- -------------- ---------------------------- ------------------
  id               UUID           PK                           ID bộ đề
  subject_id       UUID           FK → SUBJECTS.id, NOT NULL   Môn học
  title            VARCHAR(200)   NOT NULL                     Tên bộ đề
  difficulty       VARCHAR(20)    NOT NULL                     EASY/MEDIUM/HARD
  question_count   INT            NOT NULL, \> 0               Số câu hiện có
  created_at       TIMESTAMP      NOT NULL                     Ngày tạo
  updated_at       TIMESTAMP      NOT NULL                     Ngày cập nhật
  deleted_at       TIMESTAMP      NULL                         Thời điểm soft delete

### Bảng QUESTIONS

  Cột                Kiểu        Ràng buộc                    Mô tả
  ------------------ ----------- ---------------------------- --------------------------
  id                 UUID        PK                           ID câu hỏi
  quiz_id            UUID        FK → QUIZZES.id, NOT NULL    Bộ đề
  content            TEXT        NOT NULL                     Nội dung câu hỏi
  options            JSONB       NOT NULL                     Đối tượng A/B/C/D
  correct_answer     CHAR(1)     CHECK IN ('A','B','C','D')   Đáp án đúng
  explanation        TEXT        NOT NULL                     Giải thích
  source_reference   TEXT        NULL                         Phần tài liệu tham chiếu
  order_index        INT         NOT NULL                     Thứ tự câu
  created_at         TIMESTAMP   NOT NULL                     Ngày tạo
  updated_at         TIMESTAMP   NOT NULL                     Ngày cập nhật

### Bảng ATTEMPTS

  Cột                Kiểu           Ràng buộc                   Mô tả
  ------------------ -------------- --------------------------- -------------------------------
  id                 UUID           PK                          ID lượt thi
  quiz_id            UUID           FK → QUIZZES.id, NOT NULL   Bộ đề
  source_attempt_id  UUID           FK → ATTEMPTS.id, NULL      Attempt nguồn cho lượt ôn
  user_id            UUID           FK → USERS.id, NOT NULL     Người làm
  status             VARCHAR(20)    NOT NULL                    IN_PROGRESS/COMPLETED/TIMEOUT
  attempt_type       VARCHAR(30)    NOT NULL                    NORMAL/WRONG_ANSWER_REVIEW
  started_at         TIMESTAMP      NOT NULL                    Thời điểm bắt đầu
  deadline_at        TIMESTAMP      NOT NULL                    Hạn nộp
  completed_at       TIMESTAMP      NULL                        Thời điểm kết thúc
  score              DECIMAL(4,2)   NULL khi đang làm           Điểm 0--10
  correct_count      INT            NULL khi đang làm           Số câu đúng
  total_questions    INT            NOT NULL                    Tổng câu trong lượt
  duration_seconds   INT            NULL khi đang làm           Thời gian thực tế
  created_at         TIMESTAMP      NOT NULL                    Ngày tạo

### Bảng AI_GENERATION_PREVIEWS

| Cột | Kiểu | Ràng buộc | Mô tả |
|---|---|---|---|
| id | UUID | PK | ID preview |
| user_id | UUID | FK → USERS.id, NOT NULL | Chủ sở hữu preview |
| subject_id | UUID | FK → SUBJECTS.id, NOT NULL | Môn học đích |
| document_id | UUID | FK → STUDY_DOCUMENTS.id, NULL | Tài liệu nguồn nếu có |
| validated_payload | JSONB | NOT NULL | Nội dung preview đã validate |
| expires_at | TIMESTAMP | NOT NULL | Thời hạn preview |
| used_at | TIMESTAMP | NULL | Thời điểm đã xác nhận lưu |
| created_at | TIMESTAMP | NOT NULL | Thời điểm tạo |

Backend chỉ chấp nhận preview còn hạn, chưa dùng và thuộc người dùng hiện tại. Nếu Frontend gửi nội dung chỉnh sửa, Backend validate lại trước khi lưu Quiz.
### Bảng ATTEMPT_ANSWERS

  -------------------------------------------------------------------------------
  Cột                       Kiểu              Ràng buộc         Mô tả
  ------------------------- ----------------- ----------------- -----------------
  id                        UUID              PK                ID đáp án lượt
                                                                thi

  attempt_id                UUID              FK → ATTEMPTS.id, Lượt thi
                                              NOT NULL          

  question_id               UUID              FK →              Câu hỏi gốc
                                              QUESTIONS.id,     
                                              NULL nếu câu      
                                              nguồn đã bị xóa   

  question_snapshot         TEXT              NOT NULL          Nội dung câu tại
                                                                thời điểm thi

  options_snapshot          JSONB             NOT NULL          Bốn lựa chọn tại
                                                                thời điểm thi

  correct_answer_snapshot   CHAR(1)           NOT NULL          Đáp án đúng
                                                                snapshot

  explanation_snapshot      TEXT              NOT NULL          Giải thích
                                                                snapshot

  selected_option           CHAR(1)           NULL              Lựa chọn người
                                                                dùng

  is_correct                BOOLEAN           NULL khi chưa     Kết quả đúng/sai
                                              chấm              

  order_index               INT               NOT NULL          Thứ tự trong lượt
                                                                thi
  -------------------------------------------------------------------------------

**Ràng buộc và chỉ mục đề xuất**

-   `USERS.email` có UNIQUE INDEX.
-   `SUBJECTS.user_id`, `STUDY_DOCUMENTS.subject_id`,
    `QUIZZES.subject_id`, `QUESTIONS.quiz_id`, `ATTEMPTS.user_id`,
    `ATTEMPTS.quiz_id` có index phù hợp.
-   `ATTEMPT_ANSWERS` có UNIQUE (`attempt_id`, `order_index`) và UNIQUE
    (`attempt_id`, `question_id`) khi question_id có giá trị.
-   `score` nằm trong khoảng 0--10.
-   `question_count` và `total_questions` lớn hơn 0.
-   Các trường enum phải giới hạn trong các giá trị đã quy định.

------------------------------------------------------------------------

# 7. ĐẶC TẢ GIAO TIẾP API (REST API)

## 7.1. Quy ước chung

-   Base URL: `/api`.
-   Request/response dùng JSON, trừ upload file dùng `multipart/form-data`.
-   JWT được gửi tự động qua cookie `study_access`; không dùng header
    `Authorization: Bearer` trong phiên bản 1.2.
-   Cookie JWT có thuộc tính `HttpOnly`, `SameSite=Lax`, thời hạn 24 giờ;
    bật `Secure` ở production. Frontend không đọc JWT.
-   Request thay đổi dữ liệu phải gửi CSRF token trong header
    `X-XSRF-TOKEN`; Frontend lấy token từ cookie `XSRF-TOKEN`, Backend
    xác minh token.
-   Development dùng Vite proxy `/api` để FE/BE cùng origin; production
    dùng cùng site qua reverse proxy.
-   ID dùng UUID; thời gian trả về ISO-8601; danh sách lớn hỗ trợ phân trang.
-   Backend lấy user hiện tại từ JWT đã xác thực, không tin cậy
    `user_id` gửi trong request body.
## 7.2. Authentication

  Method   Endpoint               Chức năng
  -------- ---------------------- -----------------------------------
  POST     `/api/auth/register`   Đăng ký
  POST     `/api/auth/login`      Đăng nhập, đặt cookie JWT và trả user
  GET      `/api/auth/csrf`       Set cookie XSRF-TOKEN và trả CSRF token
  POST     `/api/auth/logout`     Xóa cookie JWT và CSRF
  GET      `/api/auth/me`         Lấy thông tin người dùng hiện tại
  PATCH    `/api/auth/me`         Cập nhật họ tên người dùng hiện tại

## 7.3. Subjects

  Method   Endpoint               Chức năng
  -------- ---------------------- -------------------
  GET      `/api/subjects`        Danh sách môn học
  POST     `/api/subjects`        Tạo môn học
  GET      `/api/subjects/{id}`   Chi tiết môn học
  PUT      `/api/subjects/{id}`   Cập nhật môn học
  DELETE   `/api/subjects/{id}`   Xóa môn học

## 7.4. Documents

  Method   Endpoint                                Chức năng
  -------- --------------------------------------- ----------------------------
  GET      `/api/subjects/{subjectId}/documents`   Danh sách tài liệu
  POST     `/api/subjects/{subjectId}/documents`   Upload tài liệu
  GET      `/api/documents/{id}`                   Chi tiết metadata tài liệu
  GET      `/api/documents/{id}/content`           Xem nội dung trích xuất
  DELETE   `/api/documents/{id}`                   Xóa tài liệu

## 7.5. Quizzes và Questions

  -------------------------------------------------------------------------------------
  Method                  Endpoint                              Chức năng
  ----------------------- ------------------------------------- -----------------------
  POST                    `/api/quizzes/generate`               Gửi nội dung và cấu
                                                                hình để AI tạo bản xem
                                                                trước (1–60 câu), chưa lưu

  POST                    `/api/quizzes/{quizId}/questions/generate`  Sinh bản xem trước các câu
                                                                      hỏi bổ sung cho bộ đề đã có
                                                                      (chống trùng câu hiện có)

  POST                    `/api/quizzes/{quizId}/questions/append`    Xác nhận preview và nối câu
                                                                      hỏi mới vào cuối bộ đề
                                                                      (tối đa 300 câu/bộ đề)

  POST                    `/api/subjects/{subjectId}/quizzes`   Xác nhận và lưu bộ đề
                                                                đã xem trước

  GET                     `/api/subjects/{subjectId}/quizzes`   Danh sách bộ đề của môn

  GET                     `/api/quizzes/{id}`                   Chi tiết bộ đề dành cho
                                                                chủ sở hữu

  PUT                     `/api/quizzes/{id}`                   Cập nhật thông tin bộ
                                                                đề

  DELETE                  `/api/quizzes/{id}`                   Xóa bộ đề

  POST                    `/api/quizzes/{id}/duplicate`         Sao chép bộ đề

  PUT                     `/api/questions/{id}`                 Cập nhật câu hỏi

  DELETE                  `/api/questions/{id}`                 Xóa câu hỏi
  -------------------------------------------------------------------------------------

## 7.6. Attempts

  -------------------------------------------------------------------------------------------
  Method                  Endpoint                                    Chức năng
  ----------------------- ------------------------------------------- -----------------------
  POST                    `/api/quizzes/{id}/start`                   Tạo lượt thi và trả câu
                                                                      hỏi không có đáp án

  GET                     `/api/attempts/{id}`                        Lấy trạng thái và dữ
                                                                      liệu lượt thi

  PUT                     `/api/attempts/{id}/answers`                Đồng bộ một hoặc nhiều
                                                                      đáp án

  POST                    `/api/attempts/{id}/submit`                 Nộp bài và chấm điểm

  GET                     `/api/attempts`                             Lịch sử lượt thi của
                                                                      người dùng

  GET                     `/api/attempts/{id}/result`                 Xem kết quả lượt thi đã
                                                                      kết thúc

  POST                    `/api/attempts/{id}/review-wrong-answers`   Tạo lượt ôn câu sai
  -------------------------------------------------------------------------------------------

## 7.7. Analytics và PDF

  Method   Endpoint                                 Chức năng
  -------- ---------------------------------------- -------------------------
  GET      `/api/analytics/overview`                Chỉ số tổng quan
  GET      `/api/analytics/progress`                Dữ liệu biểu đồ tiến bộ
  GET      `/api/analytics/subjects/{id}`           Thống kê theo môn
  GET      `/api/quizzes/{id}/export?mode=blank`    Xuất PDF đề trắng
  GET      `/api/quizzes/{id}/export?mode=answer`   Xuất PDF kèm đáp án

## 7.8. Ví dụ API

### Bắt đầu lượt thi

``` http
POST /api/quizzes/{quizId}/start
Cookie: study_access=<JWT>; XSRF-TOKEN=<csrf-token>
X-XSRF-TOKEN: <csrf-token>
Content-Type: application/json
```

Request:

``` json
{
  "shuffle_questions": true,
  "attempt_type": "NORMAL"
}
```

Response:

``` json
{
  "attempt_id": "uuid",
  "status": "IN_PROGRESS",
  "started_at": "2026-12-09T08:00:00Z",
  "deadline_at": "2026-12-09T08:10:00Z",
  "duration_seconds": 600,
  "questions": [
    {
      "question_id": "uuid",
      "question_text": "TCP hoạt động ở tầng nào của mô hình OSI?",
      "options": {
        "A": "Application",
        "B": "Transport",
        "C": "Network",
        "D": "Data Link"
      },
      "order_index": 1
    }
  ]
}
```

### Đồng bộ đáp án

``` http
PUT /api/attempts/{attemptId}/answers
Cookie: study_access=<JWT>; XSRF-TOKEN=<csrf-token>
X-XSRF-TOKEN: <csrf-token>
Content-Type: application/json
```

Request:

``` json
{
  "answers": [
    {
      "question_id": "uuid",
      "selected_option": "B"
    }
  ]
}
```

Response:

``` json
{
  "attempt_id": "uuid",
  "saved": true,
  "saved_at": "2026-12-09T08:03:00Z"
}
```

### Nộp bài

``` http
POST /api/attempts/{attemptId}/submit
Cookie: study_access=<JWT>; XSRF-TOKEN=<csrf-token>
X-XSRF-TOKEN: <csrf-token>
```

Response:

``` json
{
  "attempt_id": "uuid",
  "status": "COMPLETED",
  "score": 8.0,
  "correct_count": 8,
  "total_questions": 10,
  "duration_seconds": 420
}
```

### Lỗi API thống nhất

Response lỗi đề xuất:

``` json
{
  "timestamp": "2026-12-09T08:00:00Z",
  "status": 400,
  "code": "VALIDATION_ERROR",
  "message": "Dữ liệu đầu vào không hợp lệ",
  "field_errors": {
    "name": "Tên môn học không được để trống"
  }
}
```

Các HTTP Status Code chính:

  Status    Ý nghĩa
  --------- -------------------------------------------------------
  200       Thành công
  201       Tạo mới thành công
  204       Xóa thành công, không có response body
  400       Dữ liệu đầu vào không hợp lệ
  401       Chưa đăng nhập hoặc JWT không hợp lệ
  403       Không có quyền thực hiện
  404       Không tìm thấy tài nguyên
  409       Xung đột dữ liệu hoặc trạng thái
  413       File vượt dung lượng cho phép
  415       Định dạng file không hỗ trợ
  429       Vượt giới hạn tần suất
  500       Lỗi hệ thống
  502/503   Dịch vụ AI bên ngoài lỗi hoặc tạm thời không khả dụng
  504       Dịch vụ AI timeout

------------------------------------------------------------------------

# 8. YÊU CẦU PHI CHỨC NĂNG (NON-FUNCTIONAL REQUIREMENTS)

## 8.1. Hiệu năng

-   NFR-01: API CRUD thông thường có thời gian phản hồi mục tiêu dưới
    500ms trong điều kiện thử nghiệm thông thường, không tính thời gian
    tải file lớn hoặc gọi AI.
-   NFR-02: Thời gian sinh đề AI mục tiêu dưới 30 giây cho bộ 10 câu
    trong điều kiện dịch vụ AI hoạt động bình thường. Đây là mục tiêu,
    không phải cam kết tuyệt đối do phụ thuộc nhà cung cấp bên ngoài.
-   NFR-03: Frontend phải có trạng thái loading khi gọi API mất thời
    gian.
-   NFR-04: Danh sách môn học, tài liệu, bộ đề và lịch sử thi phải hỗ
    trợ phân trang khi cần.

## 8.2. Bảo mật

-   NFR-05: Mật khẩu phải được mã hóa BCrypt với strength tối thiểu 10.
-   NFR-06: API Key AI chỉ lưu ở biến môi trường hoặc hệ thống quản lý
    secret phía Backend; không đưa vào mã nguồn hoặc bundle Frontend.
-   NFR-07: API nghiệp vụ phải xác thực JWT và kiểm tra quyền sở hữu tài
    nguyên.
-   NFR-08: API làm bài không trả đáp án đúng và giải thích trước khi
    Attempt kết thúc.
-   NFR-09: Kiểm tra file upload theo MIME type/nội dung, phần mở rộng,
    dung lượng và tên file an toàn.
-   NFR-10: Đường dẫn lưu file không được cho phép người dùng truy cập
    tùy ý ngoài thư mục lưu trữ do ứng dụng quản lý.
-   NFR-11: Không ghi mật khẩu, JWT hoặc API Key vào log.
-   NFR-12: Frontend/Backend dùng cùng origin qua Vite proxy khi dev và
    reverse proxy khi production; nếu tách origin, CORS chỉ cho phép
    origin cấu hình và credentials không dùng wildcard.
-   NFR-13: Khi xác thực bằng cookie, Backend bật CSRF protection; mọi request thay đổi dữ liệu, gồm đăng ký/đăng nhập/đăng xuất, thiếu hoặc sai CSRF token đều bị từ chối.

## 8.3. Tính khả dụng và trải nghiệm người dùng

-   NFR-14: Giao diện hỗ trợ Desktop và Mobile, tối thiểu tham chiếu
    1920×1080 và 375×812.
-   NFR-15: Có thông báo rõ ràng cho thao tác thành công, lỗi nhập liệu,
    lỗi mạng và lỗi dịch vụ AI.
-   NFR-16: Các thao tác xóa phải có hộp thoại xác nhận.
-   NFR-17: Người dùng có thể tải lại trang khi đang thi mà không mất
    các đáp án đã được đồng bộ lên Backend.

## 8.4. Độ tin cậy và toàn vẹn dữ liệu

-   NFR-18: Các thao tác lưu bộ đề và chấm điểm phải sử dụng transaction
    khi cập nhật nhiều bảng.
-   NFR-19: Một Attempt chỉ được kết thúc và chấm điểm một lần; xử lý
    nộp bài phải an toàn khi nhận request lặp.
-   NFR-20: Khi AI trả JSON lỗi, Backend được phép retry tối đa một lần;
    không lưu dữ liệu chưa qua kiểm tra.
-   NFR-21: Khi mất kết nối trong lúc thi, Frontend giữ bản đáp án tạm ở
    LocalStorage và hiển thị rõ trạng thái đồng bộ.
-   NFR-22: Lỗi khi xóa file vật lý không được làm mất metadata theo
    cách khiến hệ thống không thể nhận biết file cần dọn dẹp.

## 8.5. Khả năng bảo trì

-   NFR-23: Backend phân tách Controller, Service, Repository, DTO,
    Entity và cấu hình bảo mật.
-   NFR-24: Tích hợp AI thông qua một service riêng để có thể thay nhà
    cung cấp mà không sửa nghiệp vụ chính.
-   NFR-25: Các API chính được mô tả bằng Swagger/OpenAPI.
-   NFR-26: Các quy tắc tính điểm, kiểm tra câu hỏi và quyền sở hữu cần
    có kiểm thử tự động.

## 8.6. Sao lưu và phục hồi

-   NFR-27: Cần có hướng dẫn sao lưu PostgreSQL và thư mục file upload.
-   NFR-28: Khi phục hồi, Database và file upload cần được khôi phục
    đồng bộ ở cùng mốc sao lưu gần nhất.
-   NFR-29: Đồ án phải có hướng dẫn cấu hình môi trường để chạy lại hệ
    thống trên máy khác.

------------------------------------------------------------------------

# 9. XỬ LÝ LỖI VÀ NGOẠI LỆ

## 9.1. Lỗi xác thực và phân quyền

-   Email đã tồn tại: trả `409 EMAIL_ALREADY_EXISTS`.
-   Sai email hoặc mật khẩu: trả thông báo đăng nhập thất bại chung,
    không tiết lộ tài khoản có tồn tại hay không.
-   JWT hết hạn/không hợp lệ: trả 401.
-   Người dùng truy cập dữ liệu của người khác: từ chối truy cập; có thể
    trả 404 để tránh tiết lộ sự tồn tại của tài nguyên.

## 9.2. Lỗi tài liệu

-   File không đúng PDF/TXT: trả 415.
-   File quá dung lượng: trả 413.
-   PDF không trích xuất được văn bản: thông báo người dùng thử file có
    lớp văn bản hoặc nhập nội dung thủ công.
-   Nội dung trích xuất rỗng hoặc dưới 150 ký tự: không cho phép gửi
    sinh đề.

**Giới hạn file:** Phiên bản 1.2 giữ giới hạn đã đề xuất ở 1.1: tối đa 10 MB/file. Giá trị này
có thể cấu hình trong Backend.

## 9.3. Lỗi AI

  -----------------------------------------------------------------------
  Trường hợp                          Cách xử lý
  ----------------------------------- -----------------------------------
  API Key không hợp lệ                Ghi log kỹ thuật an toàn, thông báo
                                      lỗi cấu hình dịch vụ

  Hết quota                           Thông báo dịch vụ AI tạm thời không
                                      khả dụng

  HTTP 429                            Không retry liên tục; trả thông báo
                                      giới hạn

  Timeout                             Dừng xử lý theo timeout cấu hình và
                                      cho phép người dùng thử lại

  JSON sai schema                     Retry tối đa một lần, sau đó trả
                                      lỗi

  Không đủ dữ liệu                    Thông báo số câu có thể tạo hoặc
                                      yêu cầu bổ sung tài liệu

  Người dùng đóng trang               Không tự lưu bộ đề; kết quả xem
                                      trước tạm thời có thể mất
  -----------------------------------------------------------------------

## 9.4. Lỗi trong quá trình thi

-   Không đồng bộ được đáp án: giữ bản LocalStorage và hiển thị "Chưa
    đồng bộ".
-   Người dùng nộp nhiều lần: trả kết quả đã chấm của Attempt.
-   Hết deadline: Backend kết thúc lượt thi, không chấp nhận đáp án đến
    muộn.
-   Attempt không thuộc người dùng: từ chối truy cập.
-   Bộ đề bị xóa trong khi có Attempt đang làm: hệ thống phải bảo toàn
    dữ liệu Attempt; không làm mất snapshot câu hỏi của lượt thi đang
    diễn ra.

------------------------------------------------------------------------

# 10. PHẠM VI TRIỂN KHAI VÀ TIÊU CHÍ NGHIỆM THU

## 10.1. Phân loại ưu tiên

### P0 -- Bắt buộc trong phiên bản đồ án

-   Đăng ký, đăng nhập, JWT và phân quyền dữ liệu.
-   CRUD môn học.
-   Upload, trích xuất, xem và xóa tài liệu PDF/TXT.
-   Sinh đề AI từ văn bản hoặc tài liệu đã lưu.
-   Kiểm tra JSON và dữ liệu câu hỏi trước khi lưu.
-   Xem trước, xác nhận lưu và chỉnh sửa bộ đề.
-   CRUD bộ đề cơ bản.
-   Bắt đầu thi, lưu đáp án Backend, nộp bài, tự kết thúc theo deadline.
-   Chấm điểm, xem kết quả và lịch sử thi.
-   Dashboard tổng quan và biểu đồ tiến bộ cơ bản.
-   Xử lý lỗi và bảo vệ API.

### P1 -- Nên có nếu đủ thời gian

-   Nguồn tham chiếu cho từng câu hỏi.
-   Sao chép bộ đề.
-   Ôn tập câu sai.
-   Xuất PDF đề trắng và đề kèm đáp án.
-   Phân tích kiến thức/câu hỏi thường sai.
-   Thống kê chi tiết theo môn học.

### P2 -- Định hướng phát triển sau đồ án

-   RAG Chatbot hỏi đáp theo tài liệu.
-   Flashcard AI.
-   Study Streak và mục tiêu học tập hằng ngày.
-   Chế độ thi nâng cao.
-   Hỗ trợ thêm DOCX, PPTX hoặc các định dạng khác.
-   Lưu trữ file bằng Object Storage.

## 10.2. Tiêu chí nghiệm thu chính

  -----------------------------------------------------------------------
  Mã                      Tiêu chí                Kết quả mong đợi
  ----------------------- ----------------------- -----------------------
  AC-01                   Đăng ký tài khoản với   Tạo tài khoản và lưu
                          email hợp lệ            mật khẩu dạng BCrypt

  AC-02                   Đăng ký email trùng     Hệ thống từ chối và
                                                  thông báo phù hợp

  AC-03                   Người dùng truy cập dữ  Backend từ chối truy
                          liệu người khác         cập

  AC-04                   Tạo, sửa, xóa môn học   Dữ liệu thay đổi đúng; xóa yêu cầu xác nhận, ẩn Subject và giữ lịch sử Attempt

  AC-05                   Upload PDF/TXT hợp lệ   File được lưu và nội
                                                  dung được trích xuất

  AC-06                   Upload file sai định    Hệ thống từ chối
                          dạng/quá dung lượng     

  AC-07                   Sinh đề với nội dung    Không gọi AI và hiển
                          dưới 150 ký tự          thị lỗi

  AC-08                   Sinh đề với cấu hình    AI trả câu hỏi theo
                          hợp lệ                  schema

  AC-09                   AI trả JSON không hợp   Backend retry tối đa
                          lệ                      một lần, không lưu dữ
                                                  liệu lỗi

  AC-10                   Xem trước và hủy bộ đề  Không có bộ đề mới
                                                  trong Database

  AC-11                   Xác nhận lưu bộ đề      Bộ đề và câu hỏi được
                                                  lưu đầy đủ

  AC-12                   Bắt đầu thi             Backend tạo Attempt và
                                                  deadline

  AC-13                   API làm bài             Không chứa đáp án đúng
                                                  hoặc giải thích

  AC-14                   Tải lại trang khi đang  Khôi phục được đáp án
                          thi                     đã đồng bộ

  AC-15                   Nộp bài                 Backend chấm đúng và
                                                  chỉ chấm một lần

  AC-16                   Hết thời gian           Backend tự kết thúc và
                                                  chấm theo đáp án đã lưu

  AC-17                   Xem lịch sử thi         Hiển thị đúng lượt thi
                                                  của người dùng

  AC-18                   Xem Dashboard           Số liệu khớp với dữ
                                                  liệu Attempt

  AC-19                   Xuất PDF                Nội dung tiếng Việt
                                                  hiển thị đúng ở chế độ
                                                  được chọn
  -----------------------------------------------------------------------

## 10.3. Kế hoạch triển khai đề xuất

1.  Khởi tạo Backend, Frontend, Database và cấu hình môi trường.
2.  Xây dựng Authentication và kiểm tra quyền sở hữu dữ liệu.
3.  Hoàn thiện Subject Management và Document Management.
4.  Tích hợp Gemini API và quy trình sinh đề -- kiểm tra -- xem trước --
    lưu.
5.  Xây dựng Quiz Management.
6.  Xây dựng Attempt, lưu đáp án, deadline và chấm điểm.
7.  Xây dựng lịch sử, xem lại và Dashboard.
8.  Hoàn thiện PDF Export, kiểm thử và tài liệu hướng dẫn.

------------------------------------------------------------------------

## Quyết định triển khai được chốt trong phiên bản 1.2

- Giao diện dùng Ant Design; state dùng React Context/useState ở giai đoạn đầu.
- JWT lưu trong cookie HttpOnly; request thay đổi dữ liệu có CSRF token.
- AI preview lưu PostgreSQL, gắn owner, có hạn dùng và trạng thái sử dụng.
- Subject/Quiz soft delete; giữ Attempt, answers và snapshot. Xóa Document dọn metadata/file nhưng giữ source reference trong Quiz.
- Review Attempt lưu snapshot độc lập từ câu sai của Attempt nguồn, có `source_attempt_id`.
- File upload local nằm trong `storage/uploads/` khi development, cấu hình qua `UPLOAD_DIR`, không public.
- Xuất PDF dùng Apache PDFBox 3.x và font TrueType hỗ trợ tiếng Việt.
# 11. PHỤ LỤC: JSON SCHEMA VÀ SYSTEM PROMPT

## 11.1. Cấu trúc JSON đầu ra

``` json
{
  "questions": [
    {
      "question_text": "TCP hoạt động ở tầng nào của mô hình OSI?",
      "options": {
        "A": "HTTP",
        "B": "TCP",
        "C": "IP",
        "D": "ARP"
      },
      "correct_answer": "B",
      "explanation": "TCP hoạt động ở tầng Transport. Các lựa chọn còn lại thuộc những tầng khác.",
      "source_reference": "Phần 2.3 - Mô hình OSI"
    }
  ]
}
```

## 11.2. Quy tắc kiểm tra JSON

Backend phải xác minh:

1.  Có trường `questions` và đây là mảng.
2.  Mỗi phần tử có `question_text`, `options`, `correct_answer`,
    `explanation`.
3.  `question_text` và `explanation` không rỗng.
4.  `options` có chính xác bốn khóa A, B, C, D và giá trị không rỗng.
5.  `correct_answer` chỉ nhận A/B/C/D.
6.  `source_reference` có thể rỗng nếu AI không xác định được vị trí cụ
    thể; không được tự tạo số trang hoặc tiêu đề không có căn cứ.
7.  Số lượng câu phù hợp với cấu hình hoặc được hệ thống thông báo để
    người dùng xác nhận.
8.  Không lưu kết quả chưa qua kiểm tra.

## 11.3. System Prompt mẫu

``` text
Bạn là một giảng viên đại học có kinh nghiệm biên soạn câu hỏi trắc nghiệm.

NHIỆM VỤ:
Tạo {number_of_questions} câu hỏi trắc nghiệm dựa trên nội dung tài liệu được cung cấp.

THÔNG TIN CẤU HÌNH:
- Số câu mong muốn: {number_of_questions}
- Độ khó: {difficulty}
- Ngôn ngữ: Tiếng Việt

NGUYÊN TẮC:
1. Chỉ sử dụng thông tin có căn cứ trong tài liệu được cung cấp.
2. Không tự bổ sung kiến thức bên ngoài và không suy diễn khi tài liệu không đủ thông tin.
3. Mỗi câu hỏi chỉ có một đáp án đúng duy nhất.
4. Mỗi câu có chính xác bốn lựa chọn A, B, C, D.
5. Các phương án nhiễu phải hợp lý, không quá dễ đoán.
6. Giải thích cần nêu lý do đáp án đúng dựa trên tài liệu.
7. Nếu có thể xác định, cung cấp source_reference là tiêu đề mục hoặc phần nội dung liên quan trong tài liệu. Không tự bịa số trang.
8. Không tạo câu hỏi trùng lặp về nội dung.
9. Nếu tài liệu không đủ thông tin để tạo đủ số câu, chỉ tạo số câu có thể xác minh. Không bịa nội dung để đạt số lượng yêu cầu.
10. Nếu tài liệu không có đủ thông tin để tạo câu hỏi hợp lệ, trả về mảng questions rỗng.

ĐỊNH DẠNG:
- Chỉ trả về JSON hợp lệ theo schema đã quy định.
- Không thêm Markdown, không thêm lời dẫn hoặc văn bản bên ngoài JSON.
- Không được bỏ thiếu trường bắt buộc.
```

## 11.4. Lưu ý về giới hạn của AI

-   Kết quả AI chỉ là nội dung hỗ trợ học tập, không được mặc định là
    đáp án chính xác tuyệt đối.
-   Người dùng cần có khả năng xem và chỉnh sửa câu hỏi trước khi lưu.
-   Kiểm tra JSON Schema chỉ đảm bảo cấu trúc; không thay thế việc xác
    minh tính đúng đắn kiến thức.
-   Tài liệu đầu vào có thể chứa nội dung không đáng tin cậy. Backend
    cần phân tách rõ chỉ dẫn hệ thống và nội dung tài liệu; không để văn
    bản trong tài liệu ghi đè vai trò hoặc quy tắc của System Prompt.

------------------------------------------------------------------------

**KẾT THÚC TÀI LIỆU SRS -- PHIÊN BẢN 1.1**












