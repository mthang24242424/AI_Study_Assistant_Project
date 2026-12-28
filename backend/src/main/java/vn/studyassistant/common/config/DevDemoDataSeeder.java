package vn.studyassistant.common.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Creates an isolated demo account and sample study data for local development only. */
@Component
@Profile("dev")
public class DevDemoDataSeeder implements ApplicationRunner {
	public static final String DEMO_EMAIL = "demo@lumilearn.local";
	public static final String DEMO_PASSWORD = "Demo1234!";
	private static final UUID DEMO_USER_ID = id("10000000-0000-4000-8000-000000000001");
	private static final List<DemoSubject> SUBJECTS = List.of(
			new DemoSubject(id("20000000-0000-4000-8000-000000000001"), "JavaScript Essentials", "Nền tảng JavaScript, DOM và các mẫu lập trình hiện đại."),
			new DemoSubject(id("20000000-0000-4000-8000-000000000002"), "Data Structures & Algorithms", "Cấu trúc dữ liệu, thuật toán và kỹ thuật giải quyết bài toán."),
			new DemoSubject(id("20000000-0000-4000-8000-000000000003"), "Intro to Python", "Cú pháp Python, hàm, cấu trúc điều khiển và xử lý dữ liệu."),
			new DemoSubject(id("20000000-0000-4000-8000-000000000004"), "Database Systems", "SQL, chuẩn hóa, khóa và giao dịch cơ sở dữ liệu."));
	private static final List<DemoQuiz> QUIZZES = createQuizzes();
	private static final List<DemoDocument> DOCUMENTS = List.of(
			new DemoDocument("JavaScript Fundamentals.txt", "JavaScript dùng let và const để khai báo biến theo phạm vi khối. Hàm mảng filter tạo mảng mới gồm các phần tử thỏa điều kiện. Promise biểu diễn kết quả bất đồng bộ. Khi xử lý giao diện, có thể đăng ký sự kiện click và cập nhật DOM an toàn sau khi dữ liệu đã được kiểm tra."),
			new DemoDocument("Sorting Algorithms.txt", "Quick sort chia mảng theo pivot. Merge sort chia đôi rồi trộn các dãy đã sắp xếp. Độ phức tạp trung bình của quick sort là O(n log n). Việc chọn thuật toán cần xét kích thước đầu vào, bộ nhớ phụ và trường hợp dữ liệu đã gần có thứ tự."),
			new DemoDocument("Python Quick Reference.txt", "Python dùng indentation để xác định khối lệnh. List comprehension tạo danh sách từ iterable. Dictionary lưu cặp khóa và giá trị. Hàm nên nhận tham số rõ ràng, trả kết quả nhất quán và có thể dùng with để quản lý tài nguyên như tệp một cách an toàn."),
			new DemoDocument("SQL and Transactions.txt", "SELECT truy vấn dữ liệu. JOIN kết hợp hàng theo điều kiện. ACID gồm atomicity, consistency, isolation và durability. Khóa chính định danh duy nhất mỗi hàng, còn khóa ngoại duy trì liên kết hợp lệ giữa các bảng trong các thao tác cập nhật."));

	private final JdbcTemplate jdbcTemplate;
	private final PasswordEncoder passwordEncoder;
	private final ObjectMapper objectMapper;

	public DevDemoDataSeeder(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder, ObjectMapper objectMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.passwordEncoder = passwordEncoder;
		this.objectMapper = objectMapper;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		UUID userId = ensureDemoUser();
		Instant now = Instant.now();
		for (int index = 0; index < SUBJECTS.size(); index++) {
			DemoSubject subject = SUBJECTS.get(index);
			insertSubject(userId, subject, now.minus(Duration.ofDays(45L - index * 7L)));
		}
		insertDocuments(userId, now);
		for (DemoQuiz quiz : QUIZZES) insertQuiz(quiz, now);
		insertAttempts(userId, now);
	}

