
package vn.studyassistant.aigeneration.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;

/**
 * Independent verifier that uses Gemini Code Execution (Python/SymPy/math) to
 * check math/calculation multiple-choice questions and drop provably wrong or
 * incomplete items.
 */
@Component
public class MathQuestionVerifier {
	private static final Logger logger = LoggerFactory.getLogger(MathQuestionVerifier.class);
	private static final int MAX_CHUNK_SIZE = 3;
	private static final ExecutorService VERIFIER_EXECUTOR = Executors.newFixedThreadPool(3, runnable -> {
		Thread thread = new Thread(runnable, "math-verifier");
		thread.setDaemon(true);
		return thread;
	});
	private static final Pattern NUMERIC_OR_FORMULA_PATTERN = Pattern.compile(
			"(\\$[^$]+\\$|\\\\(?:frac|dfrac|sqrt|int|lim|sin|cos|tan|log|ln|overrightarrow|mathbb)|=|\\d+[.,]?\\d*\\s*(?:cm|m|kg|mol|lit|lít|°|%|rad))");
	private static final Pattern MATH_KEYWORD_PATTERN = Pattern.compile(
			"(?iuU)\\b(tích phân|đạo hàm|nguyên hàm|cực trị|tiệm cận|hàm số|phương trình|bất phương trình|vectơ|mặt phẳng|mặt cầu|khoảng cách|thể tích|diện tích|xác suất|tổ hợp|chỉnh hợp|cấp số|khối chóp|lăng trụ|góc giữa|gtln|gtnn)\\b");

	private static final String VERIFIER_SYSTEM_PROMPT = """
			Bạn là giám khảo kiểm định đề thi Toán/Khoa học.
			Nhiệm vụ: Với mỗi câu hỏi trắc nghiệm trong danh sách JSON, HÃY viết và chạy mã Python (sympy, math, fractions) để:
			1. Kiểm tra đề bài có ĐẦY ĐỦ dữ kiện, khép kín và KHÔNG mâu thuẫn giả thiết (nếu đề nói điểm A thuộc mặt cầu/mặt phẳng/đường thẳng/đồ thị thì BẮT BUỘC thay tọa độ A vào phương trình kiểm tra xem có thật sự thỏa mãn không).
			2. Tự giải độc lập đề bài (không tin tưởng đáp án đưa sẵn).
			3. Đối chiếu kết quả tính được với `options[correct_answer]`.

			Đánh dấu `INVALID` nếu:
			- Đề bài thiếu dữ kiện, thiếu tham số, hoặc mâu thuẫn.
			- Giả thiết đề bài mâu thuẫn/sai (ví dụ điểm nói thuộc mặt cầu nhưng thay tọa độ vào không thỏa mãn).
			- Bài toán có từ 2 nghiệm/điểm thỏa mãn dẫn đến nhiều giá trị kết quả khác nhau mà đề bài KHÔNG nêu điều kiện lọc để đáp số là duy nhất.
			- Kết quả tính đúng KHÔNG khớp `options[correct_answer]` (hoặc không có trong 4 đáp án).
			- Có nhiều hơn 1 đáp án đúng hoặc có 2 phương án bất kỳ trong A, B, C, D bằng nhau về mặt toán học (ví dụ `2*sqrt(35)/3 == sqrt(140)/3`).
			Đánh dấu `FIXED` (thay vì `INVALID`) nếu đề bài HOÀN TOÀN hợp lệ, chỉ có đúng 1 phương án đúng nằm trong A/B/C/D, nhưng trường `correct_answer` bị đánh dấu nhầm sang chữ cái khác (trả kèm `correct_answer` đúng).
			Đánh dấu `VALID` nếu đề đầy đủ và `options[correct_answer]` chính xác.
			TỐI ƯU TỐC ĐỘ:
			- Viết MỘT khối mã Python DUY NHẤT (chạy 1 lần) để kiểm tra nhanh tất cả câu trong danh sách; ưu tiên tính toán nhanh (`math`, `fractions`, tính số trực tiếp hoặc `sympy` gọn nhẹ), tránh vòng lặp symbolic nặng.
			- KHÔNG viết lại đề bài hay lời giải dài dòng.

			Ở CUỐI phản hồi, chỉ trả về một khối JSON duy nhất theo mẫu (câu `VALID` không cần trường `reason`):
			{"results":[{"index":0,"status":"VALID"},{"index":1,"status":"FIXED","correct_answer":"C","reason":"Kết quả đúng là C"},{"index":2,"status":"INVALID","reason":"ngắn gọn"}]}
			""";

	private final GeminiClient geminiClient;
	private final ObjectMapper objectMapper;
	private final boolean enabled;

