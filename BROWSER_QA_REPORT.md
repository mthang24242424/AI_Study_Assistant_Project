# Báo cáo Kiểm thử Trình duyệt (Browser QA Report)

- **Ứng dụng:** AI Study Assistant (`http://localhost:8080`)
- **Tài khoản kiểm thử:** `demo@lumilearn.local`
- **Phạm vi thực hiện:** Đã chạy **11/12** nhóm chức năng và dừng tại hộp thoại xác nhận **Xóa môn học** ở bước 12 (do hết quota model ở phiên chạy đầu).

---

## 1. Những thứ còn thiếu sót / lỗi phát hiện

### 1.1. Lỗi & hành vi cần khắc phục
- **Xuất PDF (`GET /api/quizzes/{id}/export?mode=blank` và `?mode=answer`):**
  - Cả hai API đều trả về `HTTP 200` (`content-type: application/pdf`, `content-disposition: attachment`), nhưng sau khi bấm xuất PDF bản trắng thì nút **Kèm đáp án PDF** bị kẹt không tương tác được (phải reload trang mới bấm được nút còn lại; DevTools ghi nhận stream response chưa hoàn tất trong 5000ms với `transfer-encoding: chunked`).
- **Thông báo validation ở `/register` còn tiếng Anh:**
  - Khi nhập mật khẩu ngắn (`123`), form dùng tooltip HTML5 mặc định của trình duyệt bằng tiếng Anh (`"Please lengthen this text to 8 characters or more (you are currently using 3 characters)."`), chưa có thông báo lỗi tiếng Việt tùy biến.
- **Nhãn độ khó trên Dashboard (`/dashboard`) chưa Việt hóa đồng bộ:**
  - Danh sách bộ đề trên Dashboard hiển thị badge `MEDIUM`, `HARD` bằng tiếng Anh, trong khi trang `/quizzes` đã hiển thị `Trung bình`, `Khó`.
- **Định dạng số & bước chia trục Y biểu đồ Dashboard (`/dashboard`):**
  - Trục Y biểu đồ *Hoạt động học tập* hiển thị `0 giờ`, `0,4 giờ`, `0,7 giờ`, `1,1 giờ`, `1,4 giờ` (dùng dấu phẩy và bước chia làm tròn lẻ), trong khi chỉ số tổng phía trên dùng dấu chấm (`0.0 giờ học`).
- **Gọi API trước khi xác thực xong (`401 Unauthorized` trên console):**
  - Khi truy cập `/dashboard` ở trạng thái chưa đăng nhập, trước khi chuyển hướng về `/login`, client vẫn gửi các request `GET /api/analytics/overview`, `GET /api/subjects`, `GET /api/attempts?page=0&size=100` dẫn đến loạt lỗi `401` trong console.
- **Thiếu `favicon.ico` & cảnh báo accessibility form:**
  - Console báo `404` cho `GET /favicon.ico`.
  - Chrome DevTools ghi nhận cảnh báo một số trường form chưa có thuộc tính `id` hoặc `name`.
- **Dữ liệu test tạm chưa được dọn sạch:**
  - Do dừng ở bước 12 trước khi bấm xác nhận xóa, môn tạm `Môn Kiểm Thử Browser (Đã sửa)` và bộ đề `Đề Kiểm Thử AI Trình Duyệt` có thể vẫn còn trong cơ sở dữ liệu.

---

## 2. Những thứ đã PASS

1. **Đăng nhập & Duy trì phiên (`/login`, `/dashboard`):**
   - Truy cập `/` khi chưa đăng nhập chuyển hướng về `/login` với giao diện tiếng Việt.
   - Nhập sai mật khẩu hiển thị thông báo tiếng Việt: *"Chưa đăng nhập hoặc thông tin xác thực không hợp lệ"*.
   - Đăng nhập bằng `demo@lumilearn.local` / `Demo1234!` chuyển vào `/dashboard`, reload (`F5`) vẫn giữ phiên đăng nhập.
2. **Tìm kiếm trên Header & Chuông thông báo (`/dashboard`):**
   - Nhập từ khóa `JavaScript` và nhấn `Enter` điều hướng sang `/subjects?search=JavaScript` và lọc đúng môn học.
   - Chuông thông báo mở được popover hiển thị trạng thái *"Không có bài thi nào đang làm dở."*
3. **Quản lý Môn học (`/subjects`, `/subjects/:id`):**
   - Tạo mới môn `Môn Kiểm Thử Browser`, tìm kiếm môn học, cập nhật tên thành `Môn Kiểm Thử Browser (Đã sửa)` + mô tả, reload trang vẫn giữ dữ liệu.
   - Mở trang chi tiết môn `/subjects/:id` hiển thị đúng phần tài liệu (`PDF`/`TXT`, tối đa `10 MB`) và bộ đề của môn.
