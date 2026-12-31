package vn.studyassistant.aigeneration.service;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.dto.ConfirmAppendQuestionsRequest;
import vn.studyassistant.aigeneration.dto.ConfirmQuizPreviewRequest;
import vn.studyassistant.aigeneration.dto.GeneratedQuestion;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.aigeneration.dto.QuizResponse;
import vn.studyassistant.quiz.dto.QuizDetailResponse;
import vn.studyassistant.quiz.service.QuizManagementService;
import vn.studyassistant.subject.repository.SubjectRepository;

@Service
public class QuizPreviewService {
	public static final int MAX_QUESTIONS_PER_PREVIEW = 60;
	public static final int MAX_TOTAL_QUESTIONS_PER_QUIZ = 300;
	private static final int PREVIEW_TTL_MINUTES = 30;
	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;
	private final AIResponseParser parser;
	private final AIResponseValidator validator;
	private final SubjectRepository subjectRepository;
	private final QuizManagementService quizManagementService;

	public QuizPreviewService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper,
			AIResponseParser parser, AIResponseValidator validator, SubjectRepository subjectRepository) {
		this(jdbcTemplate, objectMapper, parser, validator, subjectRepository, null);
	}

	@Autowired
	public QuizPreviewService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper,
			AIResponseParser parser, AIResponseValidator validator, SubjectRepository subjectRepository,
			QuizManagementService quizManagementService) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
		this.parser = parser;
		this.validator = validator;
		this.subjectRepository = subjectRepository;
		this.quizManagementService = quizManagementService;
	}

	@Transactional
	public QuizPreviewResponse create(UUID userId, UUID subjectId, String difficulty,
			List<GeneratedQuestion> questions) {
		return insertPreview(userId, subjectId, null, difficulty, questions);
	}

	@Transactional
	public QuizPreviewResponse createForQuiz(UUID userId, UUID subjectId, UUID targetQuizId, String difficulty,
			List<GeneratedQuestion> questions) {
		return insertPreview(userId, subjectId, targetQuizId, difficulty, questions);
	}

	private QuizPreviewResponse insertPreview(UUID userId, UUID subjectId, UUID targetQuizId, String difficulty,
			List<GeneratedQuestion> questions) {
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId).isEmpty())
			throw notFound();
		UUID previewId = UUID.randomUUID();
		Instant createdAt = Instant.now();
		Instant expiresAt = createdAt.plusSeconds(PREVIEW_TTL_MINUTES * 60L);
		try {
			Map<String, Object> payloadMap = new LinkedHashMap<>();
			payloadMap.put("questions", questions);
			payloadMap.put("difficulty", difficulty);
			if (targetQuizId != null) {
				payloadMap.put("targetQuizId", targetQuizId.toString());
			}
			String payload = objectMapper.writeValueAsString(payloadMap);
			jdbcTemplate.update(
					"""
								INSERT INTO ai_generation_previews(id, user_id, subject_id, validated_payload, expires_at, created_at)
								VALUES (?, ?, ?, CAST(? AS jsonb), ?, ?)
							""",
					previewId, userId, subjectId, payload, Timestamp.from(expiresAt), Timestamp.from(createdAt));
		} catch (Exception exception) {
			throw new IllegalStateException("Không thể lưu bản xem trước", exception);
		}
		return new QuizPreviewResponse(previewId, expiresAt, List.copyOf(questions));
	}

	@Transactional
	public QuizResponse confirm(UUID userId, UUID subjectId, ConfirmQuizPreviewRequest request) {
		PreviewRow preview = lockPreview(request.previewId());
		if (!preview.userId().equals(userId) || !preview.subjectId().equals(subjectId))
			throw notFound();
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId).isEmpty())
			throw notFound();
		assertUsable(preview);
		if (readTargetQuizId(preview.payload()) != null) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Bản xem trước này dùng để thêm câu vào bộ đề đã có");
		}
		List<GeneratedQuestion> original = parser.parse(preview.payload());
		validator.validate(original, MAX_QUESTIONS_PER_PREVIEW);
		List<GeneratedQuestion> edited = validator.validate(request.questions(), MAX_QUESTIONS_PER_PREVIEW);
		if (edited.size() > original.size())
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể thêm câu hỏi ngoài bản xem trước");
		Instant now = Instant.now();
		UUID quizId = UUID.randomUUID();
		jdbcTemplate.update("""
				INSERT INTO quizzes(id, subject_id, title, difficulty, question_count, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				""", quizId, subjectId, request.title().strip(), request.difficulty().name(), edited.size(),
				Timestamp.from(now), Timestamp.from(now));
		insertQuestions(quizId, edited, 0, now);
		markUsed(request.previewId(), now);
		return new QuizResponse(quizId, subjectId, request.title().strip(), request.difficulty().name(), edited.size(),
				edited, now);
	}

	@Transactional
	public QuizDetailResponse confirmAppend(UUID userId, UUID quizId, ConfirmAppendQuestionsRequest request) {
		if (quizManagementService == null) {
			throw new IllegalStateException("QuizManagementService chưa được cấu hình");
		}
		PreviewRow preview = lockPreview(request.previewId());
		if (!preview.userId().equals(userId))
			throw notFound();
		assertUsable(preview);
		String targetQuizId = readTargetQuizId(preview.payload());
		if (targetQuizId == null || !targetQuizId.equals(quizId.toString())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Bản xem trước không khớp với bộ đề đích");
		}
		LockedQuiz targetQuiz = lockOwnedActiveQuiz(userId, quizId);
		if (!preview.subjectId().equals(targetQuiz.subjectId())) {
			throw notFound();
		}
		List<GeneratedQuestion> original = parser.parse(preview.payload());
		validator.validate(original, MAX_QUESTIONS_PER_PREVIEW);
		List<GeneratedQuestion> edited = validator.validate(request.questions(), MAX_QUESTIONS_PER_PREVIEW);
		if (edited.size() > original.size()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể thêm câu hỏi ngoài bản xem trước");
		}
		if (targetQuiz.questionCount() + edited.size() > MAX_TOTAL_QUESTIONS_PER_QUIZ) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Tổng số câu hỏi của bộ đề vượt quá giới hạn " + MAX_TOTAL_QUESTIONS_PER_QUIZ + " câu");
		}
		Integer maxOrder = jdbcTemplate.queryForObject(
				"SELECT COALESCE(MAX(order_index), 0) FROM questions WHERE quiz_id = ?",
				Integer.class, quizId);
		int startOrder = maxOrder == null ? 0 : maxOrder;
		Instant now = Instant.now();
		insertQuestions(quizId, edited, startOrder, now);
		jdbcTemplate.update(
				"UPDATE quizzes SET question_count = question_count + ?, updated_at = ? WHERE id = ?",
				edited.size(), Timestamp.from(now), quizId);
		markUsed(request.previewId(), now);
		return quizManagementService.get(userId, quizId);
	}

	private PreviewRow lockPreview(UUID previewId) {
		try {
			return jdbcTemplate.queryForObject("""
					SELECT id, user_id, subject_id, validated_payload::text, expires_at, used_at
					FROM ai_generation_previews WHERE id = ? FOR UPDATE
					""", (rs, row) -> new PreviewRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
					rs.getObject(3, UUID.class), rs.getString(4), rs.getTimestamp(5).toInstant(),
					rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()), previewId);
		} catch (EmptyResultDataAccessException exception) {
			throw notFound();
		}
	}

	private LockedQuiz lockOwnedActiveQuiz(UUID userId, UUID quizId) {
		try {
			return jdbcTemplate.queryForObject("""
					SELECT q.subject_id, q.question_count
					FROM quizzes q
					JOIN subjects s ON s.id = q.subject_id
					WHERE q.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
					FOR UPDATE OF q
					""", (rs, row) -> new LockedQuiz(rs.getObject(1, UUID.class), rs.getInt(2)), quizId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bộ đề");
		}
	}

	private void assertUsable(PreviewRow preview) {
		if (preview.usedAt() != null)
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Bản xem trước đã được sử dụng");
		if (!preview.expiresAt().isAfter(Instant.now()))
			throw new ResponseStatusException(HttpStatus.GONE, "Bản xem trước đã hết hạn");
	}

	private String readTargetQuizId(String payload) {
		try {
			JsonNode node = objectMapper.readTree(payload).get("targetQuizId");
			return node != null && node.isTextual() && !node.asText().isBlank() ? node.asText() : null;
		} catch (Exception exception) {
			throw new IllegalStateException("Không thể đọc dữ liệu bản xem trước", exception);
		}
	}

	private void insertQuestions(UUID quizId, List<GeneratedQuestion> questions, int startOrder, Instant now) {
		for (int index = 0; index < questions.size(); index++) {
			GeneratedQuestion question = questions.get(index);
			try {
				String figureJson = (question.figure() == null || question.figure().isNull())
						? null
						: objectMapper.writeValueAsString(question.figure());
				jdbcTemplate.update(
						"""
								INSERT INTO questions(id, quiz_id, content, options, correct_answer, explanation, source_reference, figure_json, order_index, created_at, updated_at)
								VALUES (?, ?, ?, CAST(? AS jsonb), ?, ?, ?, CAST(? AS jsonb), ?, ?, ?)
								""",
						UUID.randomUUID(), quizId, question.questionText().strip(),
						objectMapper.writeValueAsString(question.options()), question.correctAnswer().trim(),
						question.explanation().strip(), normalizeReference(question.sourceReference()),
						figureJson, startOrder + index + 1,
						Timestamp.from(now), Timestamp.from(now));
			} catch (Exception exception) {
				throw new IllegalStateException("Không thể lưu câu hỏi đã xác nhận", exception);
			}
		}
	}

	private void markUsed(UUID previewId, Instant now) {
		int updated = jdbcTemplate.update(
				"UPDATE ai_generation_previews SET used_at = ? WHERE id = ? AND used_at IS NULL",
				Timestamp.from(now), previewId);
		if (updated != 1)
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Bản xem trước đã được sử dụng");
	}

	private String normalizeReference(String reference) {
		return reference == null || reference.isBlank() ? null : reference.strip();
	}

	private ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bản xem trước");
	}

	private record PreviewRow(UUID id, UUID userId, UUID subjectId, String payload, Instant expiresAt, Instant usedAt) {
	}

	private record LockedQuiz(UUID subjectId, int questionCount) {
	}
}