	private UUID ensureDemoUser() {
		String passwordHash = passwordEncoder.encode(DEMO_PASSWORD);
		jdbcTemplate.update("""
				INSERT INTO users(id, email, password_hash, full_name, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?)
				ON CONFLICT (email) DO UPDATE SET password_hash = EXCLUDED.password_hash
				""", DEMO_USER_ID, DEMO_EMAIL, passwordHash, "Nguyễn Mạnh Thắng", Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
		return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, DEMO_EMAIL);
	}

	private void insertSubject(UUID userId, DemoSubject subject, Instant createdAt) {
		jdbcTemplate.update("""
				INSERT INTO subjects(id, user_id, name, description, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?)
				ON CONFLICT (id) DO NOTHING
				""", subject.id(), userId, subject.name(), subject.description(), Timestamp.from(createdAt), Timestamp.from(createdAt));
	}

	private void insertDocuments(UUID userId, Instant now) {
		int index = 0;
		for (DemoDocument document : DOCUMENTS) {
			DemoSubject subject = SUBJECTS.get(index);
			UUID documentId = stableId("document:" + document.fileName());
			String internalFileName = documentId + ".txt";
			Instant createdAt = now.minus(Duration.ofDays(10L + index * 3L));
			jdbcTemplate.update("""
					INSERT INTO study_documents(id, subject_id, user_id, title, file_name, file_type,
						file_path, file_size, extracted_content, created_at, updated_at)
					VALUES (?, ?, ?, ?, ?, 'TXT', ?, ?, ?, ?, ?)
					ON CONFLICT (id) DO NOTHING
					""", documentId, subject.id(), userId, document.fileName().replace(".txt", ""), document.fileName(),
					internalFileName, document.content().getBytes(StandardCharsets.UTF_8).length,
					document.content(), Timestamp.from(createdAt), Timestamp.from(createdAt));
			index++;
		}
	}

	private void insertQuiz(DemoQuiz quiz, Instant now) {
		Instant createdAt = now.minus(Duration.ofDays(28L + QUIZZES.indexOf(quiz) * 2L));
		jdbcTemplate.update("""
				INSERT INTO quizzes(id, subject_id, title, difficulty, question_count, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (id) DO NOTHING
				""", quiz.id(), quiz.subjectId(), quiz.title(), quiz.difficulty(), quiz.questions().size(),
				Timestamp.from(createdAt), Timestamp.from(createdAt));
		for (int questionIndex = 0; questionIndex < quiz.questions().size(); questionIndex++) {
			DemoQuestion question = quiz.questions().get(questionIndex);
			UUID questionId = stableId("question:" + quiz.id() + ":" + questionIndex);
			jdbcTemplate.update("""
					INSERT INTO questions(id, quiz_id, content, options, correct_answer, explanation, source_reference,
						order_index, created_at, updated_at)
					VALUES (?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)
					ON CONFLICT (id) DO NOTHING
					""", questionId, quiz.id(), question.text(), toJson(question.options()), question.correctAnswer(),
					question.explanation(), question.topic(), questionIndex + 1, Timestamp.from(createdAt), Timestamp.from(createdAt));
		}
	}

