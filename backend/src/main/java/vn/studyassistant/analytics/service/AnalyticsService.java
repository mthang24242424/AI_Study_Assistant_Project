package vn.studyassistant.analytics.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.analytics.dto.AnalyticsOverviewResponse;
import vn.studyassistant.analytics.dto.AnalyticsProgressPoint;
import vn.studyassistant.analytics.dto.AnalyticsSubjectResponse;
import vn.studyassistant.analytics.dto.AnalyticsSubjectResponse.AttemptTypeStats;
import vn.studyassistant.analytics.dto.CommonMistakeResponse;
import vn.studyassistant.attempt.service.AttemptEngineService;

@Service
public class AnalyticsService {
	private static final Set<String> ATTEMPT_TYPES = Set.of("NORMAL", "WRONG_ANSWER_REVIEW");
	private final JdbcTemplate jdbcTemplate;
	private final AttemptEngineService attemptEngineService;

	public AnalyticsService(JdbcTemplate jdbcTemplate) {
		this(jdbcTemplate, null);
	}

	@Autowired
	public AnalyticsService(JdbcTemplate jdbcTemplate, AttemptEngineService attemptEngineService) {
		this.jdbcTemplate = jdbcTemplate;
		this.attemptEngineService = attemptEngineService;
	}

	@Transactional
	public AnalyticsOverviewResponse overview(UUID userId) {
		completeExpiredAttempts(userId);
		Long subjects = jdbcTemplate.queryForObject("""
				SELECT count(*) FROM subjects WHERE user_id = ? AND deleted_at IS NULL
				""", Long.class, userId);
		Long quizzes = jdbcTemplate.queryForObject("""
				SELECT count(*) FROM quizzes q JOIN subjects s ON s.id = q.subject_id
				WHERE s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
				""", Long.class, userId);
		OverviewAttempts attempts = jdbcTemplate.queryForObject("""
				SELECT count(*) AS attempt_count, round(avg(score), 2) AS average_score,
					count(*) FILTER (WHERE attempt_type = 'NORMAL') AS normal_attempt_count,
					round(avg(score) FILTER (WHERE attempt_type = 'NORMAL'), 2) AS normal_average_score,
					count(*) FILTER (WHERE attempt_type = 'WRONG_ANSWER_REVIEW') AS review_attempt_count,
					round(avg(score) FILTER (WHERE attempt_type = 'WRONG_ANSWER_REVIEW'), 2) AS review_average_score
				FROM attempts WHERE user_id = ? AND status IN ('COMPLETED', 'TIMEOUT') AND score IS NOT NULL
				""", (rs, row) -> new OverviewAttempts(rs.getLong("attempt_count"), rs.getBigDecimal("average_score"),
				rs.getLong("normal_attempt_count"), rs.getBigDecimal("normal_average_score"),
				rs.getLong("review_attempt_count"), rs.getBigDecimal("review_average_score")), userId);
		return new AnalyticsOverviewResponse(subjects == null ? 0 : subjects, quizzes == null ? 0 : quizzes,
				attempts.attemptCount(), attempts.averageScore(), attempts.normalAttemptCount(),
				attempts.normalAverageScore(), attempts.reviewAttemptCount(), attempts.reviewAverageScore());
	}

	@Transactional
	public List<AnalyticsProgressPoint> progress(UUID userId, UUID subjectId, String attemptType) {
		validateAttemptType(attemptType);
		String normalizedAttemptType = normalizeAttemptType(attemptType);
		if (subjectId != null) requireOwnedActiveSubject(userId, subjectId);
		completeExpiredAttempts(userId);
		return jdbcTemplate.query("""
				SELECT a.id AS attempt_id, s.id AS subject_id, s.name AS subject_name, a.attempt_type,
					a.completed_at AS date, a.score
				FROM attempts a
				JOIN quizzes q ON q.id = a.quiz_id
				JOIN subjects s ON s.id = q.subject_id
				WHERE a.user_id = ? AND a.status IN ('COMPLETED', 'TIMEOUT') AND a.score IS NOT NULL
					AND (CAST(? AS uuid) IS NULL OR s.id = ?)
					AND (CAST(? AS varchar) IS NULL OR a.attempt_type = ?)
				ORDER BY a.completed_at ASC, a.id ASC
				""", (rs, row) -> new AnalyticsProgressPoint(rs.getObject("attempt_id", UUID.class),
					rs.getObject("subject_id", UUID.class), rs.getString("subject_name"), rs.getString("attempt_type"),
					rs.getTimestamp("date").toInstant(), rs.getBigDecimal("score")),
				userId, subjectId == null ? null : subjectId.toString(), subjectId, normalizedAttemptType, normalizedAttemptType);
	}

