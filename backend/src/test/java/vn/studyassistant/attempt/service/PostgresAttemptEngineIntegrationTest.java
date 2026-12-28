package vn.studyassistant.attempt.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.attempt.dto.AnswerSelection;
import vn.studyassistant.attempt.dto.SaveAnswersRequest;
import vn.studyassistant.attempt.dto.StartAttemptRequest;

@Tag("integration")
@SpringBootTest
class PostgresAttemptEngineIntegrationTest {
	@Autowired JdbcTemplate jdbcTemplate;
	@Autowired AttemptEngineService attemptService;
	@Autowired ObjectMapper objectMapper;
	private UUID userId, secondUserId, subjectId, quizId, firstQuestionId, secondQuestionId;

	@BeforeEach
	void createQuiz() {
		Instant now = Instant.now();
		userId = UUID.randomUUID(); subjectId = UUID.randomUUID(); quizId = UUID.randomUUID();
		firstQuestionId = UUID.randomUUID(); secondQuestionId = UUID.randomUUID();
		jdbcTemplate.update("INSERT INTO users(id,email,password_hash,full_name,created_at,updated_at) VALUES (?,?,?,?,?,?)",
				userId, userId + "@attempt-test.test", "test-hash", "Attempt test", Timestamp.from(now), Timestamp.from(now));
		jdbcTemplate.update("INSERT INTO subjects(id,user_id,name,created_at,updated_at) VALUES (?,?,?,?,?)",
			subjectId, userId, "Attempt subject", Timestamp.from(now), Timestamp.from(now));
		jdbcTemplate.update("INSERT INTO quizzes(id,subject_id,title,difficulty,question_count,created_at,updated_at) VALUES (?,?,?,?,?,?,?)",
				quizId, subjectId, "Attempt quiz", "MEDIUM", 2, Timestamp.from(now), Timestamp.from(now));
		insertQuestion(firstQuestionId, "First question", 1, "A");
		insertQuestion(secondQuestionId, "Second question", 2, "C");
	}

	@AfterEach
	void cleanup() {
		if (userId != null) jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
		if (secondUserId != null) jdbcTemplate.update("DELETE FROM users WHERE id = ?", secondUserId);
	}