4. **Danh sách & Xem Tài liệu (`/documents`):**
   - Lọc tài liệu theo môn học (`Hóa học 9`), mở dialog xem nội dung trích xuất.
   - Hộp thoại *Tải tài liệu học tập* hiển thị đúng định dạng `PDF` hoặc `TXT UTF-8`, giới hạn tối đa `10 MB` (không còn `.docx` hay `50 MB`).
5. **Sinh đề bằng AI (`/quiz-generator`):**
   - Kiểm tra văn bản ngắn (< 150 ký tự) báo lỗi đúng: *"Văn bản nguồn phải có từ 150 đến 15.000 ký tự sau khi chuẩn hóa."*
   - Nhập đoạn văn bản > 200 ký tự sinh đề AI thành công, mở màn hình *Xem trước bộ đề*, sửa nội dung Câu 1 và lưu thành công bộ đề `Đề Kiểm Thử AI Trình Duyệt` (5 câu).
6. **Thư viện Bộ đề & CRUD Chi tiết Bộ đề (`/quizzes`, `/quizzes/:id`):**
   - Lọc bộ đề theo môn học hoạt động; có sẵn nút **Sao chép đề** và checkbox **Trộn thứ tự câu hỏi**.
   - Trên bộ đề tạm/bản sao: sao chép đề (`POST .../duplicate` → `201`), sửa metadata (`PUT .../quizzes/{id}` → `200`), sửa câu hỏi (`PUT .../questions/{id}` → `200`), xóa 1 câu hỏi (`DELETE .../questions/{id}` → `204`), và xóa mềm bộ đề bản sao hoạt động đúng.
7. **Làm bài thi & Xem kết quả (`/exam/:attemptId`, `/attempts/:id/result`):**
   - Bật **Trộn thứ tự câu hỏi** và bắt đầu lượt thi; đồng hồ đếm ngược 60 giây/câu hoạt động (`04:57` cho 5 câu), tự động đồng bộ đáp án, hộp thoại xác nhận nộp bài rõ ràng.
   - Trang kết quả hiển thị điểm số (`2.00 / 10`), trạng thái ĐÚNG/SAI từng câu và phần giải thích.
8. **Ôn tập câu sai (`WRONG_ANSWER_REVIEW`) & Auto-Timeout:**
   - Bấm **Ôn tập câu sai** từ trang kết quả tạo lượt ôn gồm đúng 4 câu sai (`POST .../review-wrong-answers` → `200`).
   - Khi hết giờ làm bài, hệ thống tự động chốt `TIMEOUT` (*"Đã hết giờ làm bài"*) và chấm điểm chính xác (`10.00 / 10`, `4 / 4`).
9. **Lịch sử làm bài (`/attempts`):**
   - Hiển thị đầy đủ lượt `Thường` và `Ôn câu sai`, lọc theo loại `Ôn câu sai`, nút `Đặt lại` và phân trang (`Trang 1 / 5` → `2 / 5`) hoạt động bình thường.
10. **Thống kê (`/analytics`):**
    - Hiển thị đầy đủ thẻ KPI, bảng *Câu hỏi thường sai*, và bộ lọc biểu đồ tiến độ theo loại lượt (`Ôn câu sai`).
11. **Cài đặt (`/settings`):**
    - Thay đổi mục tiêu học mỗi tuần (`10` → `15 giờ / tuần`) và checkbox thông báo, reload trang xác nhận vẫn được lưu; đã khôi phục lại về `10 giờ / tuần`.

---

## 3. Những thứ chưa kiểm tra

1. **Upload file thật từ máy (`/documents`, `/subjects/:id`, `/quiz-generator`):**
   - Mới kiểm tra giao diện, nhãn và bộ lọc của dialog tải tài liệu; chưa đính kèm và upload thực tế một file `.pdf` hoặc `.txt` từ máy lên server.
2. **Chặn xóa câu hỏi cuối cùng (`/quizzes/:id`):**
   - Đã test xóa 1 câu trong bộ đề 5 câu (còn 4 câu), chưa test kịch bản xóa đến câu cuối cùng để xác nhận UI/backend chặn không cho xóa.
3. **Khôi phục trạng thái thi giữa chừng khi `F5` (`/exam/:attemptId`):**
   - Đã thấy đáp án đồng bộ tự động trong phiên thi, chưa thực hiện reload `F5` giữa lúc đang làm bài thi thường để kiểm tra khôi phục câu đã chọn.
4. **Xác nhận xóa mềm môn tạm (Bước 12):**
   - Mới mở tới hộp thoại *"Xóa môn học này?"* cho `Môn Kiểm Thử Browser (Đã sửa)`, chưa bấm nút xác nhận **Xóa môn học**.
5. **Trang lỗi 404 (`/khong-ton-tai`):**
   - Chưa truy cập URL không tồn tại để kiểm tra giao diện trang 404 tiếng Việt.
6. **Đăng xuất & Bảo vệ route sau khi đăng xuất:**
   - Chưa bấm nút **Đăng xuất** để kiểm tra chuyển hướng về `/login` và chặn truy cập lại `/dashboard`.