	@Transactional
	public AnalyticsSubjectResponse subject(UUID userId, UUID subjectId) {
		String subjectName = requireOwnedActiveSubject(userId, subjectId);
		completeExpiredAttempts(userId);
		List<AttemptTypeStats> byType = jdbcTemplate.query("""
				SELECT a.attempt_type, count(*) AS attempt_count, round(avg(a.score), 2) AS average_score,
					CASE WHEN sum(a.total_questions) = 0 THEN NULL
						ELSE round(100.0 * sum(a.correct_count) / sum(a.total_questions), 2) END AS correct_rate
				FROM attempts a JOIN quizzes q ON q.id = a.quiz_id
				WHERE a.user_id = ? AND q.subject_id = ?
					AND a.status IN ('COMPLETED', 'TIMEOUT') AND a.score IS NOT NULL
				GROUP BY a.attempt_type ORDER BY a.attempt_type
				""", (rs, row) -> new AttemptTypeStats(rs.getString("attempt_type"), rs.getLong("attempt_count"),
					rs.getBigDecimal("average_score"), rs.getBigDecimal("correct_rate")), userId, subjectId);
		List<AttemptTypeStats> completeTypes = new ArrayList<>();
		for (String type : List.of("NORMAL", "WRONG_ANSWER_REVIEW")) {
			completeTypes.add(byType.stream().filter(value -> value.attemptType().equals(type)).findFirst()
					.orElse(new AttemptTypeStats(type, 0, null, null)));
		}
		OverallSubjectStats overall = jdbcTemplate.queryForObject("""
				SELECT count(*) AS attempt_count, round(avg(a.score), 2) AS average_score,
					CASE WHEN sum(a.total_questions) = 0 THEN NULL
						ELSE round(100.0 * sum(a.correct_count) / sum(a.total_questions), 2) END AS correct_rate
				FROM attempts a JOIN quizzes q ON q.id = a.quiz_id
				WHERE a.user_id = ? AND q.subject_id = ?
					AND a.status IN ('COMPLETED', 'TIMEOUT') AND a.score IS NOT NULL
				""", (rs, row) -> new OverallSubjectStats(rs.getLong("attempt_count"), rs.getBigDecimal("average_score"),
					rs.getBigDecimal("correct_rate")), userId, subjectId);
		return new AnalyticsSubjectResponse(subjectId, subjectName, overall.attemptCount(), overall.averageScore(),
				overall.correctRate(), completeTypes);
	}

	@Transactional
	public List<CommonMistakeResponse> commonMistakes(UUID userId) {
		completeExpiredAttempts(userId);
		return jdbcTemplate.query("""
				SELECT q.id AS question_id, q.content AS question_text,
					COALESCE(NULLIF(btrim(q.source_reference), ''), 'Chưa phân loại') AS topic,
					count(*) AS answer_count,
					count(*) FILTER (WHERE aa.selected_option IS DISTINCT FROM aa.correct_answer_snapshot) AS wrong_count,
					round(100.0 * count(*) FILTER (WHERE aa.selected_option IS DISTINCT FROM aa.correct_answer_snapshot) / count(*), 1) AS wrong_rate
				FROM attempt_answers aa
				JOIN attempts a ON a.id = aa.attempt_id
				JOIN questions q ON q.id = aa.question_id
				JOIN quizzes quiz ON quiz.id = q.quiz_id
				JOIN subjects s ON s.id = quiz.subject_id
				WHERE a.user_id = ? AND a.attempt_type = 'NORMAL'
					AND a.status IN ('COMPLETED', 'TIMEOUT')
					AND s.deleted_at IS NULL AND quiz.deleted_at IS NULL
				GROUP BY q.id, q.content, q.source_reference
				HAVING count(*) FILTER (WHERE aa.selected_option IS DISTINCT FROM aa.correct_answer_snapshot) > 0
				ORDER BY wrong_count DESC, wrong_rate DESC, answer_count DESC
				LIMIT 10
				""", (rs, row) -> new CommonMistakeResponse(rs.getObject("question_id", UUID.class),
					rs.getString("question_text"), rs.getString("topic"), rs.getLong("answer_count"),
					rs.getLong("wrong_count"), rs.getBigDecimal("wrong_rate")), userId);
	}

	private void completeExpiredAttempts(UUID userId) {
		if (attemptEngineService != null) {
			attemptEngineService.completeExpiredAttempts(userId);
		}
	}

	private String requireOwnedActiveSubject(UUID userId, UUID subjectId) {
		try {
			return jdbcTemplate.queryForObject("""
					SELECT name FROM subjects WHERE id = ? AND user_id = ? AND deleted_at IS NULL
					""", String.class, subjectId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
		}
	}

	private void validateAttemptType(String attemptType) {
		if (attemptType != null && !attemptType.isBlank() && !ATTEMPT_TYPES.contains(attemptType)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loại lượt thi không hợp lệ");
		}
	}

	private String normalizeAttemptType(String attemptType) {
		return (attemptType == null || attemptType.isBlank()) ? null : attemptType;
	}

	private record OverviewAttempts(
			long attemptCount,
			BigDecimal averageScore,
			long normalAttemptCount,
			BigDecimal normalAverageScore,
			long reviewAttemptCount,
			BigDecimal reviewAverageScore) { }
	private record OverallSubjectStats(long attemptCount, BigDecimal averageScore, BigDecimal correctRate) { }
}