	@Test
	void createsPrivateSnapshotsRestoresSelectionsAndSubmitsIdempotently() {
		var started = attemptService.start(userId, quizId, new StartAttemptRequest(true));
		assertThat(started.deadlineAt()).isEqualTo(started.startedAt().plusSeconds(120));
		assertThat(started.durationSeconds()).isEqualTo(120);
		assertThat(started.questions()).hasSize(2).allSatisfy(question -> {
			assertThat(question.correctAnswer()).isNull();
			assertThat(question.explanation()).isNull();
		});
		String startJson = objectMapper.valueToTree(started.questions().getFirst()).toString();
		assertThat(startJson).doesNotContain("correct_answer", "explanation");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM attempt_answers WHERE attempt_id = ?", Integer.class, started.attemptId())).isEqualTo(2);
		List<UUID> storedOrder = jdbcTemplate.query("SELECT question_id FROM attempt_answers WHERE attempt_id = ? ORDER BY order_index",
				(rs, row) -> rs.getObject(1, UUID.class), started.attemptId());
		assertThat(started.questions().stream().map(question -> question.questionId()).toList()).containsExactlyElementsOf(storedOrder);

		attemptService.saveAnswers(userId, started.attemptId(), new SaveAnswersRequest(List.of(
				new AnswerSelection(firstQuestionId, null, "A"), new AnswerSelection(secondQuestionId, null, "C"))));
		var restored = attemptService.get(userId, started.attemptId());
		assertThat(restored.questions()).filteredOn(question -> firstQuestionId.equals(question.questionId())).singleElement()
				.satisfies(question -> assertThat(question.selectedOption()).isEqualTo("A"));
		assertThat(restored.questions()).allSatisfy(question -> assertThat(question.correctAnswer()).isNull());

		// Editing the source quiz after start cannot change this attempt's grading snapshot.
		jdbcTemplate.update("UPDATE questions SET correct_answer = 'B', content = 'Changed source' WHERE id = ?", firstQuestionId);
		var submitted = attemptService.submit(userId, started.attemptId());
		assertThat(submitted.status()).isEqualTo("COMPLETED");
		assertThat(submitted.correctCount()).isEqualTo(2);
		assertThat(submitted.score()).isEqualByComparingTo("10.00");
		assertThat(submitted.questions()).filteredOn(question -> firstQuestionId.equals(question.questionId())).singleElement()
				.satisfies(question -> {
					assertThat(question.questionText()).isEqualTo("First question");
					assertThat(question.correctAnswer()).isEqualTo("A");
				});
		var repeated = attemptService.submit(userId, started.attemptId());
		assertThat(repeated.score()).isEqualByComparingTo("10.00");
		assertThatThrownBy(() -> attemptService.saveAnswers(userId, started.attemptId(),
				new SaveAnswersRequest(List.of(new AnswerSelection(firstQuestionId, null, "D")))))
				.isInstanceOf(ResponseStatusException.class)
				.satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode().value()).isEqualTo(409));
		assertThat(jdbcTemplate.queryForObject("SELECT score FROM attempts WHERE id = ?", java.math.BigDecimal.class, started.attemptId()))
				.isEqualByComparingTo("10.00");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM attempts WHERE id = ?", Integer.class, started.attemptId())).isEqualTo(1);
	}

	@Test
	void expiredAttemptIsAutoGradedAndLateAnswersAreRejected() {
		var started = attemptService.start(userId, quizId, new StartAttemptRequest(false));
		attemptService.saveAnswers(userId, started.attemptId(), new SaveAnswersRequest(List.of(new AnswerSelection(firstQuestionId, null, "A"))));
		jdbcTemplate.update("UPDATE attempts SET deadline_at = started_at WHERE id = ?", started.attemptId());
		var timedOut = attemptService.get(userId, started.attemptId());
		assertThat(timedOut.status()).isEqualTo("TIMEOUT");
		assertThat(timedOut.correctCount()).isEqualTo(1);
		assertThat(timedOut.questions()).filteredOn(question -> firstQuestionId.equals(question.questionId())).singleElement()
				.satisfies(question -> assertThat(question.selectedOption()).isEqualTo("A"));

		var another = attemptService.start(userId, quizId, new StartAttemptRequest(false));
		jdbcTemplate.update("UPDATE attempts SET deadline_at = started_at WHERE id = ?", another.attemptId());
		assertThatThrownBy(() -> attemptService.saveAnswers(userId, another.attemptId(),
				new SaveAnswersRequest(List.of(new AnswerSelection(firstQuestionId, null, "A")))))
				.isInstanceOf(ResponseStatusException.class)
				.satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode().value()).isEqualTo(409));
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM attempts WHERE id = ?", String.class, another.attemptId())).isEqualTo("TIMEOUT");
	}

	@Test
	void resultAutoGradesOverdueAttemptAndPersistsAnswerCorrectness() {
		var started = attemptService.start(userId, quizId, new StartAttemptRequest(false));
		attemptService.saveAnswers(userId, started.attemptId(), new SaveAnswersRequest(List.of(
				new AnswerSelection(firstQuestionId, null, "A"),
				new AnswerSelection(secondQuestionId, null, "B"))));
		jdbcTemplate.update("UPDATE attempts SET deadline_at = started_at WHERE id = ?", started.attemptId());

		var result = attemptService.result(userId, started.attemptId());

		assertThat(result.status()).isEqualTo("TIMEOUT");
		assertThat(result.correctCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT is_correct FROM attempt_answers WHERE attempt_id = ? AND question_id = ?",
				Boolean.class, started.attemptId(), firstQuestionId)).isTrue();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT is_correct FROM attempt_answers WHERE attempt_id = ? AND question_id = ?",
				Boolean.class, started.attemptId(), secondQuestionId)).isFalse();
	}

	@Test
	void historyAutoGradesExpiredAttemptsAndReviewAnswersUseTheirSnapshots() {
		var source = attemptService.start(userId, quizId, new StartAttemptRequest(false));
		attemptService.saveAnswers(userId, source.attemptId(), new SaveAnswersRequest(List.of(
				new AnswerSelection(firstQuestionId, null, "B"),
				new AnswerSelection(secondQuestionId, null, "C"))));
		attemptService.submit(userId, source.attemptId());
		var review = attemptService.reviewWrongAnswers(userId, source.attemptId());
		var reviewAnswerId = review.questions().getFirst().attemptAnswerId();
		attemptService.saveAnswers(userId, review.attemptId(), new SaveAnswersRequest(List.of(
				new AnswerSelection(null, reviewAnswerId, "A"))));
		attemptService.submit(userId, review.attemptId());
		assertThat(jdbcTemplate.queryForObject(
				"SELECT is_correct FROM attempt_answers WHERE id = ?", Boolean.class, reviewAnswerId)).isTrue();

		var overdue = attemptService.start(userId, quizId, new StartAttemptRequest(false));
		jdbcTemplate.update("UPDATE attempts SET deadline_at = started_at WHERE id = ?", overdue.attemptId());

		var history = attemptService.history(userId, 0, 20, null, null, null, null, null);

		assertThat(history.content()).filteredOn(item -> item.attemptId().equals(overdue.attemptId())).singleElement()
				.satisfies(item -> assertThat(item.status()).isEqualTo("TIMEOUT"));
	}

	@Test
	void scoresPartialCorrectAnswersOnTenPointScale() {
		var started = attemptService.start(userId, quizId, new StartAttemptRequest(false));
		attemptService.saveAnswers(userId, started.attemptId(), new SaveAnswersRequest(List.of(
				new AnswerSelection(firstQuestionId, null, "A"), new AnswerSelection(secondQuestionId, null, "B"))));

		var result = attemptService.submit(userId, started.attemptId());
		assertThat(result.correctCount()).isEqualTo(1);
		assertThat(result.score()).isEqualByComparingTo("5.00");
	}

	@Test
	void preventsAnotherUserFromStartingOrReadingOwnedAttempts() {
		secondUserId = UUID.randomUUID();
		Instant now = Instant.now();
		jdbcTemplate.update("INSERT INTO users(id,email,password_hash,full_name,created_at,updated_at) VALUES (?,?,?,?,?,?)",
				secondUserId, secondUserId + "@attempt-test.test", "test-hash", "Other user", Timestamp.from(now), Timestamp.from(now));
		var started = attemptService.start(userId, quizId, new StartAttemptRequest(false));

		assertThatThrownBy(() -> attemptService.get(secondUserId, started.attemptId()))
				.isInstanceOf(ResponseStatusException.class)
				.satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode().value()).isEqualTo(404));
		assertThatThrownBy(() -> attemptService.start(secondUserId, quizId, new StartAttemptRequest(false)))
				.isInstanceOf(ResponseStatusException.class)
				.satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode().value()).isEqualTo(404));
	}

	private void insertQuestion(UUID id, String text, int order, String answer) {
		String options = "{\"A\":\"Answer A\",\"B\":\"Answer B\",\"C\":\"Answer C\",\"D\":\"Answer D\"}";
		jdbcTemplate.update("""
				INSERT INTO questions(id,quiz_id,content,options,correct_answer,explanation,order_index,created_at,updated_at)
				VALUES (?,?,?,?::jsonb,?,'Explanation',?,?,?)
				""", id, quizId, text, options, answer, order, Timestamp.from(Instant.now()), Timestamp.from(Instant.now()));
	}
}
