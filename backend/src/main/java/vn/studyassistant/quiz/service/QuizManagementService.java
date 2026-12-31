package vn.studyassistant.quiz.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.quiz.dto.QuizDetailResponse;
import vn.studyassistant.quiz.dto.QuizPageResponse;
import vn.studyassistant.quiz.dto.QuizQuestionResponse;
import vn.studyassistant.quiz.dto.QuizSummaryResponse;
import vn.studyassistant.quiz.dto.QuizUpdateRequest;
import vn.studyassistant.subject.repository.SubjectRepository;

@Service
public class QuizManagementService {
	private static final int MAX_PAGE_SIZE = 100;
	private static final String ATTEMPT_STATS = """
			LEFT JOIN (
				SELECT quiz_id,
					COUNT(*) FILTER (WHERE attempt_type = 'NORMAL' AND status IN ('COMPLETED', 'TIMEOUT')) AS attempt_count,
					ROUND(AVG(score) FILTER (WHERE attempt_type = 'NORMAL' AND status IN ('COMPLETED', 'TIMEOUT')), 2) AS average_score
				FROM attempts
				GROUP BY quiz_id
			) stats ON stats.quiz_id = q.id
			""";

	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;
	private final SubjectRepository subjectRepository;

	public QuizManagementService(
			JdbcTemplate jdbcTemplate,
			ObjectMapper objectMapper,
			SubjectRepository subjectRepository) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
		this.subjectRepository = subjectRepository;
	}

	@Transactional(readOnly = true)
	public QuizPageResponse list(UUID userId, UUID subjectId, int page, int size) {
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thông số phân trang không hợp lệ");
		}
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId).isEmpty()) {
			throw notFound();
		}
		long total = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM quizzes q
				WHERE q.subject_id = ? AND q.deleted_at IS NULL
				""", Long.class, subjectId);
		long offset = (long) page * size;
		List<QuizSummaryResponse> quizzes = jdbcTemplate.query("""
				SELECT q.id, q.subject_id, s.name AS subject_name, q.title, q.difficulty,
					q.question_count, q.created_at, COALESCE(stats.attempt_count, 0) AS attempt_count,
					stats.average_score
				FROM quizzes q
				JOIN subjects s ON s.id = q.subject_id
				""" + ATTEMPT_STATS + """
				WHERE q.subject_id = ? AND q.deleted_at IS NULL
				ORDER BY q.created_at DESC, q.id DESC
				LIMIT ? OFFSET ?
				""", (rs, row) -> new QuizSummaryResponse(
				rs.getObject("id", UUID.class),
				rs.getObject("subject_id", UUID.class),
				rs.getString("subject_name"),
				rs.getString("title"),
				rs.getString("difficulty"),
				rs.getInt("question_count"),
				rs.getTimestamp("created_at").toInstant(),
				rs.getLong("attempt_count"),
				rs.getBigDecimal("average_score")), subjectId, size, offset);
		int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
		return new QuizPageResponse(quizzes, page, size, total, totalPages);
	}

	@Transactional(readOnly = true)
	public QuizDetailResponse get(UUID userId, UUID quizId) {
		QuizSummaryResponse summary = findOwnedActiveQuiz(userId, quizId);
		QuizMetadata metadata = findQuizMetadata(userId, quizId);
		List<QuizQuestionResponse> questions = jdbcTemplate.query("""
				SELECT id, content, options::text AS options_json, correct_answer, explanation,
					source_reference, figure_json::text AS figure_json, order_index
				FROM questions
				WHERE quiz_id = ?
				ORDER BY order_index ASC
				""", (rs, row) -> new QuizQuestionResponse(
				rs.getObject("id", UUID.class),
				rs.getString("content"),
				readOptions(rs.getString("options_json")),
				rs.getString("correct_answer").trim(),
				rs.getString("explanation"),
				rs.getString("source_reference"),
				rs.getInt("order_index"),
				readFigure(rs.getString("figure_json"))), quizId);
		return new QuizDetailResponse(
				summary.id(),
				summary.subjectId(),
				summary.subjectName(),
				summary.title(),
				summary.difficulty(),
				summary.questionCount(),
				summary.createdAt(),
				metadata.updatedAt(),
				summary.attemptCount(),
				summary.averageScore(),
				questions);
	}

	@Transactional
	public QuizDetailResponse duplicate(UUID userId, UUID quizId) {
		QuizSummaryResponse source = findOwnedActiveQuiz(userId, quizId);
		UUID duplicateId = UUID.randomUUID();
		String suffix = " (Bản sao)";
		String duplicateTitle = source.title().substring(0, Math.min(source.title().length(), 200 - suffix.length())) + suffix;
		int copiedQuestionCount = jdbcTemplate.queryForObject("SELECT count(*) FROM questions WHERE quiz_id = ?", Integer.class, quizId);
		if (copiedQuestionCount == 0) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Bộ đề không có câu hỏi để sao chép");
		}
		int inserted = jdbcTemplate.update("""
				INSERT INTO quizzes(id, subject_id, title, difficulty, question_count)
				SELECT ?, q.subject_id, ?, q.difficulty, ?
				FROM quizzes q JOIN subjects s ON s.id = q.subject_id
				WHERE q.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
				""", duplicateId, duplicateTitle, copiedQuestionCount, quizId, userId);
		if (inserted != 1) throw notFound();
		jdbcTemplate.update("""
				INSERT INTO questions(id, quiz_id, content, options, correct_answer, explanation, source_reference, figure_json, order_index)
				SELECT gen_random_uuid(), ?, content, options, correct_answer, explanation, source_reference, figure_json, order_index
				FROM questions WHERE quiz_id = ? ORDER BY order_index ASC
				""", duplicateId, quizId);
		return get(userId, duplicateId);
	}

	@Transactional
	public QuizDetailResponse update(UUID userId, UUID quizId, QuizUpdateRequest request) {
		findOwnedActiveQuiz(userId, quizId);
		int updated = jdbcTemplate.update("""
				UPDATE quizzes q
				SET title = ?, difficulty = ?, updated_at = ?
				FROM subjects s
				WHERE q.id = ? AND s.id = q.subject_id AND s.user_id = ?
					AND s.deleted_at IS NULL AND q.deleted_at IS NULL
				""", request.title().strip(), request.difficulty().name(), Timestamp.from(Instant.now()), quizId, userId);
		if (updated != 1) throw notFound();
		return get(userId, quizId);
	}

	@Transactional
	public void delete(UUID userId, UUID quizId) {
		int updated = jdbcTemplate.update("""
				UPDATE quizzes q
				SET deleted_at = ?, updated_at = ?
				FROM subjects s
				WHERE q.id = ? AND s.id = q.subject_id AND s.user_id = ?
					AND s.deleted_at IS NULL AND q.deleted_at IS NULL
				""", Timestamp.from(Instant.now()), Timestamp.from(Instant.now()), quizId, userId);
		if (updated != 1) throw notFound();
	}

	private QuizSummaryResponse findOwnedActiveQuiz(UUID userId, UUID quizId) {
		try {
			return jdbcTemplate.queryForObject("""
					SELECT q.id, q.subject_id, s.name AS subject_name, q.title, q.difficulty,
						q.question_count, q.created_at, COALESCE(stats.attempt_count, 0) AS attempt_count,
						stats.average_score
					FROM quizzes q
					JOIN subjects s ON s.id = q.subject_id
					""" + ATTEMPT_STATS + """
					WHERE q.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
					""", (rs, row) -> new QuizSummaryResponse(
					rs.getObject("id", UUID.class),
					rs.getObject("subject_id", UUID.class),
					rs.getString("subject_name"),
					rs.getString("title"),
					rs.getString("difficulty"),
					rs.getInt("question_count"),
					rs.getTimestamp("created_at").toInstant(),
					rs.getLong("attempt_count"),
					rs.getBigDecimal("average_score")), quizId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw notFound();
		}
	}

	private QuizMetadata findQuizMetadata(UUID userId, UUID quizId) {
		try {
			return jdbcTemplate.queryForObject("""
					SELECT q.updated_at
					FROM quizzes q JOIN subjects s ON s.id = q.subject_id
					WHERE q.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
					""", (rs, row) -> new QuizMetadata(rs.getTimestamp(1).toInstant()), quizId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw notFound();
		}
	}

	private Map<String, String> readOptions(String json) {
		try {
			return objectMapper.readValue(json, new TypeReference<>() { });
		} catch (Exception exception) {
			throw new IllegalStateException("Không thể đọc lựa chọn của câu hỏi", exception);
		}
	}

	private JsonNode readFigure(String figureJson) {
		if (figureJson == null || figureJson.isBlank()) {
			return null;
		}
		try {
			JsonNode node = objectMapper.readTree(figureJson);
			return node == null || node.isNull() ? null : node;
		} catch (Exception exception) {
			return null;
		}
	}

	private ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bộ đề");
	}

	private record QuizMetadata(Instant updatedAt) { }
}