	private void insertAttempts(UUID userId, Instant now) {
		for (int quizIndex = 0; quizIndex < QUIZZES.size(); quizIndex++) {
			DemoQuiz quiz = QUIZZES.get(quizIndex);
			int total = quiz.questions().size();
			int correctCount = total - (quizIndex % 3 + 1);
			int daysAgo = 2 + quizIndex * 2;
			UUID normalId = stableId("attempt:normal:" + quiz.id());
			Instant startedAt = now.minus(Duration.ofDays(daysAgo)).minus(Duration.ofMinutes(18));
			Instant completedAt = startedAt.plusSeconds(120 + quizIndex * 10L);
			insertAttempt(userId, quiz, normalId, null, "NORMAL", startedAt, completedAt, total, correctCount);
			List<DemoQuestion> wrongQuestions = new ArrayList<>();
			int questionIndex = 0;
			for (DemoQuestion question : quiz.questions()) {
				UUID questionId = stableId("question:" + quiz.id() + ":" + questionIndex);
				String selected = questionIndex < correctCount ? question.correctAnswer() : wrongOption(question.correctAnswer(), questionIndex);
				insertAttemptAnswer(normalId, questionId, question, selected, questionIndex + 1);
				if (!selected.equals(question.correctAnswer())) wrongQuestions.add(question);
				questionIndex++;
			}
			if (quizIndex % 2 == 0 && !wrongQuestions.isEmpty()) {
				UUID reviewId = stableId("attempt:review:" + quiz.id());
				Instant reviewStarted = completedAt.plusSeconds(90);
				int reviewCorrect = Math.max(0, wrongQuestions.size() - 1);
				insertAttempt(userId, quiz, reviewId, normalId, "WRONG_ANSWER_REVIEW", reviewStarted,
						reviewStarted.plusSeconds(Math.min(90, wrongQuestions.size() * 45L)), wrongQuestions.size(), reviewCorrect);
				for (int reviewIndex = 0; reviewIndex < wrongQuestions.size(); reviewIndex++) {
					DemoQuestion question = wrongQuestions.get(reviewIndex);
					String selected = reviewIndex < reviewCorrect ? question.correctAnswer() : wrongOption(question.correctAnswer(), reviewIndex + 1);
					insertAttemptAnswer(reviewId, null, question, selected, reviewIndex + 1);
				}
			}
		}
	}

	private void insertAttempt(UUID userId, DemoQuiz quiz, UUID attemptId, UUID sourceAttemptId, String type,
			Instant startedAt, Instant completedAt, int total, int correctCount) {
		int duration = (int) Duration.between(startedAt, completedAt).toSeconds();
		BigDecimal score = BigDecimal.valueOf(correctCount).multiply(BigDecimal.TEN)
				.divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
		jdbcTemplate.update("""
				INSERT INTO attempts(id, quiz_id, source_attempt_id, user_id, status, attempt_type,
					started_at, deadline_at, completed_at, score, correct_count, total_questions, duration_seconds)
				VALUES (?, ?, ?, ?, 'COMPLETED', ?, ?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (id) DO NOTHING
				""", attemptId, quiz.id(), sourceAttemptId, userId, type, Timestamp.from(startedAt),
				Timestamp.from(startedAt.plusSeconds(total * 60L)), Timestamp.from(completedAt), score, correctCount, total, duration);
	}

	private void insertAttemptAnswer(UUID attemptId, UUID questionId, DemoQuestion question, String selected, int order) {
		UUID answerId = stableId("answer:" + attemptId + ":" + order);
		jdbcTemplate.update("""
				INSERT INTO attempt_answers(id, attempt_id, question_id, question_snapshot, options_snapshot,
					correct_answer_snapshot, explanation_snapshot, selected_option, is_correct, order_index)
				VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?)
				ON CONFLICT (id) DO NOTHING
				""", answerId, attemptId, questionId, question.text(), toJson(question.options()), question.correctAnswer(),
				question.explanation(), selected, selected.equals(question.correctAnswer()), order);
	}

	private String toJson(Map<String, String> values) {
		try { return objectMapper.writeValueAsString(values); }
		catch (JsonProcessingException exception) { throw new IllegalStateException("Không thể tạo JSON dữ liệu demo", exception); }
	}

	private static String wrongOption(String correct, int offset) {
		List<String> keys = List.of("A", "B", "C", "D");
		return keys.get((keys.indexOf(correct) + offset) % keys.size());
	}

	private static UUID stableId(String value) {
		return UUID.nameUUIDFromBytes(("ai-study-assistant-demo:" + value).getBytes(StandardCharsets.UTF_8));
	}

	private static UUID id(String value) { return UUID.fromString(value); }

