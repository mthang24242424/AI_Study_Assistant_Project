package vn.studyassistant.quiz.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.quiz.dto.QuestionUpdateRequest;
import vn.studyassistant.quiz.dto.QuizQuestionResponse;

@Service
public class QuestionManagementService {
	private static final String[] OPTION_KEYS = {"A", "B", "C", "D"};
	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;

	public QuestionManagementService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
	}

	@Transactional
	public QuizQuestionResponse update(UUID userId, UUID questionId, QuestionUpdateRequest request) {
		validate(request);
		Question question = findOwnedActiveQuestion(userId, questionId, false);
		JsonNode effectiveFigure = request.figure() != null && !request.figure().isNull()
				? request.figure()
				: readFigure(question.figureJson());
		String figureJson = toFigureJson(effectiveFigure);
		jdbcTemplate.update("""
				UPDATE questions SET content = ?, options = ?::jsonb, correct_answer = ?,
					explanation = ?, source_reference = ?, figure_json = CAST(? AS jsonb), updated_at = ? WHERE id = ?
				""", request.questionText().strip(), toJson(request.options()), request.correctAnswer(),
				request.explanation().strip(), normalize(request.sourceReference()), figureJson, Timestamp.from(Instant.now()), questionId);
		return new QuizQuestionResponse(questionId, request.questionText().strip(), request.options(),
				request.correctAnswer(), request.explanation().strip(), normalize(request.sourceReference()),
				question.orderIndex(), effectiveFigure);
	}

	@Transactional
	public void delete(UUID userId, UUID questionId) {
		Question question = findOwnedActiveQuestion(userId, questionId, true);
		Integer count = jdbcTemplate.queryForObject("SELECT question_count FROM quizzes WHERE id = ? FOR UPDATE", Integer.class, question.quizId());
		if (count == null || count <= 1) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Không thể xóa câu hỏi cuối cùng của bộ đề");
		}
		int deleted = jdbcTemplate.update("DELETE FROM questions WHERE id = ? AND quiz_id = ?", questionId, question.quizId());
		if (deleted != 1) throw notFound();
		jdbcTemplate.update("UPDATE quizzes SET question_count = question_count - 1, updated_at = ? WHERE id = ?",
				Timestamp.from(Instant.now()), question.quizId());
		// attempt_answers.question_id is ON DELETE SET NULL; immutable snapshots remain intact.
	}

	private Question findOwnedActiveQuestion(UUID userId, UUID questionId, boolean lockQuiz) {
		String lock = lockQuiz ? " FOR UPDATE OF qz" : "";
		try {
			return jdbcTemplate.queryForObject("""
					SELECT qu.quiz_id, qu.order_index, qu.figure_json::text AS figure_json
					FROM questions qu JOIN quizzes qz ON qz.id = qu.quiz_id
					JOIN subjects s ON s.id = qz.subject_id
					WHERE qu.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND qz.deleted_at IS NULL
					""" + lock, (rs, row) -> new Question(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3)), questionId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw notFound();
		}
	}

	private void validate(QuestionUpdateRequest request) {
		if (request.options().size() != OPTION_KEYS.length || !request.options().keySet().containsAll(java.util.List.of(OPTION_KEYS))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cần cung cấp đúng 4 lựa chọn A, B, C và D");
		}
		for (String key : OPTION_KEYS) {
			if (request.options().get(key) == null || request.options().get(key).isBlank()) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Các lựa chọn A, B, C và D không được để trống");
			}
		}
		if (!java.util.List.of(OPTION_KEYS).contains(request.correctAnswer())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đáp án đúng phải là A, B, C hoặc D");
		}
	}

	private String toJson(Map<String, String> options) {
		try {
			return objectMapper.writeValueAsString(options);
		} catch (JsonProcessingException exception) {
			throw new IllegalArgumentException("Không thể lưu lựa chọn câu hỏi", exception);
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

	private String toFigureJson(JsonNode figure) {
		if (figure == null || figure.isNull()) {
			return null;
		}
		try {
			return objectMapper.writeValueAsString(figure);
		} catch (JsonProcessingException exception) {
			throw new IllegalArgumentException("Không thể lưu hình minh họa câu hỏi", exception);
		}
	}

	private String normalize(String value) { return value == null || value.isBlank() ? null : value.strip(); }
	private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy câu hỏi"); }
	private record Question(UUID quizId, int orderIndex, String figureJson) { }
}