	@Autowired
	public MathQuestionVerifier(
			GeminiClient geminiClient,
			ObjectMapper objectMapper,
			@Value("${app.gemini.verifier-enabled:true}") boolean enabled) {
		this.geminiClient = geminiClient;
		this.objectMapper = objectMapper;
		this.enabled = enabled;
	}

	public interface VerificationProgressCallback {
		VerificationProgressCallback NOOP = new VerificationProgressCallback() {
		};

		default void onStart(int candidateCount, int totalChunks) {
		}

		default void onChunkCompleted(int completedChunks, int totalChunks, int fixedInChunk, int rejectedInChunk) {
		}

		default void onFinished(int candidateCount, int totalFixed, int totalRejected) {
		}
	}

	public List<GeneratedQuestion> verifyAndFilter(List<GeneratedQuestion> questions) {
		return verifyAndFilter(questions, VerificationProgressCallback.NOOP);
	}

	public List<GeneratedQuestion> verifyAndFilter(
			List<GeneratedQuestion> questions,
			VerificationProgressCallback callback) {
		VerificationProgressCallback listener = callback == null ? VerificationProgressCallback.NOOP : callback;
		if (!enabled || !geminiClient.isConfigured() || questions == null || questions.isEmpty()) {
			return questions;
		}
		List<Integer> candidateIndices = new ArrayList<>();
		for (int i = 0; i < questions.size(); i++) {
			if (needsMathVerification(questions.get(i))) {
				candidateIndices.add(i);
			}
		}
		if (candidateIndices.isEmpty()) {
			return questions;
		}

		List<ChunkTask> tasks = new ArrayList<>();
		for (int start = 0; start < candidateIndices.size(); start += MAX_CHUNK_SIZE) {
			List<Integer> chunk = List.copyOf(candidateIndices.subList(start,
					Math.min(candidateIndices.size(), start + MAX_CHUNK_SIZE)));
			tasks.add(new ChunkTask(start, chunk));
		}

		safeCallback(() -> listener.onStart(candidateIndices.size(), tasks.size()));
		AtomicInteger completedChunks = new AtomicInteger(0);
		int totalChunks = tasks.size();

		Set<Integer> invalidIndices = new HashSet<>();
		Map<Integer, String> fixedAnswers = new LinkedHashMap<>();
		if (tasks.size() == 1) {
			ChunkVerdict verdict = verifyChunk(questions, tasks.getFirst().indices(), tasks.getFirst().start());
			invalidIndices.addAll(verdict.invalidIndices());
			fixedAnswers.putAll(verdict.fixedAnswers());
			int done = completedChunks.incrementAndGet();
			safeCallback(() -> listener.onChunkCompleted(
					done, totalChunks, verdict.fixedAnswers().size(), verdict.invalidIndices().size()));
		} else {
			List<CompletableFuture<ChunkVerdict>> futures = new ArrayList<>(tasks.size());
			for (ChunkTask task : tasks) {
				futures.add(CompletableFuture.supplyAsync(() -> {
					ChunkVerdict verdict = verifyChunk(questions, task.indices(), task.start());
					int done = completedChunks.incrementAndGet();
					safeCallback(() -> listener.onChunkCompleted(
							done, totalChunks, verdict.fixedAnswers().size(), verdict.invalidIndices().size()));
					return verdict;
				}, VERIFIER_EXECUTOR));
			}
			for (CompletableFuture<ChunkVerdict> future : futures) {
				ChunkVerdict verdict = future.join();
				invalidIndices.addAll(verdict.invalidIndices());
				fixedAnswers.putAll(verdict.fixedAnswers());
			}
		}

		if (invalidIndices.isEmpty() && fixedAnswers.isEmpty()) {
			safeCallback(() -> listener.onFinished(candidateIndices.size(), 0, 0));
			return questions;
		}
		List<GeneratedQuestion> verified = new ArrayList<>(questions.size());
		int fixedCount = 0;
		for (int i = 0; i < questions.size(); i++) {
			if (invalidIndices.contains(i)) {
				continue;
			}
			GeneratedQuestion q = questions.get(i);
			String fixedKey = fixedAnswers.get(i);
			if (fixedKey != null && !fixedKey.equalsIgnoreCase(q.correctAnswer())
					&& q.options() != null && q.options().containsKey(fixedKey)) {
				logger.info("MathQuestionVerifier auto-fixed question index {}: {} -> {}",
						i, q.correctAnswer(), fixedKey);
				q = new GeneratedQuestion(
						q.questionText(),
						q.options(),
						fixedKey,
						q.explanation(),
						q.sourceReference(),
						q.figure());
				fixedCount++;
			}
			verified.add(q);
		}
		final int finalFixed = fixedCount;
		final int finalRejected = invalidIndices.size();
		safeCallback(() -> listener.onFinished(candidateIndices.size(), finalFixed, finalRejected));
		return List.copyOf(verified);
	}