	private static List<DemoQuiz> createQuizzes() {
		return List.of(
				new DemoQuiz(id("30000000-0000-4000-8000-000000000001"), SUBJECTS.get(0).id(), "JavaScript: Core Concepts", "MEDIUM", List.of(
					q("Từ khóa nào khai báo biến có phạm vi khối và có thể gán lại?", "const", "let", "static", "final", "B", "let cho phép gán lại và có phạm vi khối.", "Variables"),
					q("Phương thức nào tạo mảng mới chỉ gồm phần tử thỏa điều kiện?", "map()", "filter()", "reduce()", "forEach()", "B", "filter trả về mảng mới gồm phần tử vượt qua kiểm tra.", "Array methods"),
					q("Toán tử === so sánh điều gì?", "Chỉ giá trị", "Chỉ kiểu", "Giá trị và kiểu", "Tên biến", "C", "So sánh nghiêm ngặt không ép kiểu.", "Operators"),
					q("Promise biểu diễn điều gì?", "Kết quả bất đồng bộ", "Một vòng lặp", "Một lớp CSS", "Một kiểu số", "A", "Promise đại diện trạng thái/kết quả của thao tác bất đồng bộ.", "Async JavaScript"),
					q("Phương thức nào chuyển JSON hợp lệ thành đối tượng JavaScript?", "JSON.parse()", "JSON.stringify()", "JSON.decode()", "Object.fromJSON()", "A", "JSON.parse phân tích chuỗi JSON và tạo giá trị JavaScript tương ứng.", "JSON"))),
				new DemoQuiz(id("30000000-0000-4000-8000-000000000002"), SUBJECTS.get(0).id(), "DOM, Events & Browser APIs", "EASY", List.of(
					q("API nào chọn phần tử đầu tiên khớp CSS selector?", "getElementsByName", "querySelector", "createElement", "appendChild", "B", "querySelector trả về phần tử khớp đầu tiên.", "DOM"),
					q("Sự kiện nào thường phát ra khi người dùng nhấn nút chuột?", "submit", "change", "click", "load", "C", "click phát ra khi người dùng nhấn phần tử.", "Events"),
					q("Cách nào ngăn hành vi mặc định của sự kiện?", "stopDefault()", "preventDefault()", "cancel()", "pauseEvent()", "B", "preventDefault ngăn hành vi mặc định của trình duyệt.", "Events"),
					q("localStorage lưu dữ liệu qua lần tải lại trang không?", "Có", "Không", "Chỉ trong một hàm", "Chỉ khi dùng cookie", "A", "localStorage giữ dữ liệu cho đến khi bị xóa.", "Browser storage"),
					q("Phương thức nào thêm một phần tử vào cuối mảng?", "push()", "pop()", "shift()", "slice()", "A", "push thêm một hoặc nhiều phần tử vào cuối mảng.", "Array methods"))),
				new DemoQuiz(id("30000000-0000-4000-8000-000000000003"), SUBJECTS.get(1).id(), "Sorting Algorithms", "HARD", List.of(
					q("Độ phức tạp trung bình của quick sort là gì?", "O(n)", "O(log n)", "O(n log n)", "O(n² log n)", "C", "Quick sort có độ phức tạp trung bình O(n log n).", "Complexity"),
					q("Merge sort kết hợp các phần nào?", "Các dãy con đã sắp xếp", "Các node ngẫu nhiên", "Các cây tìm kiếm", "Các stack rỗng", "A", "Merge sort trộn các dãy con đã sắp xếp.", "Merge sort"),
					q("Cấu trúc nào thường hỗ trợ priority queue?", "Queue mảng thường", "Heap", "HashSet", "Linked list chưa sắp xếp", "B", "Heap hỗ trợ lấy phần tử ưu tiên hiệu quả.", "Heap"),
					q("Binary search yêu cầu dữ liệu có tính chất gì?", "Đã được sắp xếp", "Không có phần tử trùng", "Lưu bằng hash", "Có kích thước lẻ", "A", "Binary search dựa vào thứ tự của dãy.", "Searching"),
					q("Khi quick sort chọn pivot không cân bằng liên tục, độ phức tạp xấu nhất thường là gì?", "O(log n)", "O(n)", "O(n log n)", "O(n²)", "D", "Các phân hoạch lệch có thể làm độ sâu đệ quy tăng đến n.", "Complexity"))),
				new DemoQuiz(id("30000000-0000-4000-8000-000000000004"), SUBJECTS.get(1).id(), "Data Structures Fundamentals", "MEDIUM", List.of(
					q("Cấu trúc LIFO là gì?", "Queue", "Stack", "Graph", "Heap", "B", "Stack lấy phần tử vào sau ra trước.", "Stack"),
					q("Queue thông thường tuân theo quy tắc nào?", "LIFO", "FIFO", "FILO", "LILO", "B", "Queue lấy phần tử vào trước ra trước.", "Queue"),
					q("Đỉnh không có cạnh nối vào trong đồ thị có hướng gọi là gì?", "Sink", "Source", "Leaf", "Cycle", "B", "Source vertex không có incoming edge.", "Graphs"),
					q("Hash table trung bình tìm kiếm theo khóa mất bao lâu?", "O(1)", "O(log n)", "O(n)", "O(n²)", "A", "Trường hợp trung bình hash table hỗ trợ lookup O(1).", "Hash tables"),
					q("Cấu trúc nào phù hợp để duyệt đồ thị theo chiều rộng?", "Stack", "Queue", "Heap", "Hash map", "B", "BFS dùng hàng đợi để xử lý lần lượt các đỉnh theo từng lớp.", "Graphs"))),
				new DemoQuiz(id("30000000-0000-4000-8000-000000000005"), SUBJECTS.get(2).id(), "Python Basics & Functions", "EASY", List.of(
					q("Python dùng gì để xác định một khối lệnh?", "Dấu ngoặc nhọn", "Indentation", "Dấu chấm phẩy", "Từ khóa end", "B", "Python dùng indentation để xác định khối lệnh.", "Syntax"),
					q("Kiểu dữ liệu nào lưu cặp khóa và giá trị?", "tuple", "set", "dict", "str", "C", "dict ánh xạ khóa đến giá trị.", "Collections"),
					q("Từ khóa nào trả kết quả từ hàm?", "yield", "return", "break", "pass", "B", "return kết thúc hàm và trả kết quả.", "Functions"),
					q("List comprehension tạo ra kiểu dữ liệu nào?", "list", "tuple", "dict", "generator luôn luôn", "A", "Cú pháp list comprehension tạo danh sách.", "Comprehensions"),
					q("Hàm nào trả về số phần tử của một danh sách?", "size()", "count()", "len()", "length()", "C", "len nhận một collection và trả về số phần tử của nó.", "Built-in functions"))),
				new DemoQuiz(id("30000000-0000-4000-8000-000000000006"), SUBJECTS.get(2).id(), "Python Collections & Files", "MEDIUM", List.of(
					q("tuple khác list ở điểm cơ bản nào?", "tuple không thể thay đổi", "tuple chỉ chứa số", "tuple luôn rỗng", "tuple không thể lặp", "A", "tuple là collection bất biến.", "Collections"),
					q("Chế độ 'r' mở file để làm gì?", "Ghi mới", "Đọc", "Ghi nối tiếp", "Xóa", "B", "Chế độ r mở file để đọc.", "Files"),
					q("Từ khóa nào đảm bảo file được đóng sau khối thao tác?", "using", "with", "defer", "close", "B", "with quản lý context và đóng file tự động.", "Files"),
					q("set có đặc điểm nào?", "Cho phép mọi phần tử trùng", "Chỉ lưu chuỗi", "Lưu phần tử duy nhất", "Luôn giữ thứ tự thêm", "C", "set lưu các phần tử duy nhất.", "Collections"),
					q("Ngoại lệ nào thường xuất hiện khi mở đường dẫn không tồn tại?", "KeyError", "FileNotFoundError", "IndexError", "TypeError", "B", "FileNotFoundError báo rằng tệp hoặc thư mục được yêu cầu không tồn tại.", "Files"))),
				new DemoQuiz(id("30000000-0000-4000-8000-000000000007"), SUBJECTS.get(3).id(), "SQL Fundamentals", "MEDIUM", List.of(
					q("Mệnh đề nào lọc các hàng trước khi nhóm?", "HAVING", "WHERE", "ORDER BY", "LIMIT", "B", "WHERE lọc hàng trước phép nhóm.", "Queries"),
					q("JOIN nào chỉ trả hàng khớp ở cả hai bảng?", "LEFT JOIN", "FULL JOIN", "INNER JOIN", "CROSS JOIN", "C", "INNER JOIN trả về các hàng có điều kiện khớp ở hai bảng.", "Joins"),
					q("Mệnh đề nào lọc các nhóm sau GROUP BY?", "WHERE", "HAVING", "FROM", "VALUES", "B", "HAVING lọc kết quả đã nhóm.", "Aggregation"),
					q("Khóa chính có cho phép NULL không?", "Có", "Không", "Chỉ khi dùng text", "Chỉ một lần", "B", "Primary key luôn unique và not null.", "Keys"),
					q("Mệnh đề nào sắp xếp kết quả truy vấn?", "GROUP BY", "ORDER BY", "HAVING", "WHERE", "B", "ORDER BY sắp xếp các hàng theo một hoặc nhiều biểu thức.", "Queries"))),
				new DemoQuiz(id("30000000-0000-4000-8000-000000000008"), SUBJECTS.get(3).id(), "Database Design & Transactions", "HARD", List.of(
					q("Chữ A trong ACID là viết tắt của từ nào?", "Availability", "Atomicity", "Accuracy", "Authorization", "B", "Atomicity đảm bảo transaction thành công toàn bộ hoặc rollback toàn bộ.", "Transactions"),
					q("Mục tiêu chính của chuẩn hóa dữ liệu là gì?", "Tăng trùng lặp", "Giảm dư thừa và bất thường dữ liệu", "Xóa khóa ngoại", "Thay SQL bằng JSON", "B", "Normalization giảm dư thừa và các bất thường cập nhật.", "Normalization"),
					q("Khóa ngoại đảm bảo điều gì?", "Tính toàn vẹn tham chiếu", "Mã hóa cột", "Sắp xếp mặc định", "Ẩn bảng", "A", "Foreign key giữ tham chiếu giữa các bảng hợp lệ.", "Keys"),
					q("Isolation trong ACID liên quan đến điều gì?", "Các transaction đồng thời không can thiệp sai lệch", "Mã hóa ổ đĩa", "Backup dữ liệu", "Tăng dung lượng", "A", "Isolation kiểm soát ảnh hưởng giữa các transaction đồng thời.", "Transactions"),
					q("Chỉ mục (index) chủ yếu giúp cải thiện thao tác nào?", "Tìm kiếm và truy vấn", "Mã hóa dữ liệu", "Tạo transaction", "Xóa bảng", "A", "Index tăng tốc truy xuất phù hợp nhưng có thêm chi phí lưu trữ và cập nhật.", "Indexing"))));
	}

	private static DemoQuestion q(String text, String a, String b, String c, String d, String correct, String explanation, String topic) {
		return new DemoQuestion(text, Map.of("A", a, "B", b, "C", c, "D", d), correct, explanation, topic);
	}

	private record DemoSubject(UUID id, String name, String description) { }
	private record DemoDocument(String fileName, String content) { }
	private record DemoQuiz(UUID id, UUID subjectId, String title, String difficulty, List<DemoQuestion> questions) { }
	private record DemoQuestion(String text, Map<String, String> options, String correctAnswer, String explanation, String topic) { }
}
