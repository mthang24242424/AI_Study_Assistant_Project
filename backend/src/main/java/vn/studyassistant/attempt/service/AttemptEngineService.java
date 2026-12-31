package vn.studyassistant.attempt.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.attempt.dto.AnswerSelection;
import vn.studyassistant.attempt.dto.AttemptQuestionResponse;
import vn.studyassistant.attempt.dto.AttemptResponse;
import vn.studyassistant.attempt.dto.AttemptHistoryItem;
import vn.studyassistant.attempt.dto.AttemptHistoryPageResponse;
import vn.studyassistant.attempt.dto.SaveAnswersRequest;
import vn.studyassistant.attempt.dto.SaveAnswersResponse;
import vn.studyassistant.attempt.dto.StartAttemptRequest;

@Service
public class AttemptEngineService {
	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;

	public AttemptEngineService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
	}

	@Transactional
	public AttemptResponse start(UUID userId, UUID quizId, StartAttemptRequest request) {
		Quiz quiz;
		try {
			quiz = jdbcTemplate.queryForObject("""
					SELECT q.id, q.question_count
					FROM quizzes q JOIN subjects s ON s.id = q.subject_id
					WHERE q.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
					""", (rs, row) -> new Quiz(rs.getObject("id", UUID.class), rs.getInt("question_count")), quizId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw notFound("Không tìm thấy bộ đề");
		}
		List<QuizQuestion> questions = jdbcTemplate.query("""
				SELECT id, content, options::text AS options_json, correct_answer, explanation, figure_json::text AS figure_json
				FROM questions WHERE quiz_id = ? ORDER BY order_index
				""", (rs, row) -> new QuizQuestion(rs.getObject("id", UUID.class), rs.getString("content"),
				readOptions(rs.getString("options_json")), rs.getString("correct_answer").trim(),
				rs.getString("explanation"), readFigure(rs.getString("figure_json"))), quiz.id());
		if (questions.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Bộ đề chưa có câu hỏi để làm bài");
		if (request.shuffleQuestions()) java.util.Collections.shuffle(questions, new java.security.SecureRandom());
		Instant startedAt = Instant.now();
		Instant deadlineAt = startedAt.plusSeconds((long) questions.size() * 60);
		UUID attemptId = UUID.randomUUID();
		jdbcTemplate.update("""
				INSERT INTO attempts(id, quiz_id, user_id, status, attempt_type, started_at, deadline_at, total_questions)
				VALUES (?, ?, ?, 'IN_PROGRESS', 'NORMAL', ?, ?, ?)
				""", attemptId, quiz.id(), userId, Timestamp.from(startedAt), Timestamp.from(deadlineAt), questions.size());
		List<AttemptQuestionResponse> responseQuestions = new ArrayList<>();
		int order = 0;
		for (QuizQuestion question : questions) {
			order++;
			UUID attemptAnswerId = UUID.randomUUID();
			jdbcTemplate.update("""
					INSERT INTO attempt_answers(id, attempt_id, question_id, question_snapshot, options_snapshot,
						correct_answer_snapshot, explanation_snapshot, figure_snapshot, order_index)
					VALUES (?, ?, ?, ?, ?::jsonb, ?, ?, CAST(? AS jsonb), ?)
					""", attemptAnswerId, attemptId, question.id(), question.content(), toJson(question.options()), question.correctAnswer(),
					question.explanation(), toFigureJson(question.figure()), order);
			responseQuestions.add(new AttemptQuestionResponse(attemptAnswerId, question.id(), question.content(), question.options(), null, null, null, order, question.figure()));
		}
		return new AttemptResponse(attemptId, "IN_PROGRESS", startedAt, deadlineAt, null, null, null,
				questions.size(), questions.size() * 60, responseQuestions);
	}

	@Transactional
	public AttemptResponse get(UUID userId, UUID attemptId) {
		Attempt attempt = findOwnedAttempt(userId, attemptId, true);
		if ("IN_PROGRESS".equals(attempt.status()) && !Instant.now().isBefore(attempt.deadlineAt())) {
			grade(attempt, "TIMEOUT", Instant.now());
			attempt = findOwnedAttempt(userId, attemptId, false);
		}
		return response(attempt);
	}

	@Transactional
	public AttemptResponse result(UUID userId, UUID attemptId) {
		Attempt attempt = findOwnedAttempt(userId, attemptId, true);
		if ("IN_PROGRESS".equals(attempt.status())) {
			Instant now = Instant.now();
			if (now.isBefore(attempt.deadlineAt())) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt thi chưa hoàn thành");
			}
			grade(attempt, "TIMEOUT", now);
			attempt = findOwnedAttempt(userId, attemptId, false);
		}
		return response(attempt);
	}

	@Transactional
	public AttemptHistoryPageResponse history(UUID userId, int page, int size, UUID subjectId, UUID quizId,
			Instant from, Instant to, String attemptType) {
		if (page < 0 || size < 1 || size > 100) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thông số phân trang không hợp lệ");
		}
		if (from != null && to != null && from.isAfter(to)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Khoảng thời gian không hợp lệ");
		}
		if (attemptType != null && !attemptType.isBlank() && !Set.of("NORMAL", "WRONG_ANSWER_REVIEW").contains(attemptType)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại lượt thi không hợp lệ");
		}
		completeExpiredAttempts(userId);
		String normalizedAttemptType = (attemptType == null || attemptType.isBlank()) ? null : attemptType;
		String filters = " AND (CAST(? AS uuid) IS NULL OR q.subject_id = ?) AND (CAST(? AS uuid) IS NULL OR a.quiz_id = ?)"
				+ " AND (CAST(? AS timestamptz) IS NULL OR a.started_at >= ?) AND (CAST(? AS timestamptz) IS NULL OR a.started_at <= ?)"
				+ " AND (CAST(? AS varchar) IS NULL OR a.attempt_type = ?)";
		Object[] filterParams = {
				subjectId == null ? null : subjectId.toString(), subjectId,
				quizId == null ? null : quizId.toString(), quizId,
				from == null ? null : Timestamp.from(from), from == null ? null : Timestamp.from(from),
				to == null ? null : Timestamp.from(to), to == null ? null : Timestamp.from(to),
				normalizedAttemptType, normalizedAttemptType};
		String fromSql = "FROM attempts a JOIN quizzes q ON q.id = a.quiz_id JOIN subjects s ON s.id = q.subject_id "
				+ "WHERE a.user_id = ?" + filters;
		Object[] params = new Object[filterParams.length + 1];
		params[0] = userId;
		System.arraycopy(filterParams, 0, params, 1, filterParams.length);
		Long total = jdbcTemplate.queryForObject("SELECT count(*) " + fromSql, Long.class, params);
		long offset = (long) page * size;
		Object[] pageParams = java.util.Arrays.copyOf(params, params.length + 2);
		pageParams[pageParams.length - 2] = size;
		pageParams[pageParams.length - 1] = offset;
		List<AttemptHistoryItem> items = jdbcTemplate.query("""
				SELECT a.id, a.quiz_id, q.title AS quiz_title, s.id AS subject_id, s.name AS subject_name,
					a.status, a.attempt_type, a.started_at, a.completed_at, a.score, a.correct_count,
					a.total_questions, a.duration_seconds
				""" + fromSql + " ORDER BY a.started_at DESC, a.id DESC LIMIT ? OFFSET ?",
				(rs, row) -> new AttemptHistoryItem(rs.getObject("id", UUID.class), rs.getObject("quiz_id", UUID.class),
					rs.getString("quiz_title"), rs.getObject("subject_id", UUID.class), rs.getString("subject_name"),
					rs.getString("status"), rs.getString("attempt_type"), rs.getTimestamp("started_at").toInstant(),
					rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant(),
					rs.getBigDecimal("score"), (Integer) rs.getObject("correct_count"), rs.getInt("total_questions"),
					(Integer) rs.getObject("duration_seconds")), pageParams);
		long count = total == null ? 0 : total;
		return new AttemptHistoryPageResponse(items, page, size, count, count == 0 ? 0 : (int) Math.ceil((double) count / size));
	}

	@Transactional(noRollbackFor = ResponseStatusException.class)
	public SaveAnswersResponse saveAnswers(UUID userId, UUID attemptId, SaveAnswersRequest request) {
		Attempt attempt = findOwnedAttempt(userId, attemptId, true);
		if (!"IN_PROGRESS".equals(attempt.status())) throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt thi đã kết thúc, không thể sửa đáp án");
		Instant now = Instant.now();
		if (!now.isBefore(attempt.deadlineAt())) {
			grade(attempt, "TIMEOUT", now);
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Đã quá thời gian làm bài; lượt thi đã được tự động chấm");
		}
		Set<UUID> seen = new HashSet<>();
		for (AnswerSelection answer : request.answers()) {
			UUID stableAnswerId = answer.attemptAnswerId() == null ? answer.questionId() : answer.attemptAnswerId();
			if (stableAnswerId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu định danh câu trả lời");
			if (!seen.add(stableAnswerId)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không gửi trùng câu hỏi trong cùng yêu cầu");
			try {
				if (answer.attemptAnswerId() != null) {
					jdbcTemplate.queryForObject("""
							SELECT id FROM attempt_answers WHERE attempt_id = ? AND id = ?
								AND question_id IS NOT DISTINCT FROM ? FOR UPDATE
							""", UUID.class, attemptId, answer.attemptAnswerId(), answer.questionId());
				} else {
					jdbcTemplate.queryForObject("SELECT id FROM attempt_answers WHERE attempt_id = ? AND question_id = ? FOR UPDATE",
							UUID.class, attemptId, answer.questionId());
				}
			} catch (EmptyResultDataAccessException exception) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Câu hỏi không thuộc lượt thi này");
			}
		}
		for (AnswerSelection answer : request.answers()) {
			String whereClause = answer.attemptAnswerId() == null ? "question_id = ?" : "id = ?";
			UUID answerRef = answer.attemptAnswerId() == null ? answer.questionId() : answer.attemptAnswerId();
			int updated = jdbcTemplate.update("""
					UPDATE attempt_answers SET selected_option = ?
					WHERE attempt_id = ? AND %s
						AND EXISTS (SELECT 1 FROM attempts WHERE id = ? AND status = 'IN_PROGRESS' AND deadline_at > clock_timestamp())
					""".formatted(whereClause), answer.selectedOption(), attemptId, answerRef, attemptId);
			if (updated != 1) {
				Boolean expired = jdbcTemplate.queryForObject("SELECT deadline_at <= clock_timestamp() FROM attempts WHERE id = ?",
						Boolean.class, attemptId);
				if (Boolean.TRUE.equals(expired)) {
					grade(attempt, "TIMEOUT", Instant.now());
					throw new ResponseStatusException(HttpStatus.CONFLICT, "Đã quá thời gian làm bài; lượt thi đã được tự động chấm");
				}
				throw new ResponseStatusException(HttpStatus.CONFLICT, "Không thể lưu câu trả lời cho lượt thi này");
			}
		}
		return new SaveAnswersResponse(attemptId, true, now);
	}

	@Transactional
	public AttemptResponse submit(UUID userId, UUID attemptId) {
		Attempt attempt = findOwnedAttempt(userId, attemptId, true);
		if ("IN_PROGRESS".equals(attempt.status())) {
			Instant now = Instant.now();
			grade(attempt, now.isBefore(attempt.deadlineAt()) ? "COMPLETED" : "TIMEOUT", now);
			attempt = findOwnedAttempt(userId, attemptId, false);
		}
		return response(attempt);
	}

	@Transactional
	public AttemptResponse reviewWrongAnswers(UUID userId, UUID sourceAttemptId) {
		Attempt source = findOwnedAttempt(userId, sourceAttemptId, true);
		if ("IN_PROGRESS".equals(source.status()) || source.score() == null) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Chỉ có thể ôn câu sai từ lượt thi đã kết thúc và được chấm điểm");
		}
		List<ReviewQuestion> wrongQuestions = jdbcTemplate.query("""
				SELECT question_snapshot, options_snapshot::text AS options_json, correct_answer_snapshot,
					explanation_snapshot, figure_snapshot::text AS figure_json, order_index
				FROM attempt_answers
				WHERE attempt_id = ? AND selected_option IS DISTINCT FROM correct_answer_snapshot
				ORDER BY order_index ASC
				""", (rs, row) -> new ReviewQuestion(rs.getString("question_snapshot"),
				readOptions(rs.getString("options_json")), rs.getString("correct_answer_snapshot").trim(),
				rs.getString("explanation_snapshot"), readFigure(rs.getString("figure_json"))), sourceAttemptId);
		if (wrongQuestions.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Lượt thi này không có câu sai để ôn tập");
		}

		Instant startedAt = Instant.now();
		Instant deadlineAt = startedAt.plusSeconds((long) wrongQuestions.size() * 60);
		UUID reviewAttemptId = UUID.randomUUID();
		jdbcTemplate.update("""
				INSERT INTO attempts(id, quiz_id, source_attempt_id, user_id, status, attempt_type,
					started_at, deadline_at, total_questions)
				VALUES (?, ?, ?, ?, 'IN_PROGRESS', 'WRONG_ANSWER_REVIEW', ?, ?, ?)
				""", reviewAttemptId, source.quizId(), sourceAttemptId, userId, Timestamp.from(startedAt),
				Timestamp.from(deadlineAt), wrongQuestions.size());

		List<AttemptQuestionResponse> responseQuestions = new ArrayList<>();
		int order = 0;
		for (ReviewQuestion question : wrongQuestions) {
			order++;
			UUID answerId = UUID.randomUUID();
			jdbcTemplate.update("""
					INSERT INTO attempt_answers(id, attempt_id, question_id, question_snapshot, options_snapshot,
						correct_answer_snapshot, explanation_snapshot, figure_snapshot, order_index)
					VALUES (?, ?, NULL, ?, ?::jsonb, ?, ?, CAST(? AS jsonb), ?)
					""", answerId, reviewAttemptId, question.questionText(), toJson(question.options()),
					question.correctAnswer(), question.explanation(), toFigureJson(question.figure()), order);
			responseQuestions.add(new AttemptQuestionResponse(answerId, null, question.questionText(),
					question.options(), null, null, null, order, question.figure()));
		}
		return new AttemptResponse(reviewAttemptId, "IN_PROGRESS", startedAt, deadlineAt, null, null, null,
				wrongQuestions.size(), wrongQuestions.size() * 60, responseQuestions);
	}

	private void grade(Attempt attempt, String terminalStatus, Instant now) {
		int correct = jdbcTemplate.queryForObject("""
				SELECT count(*) FROM attempt_answers
				WHERE attempt_id = ? AND selected_option = correct_answer_snapshot
				""", Integer.class, attempt.id());
		BigDecimal score = calculateScore(correct, attempt.totalQuestions());
		Instant completedAt = now.isAfter(attempt.deadlineAt()) ? attempt.deadlineAt() : now;
		int duration = (int) Math.max(0, Duration.between(attempt.startedAt(), completedAt).toSeconds());
		jdbcTemplate.update("""
				UPDATE attempt_answers
				SET is_correct = COALESCE(selected_option = correct_answer_snapshot, false)
				WHERE attempt_id = ?
				""", attempt.id());
		jdbcTemplate.update("""
				UPDATE attempts SET status = ?, completed_at = ?, score = ?, correct_count = ?, duration_seconds = ?
				WHERE id = ? AND status = 'IN_PROGRESS'
				""", terminalStatus, Timestamp.from(completedAt), score, correct, duration, attempt.id());
	}

	@Transactional
	public void completeExpiredAttempts(UUID userId) {
		List<Attempt> expired = jdbcTemplate.query("""
				SELECT id, quiz_id, status, started_at, deadline_at, completed_at, score, correct_count,
					total_questions, duration_seconds
				FROM attempts
				WHERE user_id = ? AND status = 'IN_PROGRESS' AND deadline_at <= clock_timestamp()
				ORDER BY deadline_at, id
				FOR UPDATE
				""", (rs, row) -> new Attempt(rs.getObject("id", UUID.class), rs.getObject("quiz_id", UUID.class),
				rs.getString("status"), rs.getTimestamp("started_at").toInstant(), rs.getTimestamp("deadline_at").toInstant(),
				rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant(),
				rs.getBigDecimal("score"), (Integer) rs.getObject("correct_count"), rs.getInt("total_questions"),
				(Integer) rs.getObject("duration_seconds")), userId);
		for (Attempt attempt : expired) {
			grade(attempt, "TIMEOUT", Instant.now());
		}
	}

	static BigDecimal calculateScore(int correct, int totalQuestions) {
		return BigDecimal.valueOf(correct).multiply(BigDecimal.TEN)
				.divide(BigDecimal.valueOf(totalQuestions), 2, RoundingMode.HALF_UP);
	}

	private AttemptResponse response(Attempt attempt) {
		boolean finished = !"IN_PROGRESS".equals(attempt.status());
		List<AttemptQuestionResponse> questions = jdbcTemplate.query("""
				SELECT id AS answer_id, question_id, question_snapshot, options_snapshot::text AS options_json, selected_option,
					correct_answer_snapshot, explanation_snapshot, figure_snapshot::text AS figure_json, order_index
				FROM attempt_answers WHERE attempt_id = ? ORDER BY order_index
		""", (rs, row) -> new AttemptQuestionResponse(rs.getObject("answer_id", UUID.class), rs.getObject("question_id", UUID.class),
				rs.getString("question_snapshot"), readOptions(rs.getString("options_json")), rs.getString("selected_option"),
				finished ? rs.getString("correct_answer_snapshot").trim() : null,
				finished ? rs.getString("explanation_snapshot") : null, rs.getInt("order_index"),
				readFigure(rs.getString("figure_json"))), attempt.id());
		return new AttemptResponse(attempt.id(), attempt.status(), attempt.startedAt(), attempt.deadlineAt(), attempt.completedAt(),
				attempt.score(), attempt.correctCount(), attempt.totalQuestions(), attempt.durationSeconds(), questions);
	}

	private Attempt findOwnedAttempt(UUID userId, UUID attemptId, boolean lock) {
		try {
			return jdbcTemplate.queryForObject("""
					SELECT id, quiz_id, status, started_at, deadline_at, completed_at, score, correct_count, total_questions, duration_seconds
					FROM attempts WHERE id = ? AND user_id = ?
				""" + (lock ? " FOR UPDATE" : ""), (rs, row) -> new Attempt(rs.getObject("id", UUID.class), rs.getObject("quiz_id", UUID.class),
					rs.getString("status"), rs.getTimestamp("started_at").toInstant(), rs.getTimestamp("deadline_at").toInstant(),
					rs.getTimestamp("completed_at") == null ? null : rs.getTimestamp("completed_at").toInstant(),
					rs.getBigDecimal("score"), (Integer) rs.getObject("correct_count"), rs.getInt("total_questions"),
					(Integer) rs.getObject("duration_seconds")), attemptId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw notFound("Không tìm thấy lượt thi");
		}
	}

	private Map<String, String> readOptions(String json) {
		try { return objectMapper.readValue(json, new TypeReference<>() { }); }
		catch (JsonProcessingException exception) { throw new IllegalStateException("Không thể đọc snapshot lựa chọn", exception); }
	}
	private String toJson(Map<String, String> options) {
		try { return objectMapper.writeValueAsString(options); }
		catch (JsonProcessingException exception) { throw new IllegalStateException("Không thể lưu snapshot lựa chọn", exception); }
	}
	private JsonNode readFigure(String json) {
		if (json == null || json.isBlank()) {
			return null;
		}
		try {
			JsonNode node = objectMapper.readTree(json);
			return node == null || node.isNull() ? null : node;
		} catch (Exception exception) {
			return null;
		}
	}
	private String toFigureJson(JsonNode figure) {
		if (figure == null || figure.isNull()) {
			return null;
		}
		try { return objectMapper.writeValueAsString(figure); }
		catch (JsonProcessingException exception) { throw new IllegalStateException("Không thể lưu snapshot hình minh họa", exception); }
	}
	private ResponseStatusException notFound(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND, message); }
	private record Quiz(UUID id, int questionCount) { }
	private record QuizQuestion(UUID id, String content, Map<String, String> options, String correctAnswer, String explanation, JsonNode figure) { }
	private record Attempt(UUID id, UUID quizId, String status, Instant startedAt, Instant deadlineAt, Instant completedAt,
			BigDecimal score, Integer correctCount, int totalQuestions, Integer durationSeconds) { }
	private record ReviewQuestion(String questionText, Map<String, String> options, String correctAnswer, String explanation, JsonNode figure) { }
}