	private static void safeCallback(Runnable action) {
		try {
			action.run();
		} catch (Exception ignored) {
			// Progress reporting must never interrupt verification.
		}
	}

	private record ChunkTask(int start, List<Integer> indices) {
	}

	private record ChunkVerdict(Set<Integer> invalidIndices, Map<Integer, String> fixedAnswers) {
		static ChunkVerdict empty() {
			return new ChunkVerdict(Set.of(), Map.of());
		}
	}

	private ChunkVerdict verifyChunk(List<GeneratedQuestion> questions, List<Integer> chunk, int start) {
		try {
			List<Map<String, Object>> payload = new ArrayList<>(chunk.size());
			for (Integer idx : chunk) {
				GeneratedQuestion q = questions.get(idx);
				Map<String, Object> item = new LinkedHashMap<>();
				item.put("index", idx);
				item.put("question_text", q.questionText());
				item.put("options", q.options());
				item.put("correct_answer", q.correctAnswer());
				if (q.figure() != null && !q.figure().isNull()) {
					item.put("figure", q.figure());
				}
				payload.add(item);
			}
			String userContent = "Kiểm định các câu hỏi sau bằng Python:\n"
					+ objectMapper.writeValueAsString(payload);
			long startedNanos = System.nanoTime();
			logger.info("MathQuestionVerifier checking chunk start={} (size={}, promptChars={})",
					start, chunk.size(), userContent.length());
			String raw = geminiClient.generateWithCodeExecution(VERIFIER_SYSTEM_PROMPT, userContent);
			ChunkVerdict verdict = parseVerdicts(raw);
			long elapsedMs = java.time.Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
			logger.info("MathQuestionVerifier finished chunk start={} in {}ms (fixed={}, rejected={}/{})",
					start, elapsedMs, verdict.fixedAnswers().size(), verdict.invalidIndices().size(), chunk.size());
			return verdict;
		} catch (Exception exception) {
			logger.warn("MathQuestionVerifier failed on chunk starting at {} (failing open): {}",
					start, exception.getMessage());
			return ChunkVerdict.empty();
		}
	}

	static boolean needsMathVerification(GeneratedQuestion question) {
		if (question == null || question.questionText() == null) {
			return false;
		}
		String text = question.questionText();
		if (NUMERIC_OR_FORMULA_PATTERN.matcher(text).find() || MATH_KEYWORD_PATTERN.matcher(text).find()) {
			return true;
		}
		if (question.options() != null) {
			for (String opt : question.options().values()) {
				if (opt != null && NUMERIC_OR_FORMULA_PATTERN.matcher(opt).find()) {
					return true;
				}
			}
		}
		return false;
	}

	private ChunkVerdict parseVerdicts(String raw) {
		Set<Integer> invalid = new HashSet<>();
		Map<Integer, String> fixed = new LinkedHashMap<>();
		if (raw == null || raw.isBlank()) {
			return ChunkVerdict.empty();
		}
		int lastBrace = raw.lastIndexOf('}');
		int keyPos = raw.lastIndexOf("\"results\"");
		if (keyPos < 0 || lastBrace < keyPos) {
			return ChunkVerdict.empty();
		}
		int startBrace = raw.lastIndexOf('{', keyPos);
		if (startBrace < 0) {
			return ChunkVerdict.empty();
		}
		try {
			JsonNode root = objectMapper.readTree(raw.substring(startBrace, lastBrace + 1));
			JsonNode results = root.path("results");
			if (!results.isArray()) {
				return ChunkVerdict.empty();
			}
			for (JsonNode item : results) {
				if (!item.has("index") || !item.get("index").isInt()) {
					continue;
				}
				int idx = item.get("index").asInt();
				String status = item.path("status").asText("").trim();
				if ("INVALID".equalsIgnoreCase(status)) {
					String reason = item.path("reason").asText("");
					logger.warn("MathQuestionVerifier rejected question index {}: {}", idx, reason);
					invalid.add(idx);
				} else if ("FIXED".equalsIgnoreCase(status)) {
					String corrected = item.path("correct_answer").asText("").trim().toUpperCase();
					if (Set.of("A", "B", "C", "D").contains(corrected)) {
						fixed.put(idx, corrected);
					}
				}
			}
		} catch (Exception exception) {
			logger.warn("Unable to parse verifier JSON verdict (failing open): {}", exception.getMessage());
		}
		return new ChunkVerdict(invalid, fixed);
	}
}
