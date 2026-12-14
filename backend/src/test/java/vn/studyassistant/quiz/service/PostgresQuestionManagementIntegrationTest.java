package vn.studyassistant.quiz.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.quiz.dto.QuestionUpdateRequest;

@Tag("integration")
@SpringBootTest
class PostgresQuestionManagementIntegrationTest {
	@Autowired JdbcTemplate jdbcTemplate;
	@Autowired QuestionManagementService questionService;
	private final Instant now = Instant.now();
	private UUID userId, subjectId, quizId, questionId, secondQuestionId, attemptId;

	@BeforeEach
	void createQuizWithAttemptSnapshot() {
		userId = UUID.randomUUID(); subjectId = UUID.randomUUID(); quizId = UUID.randomUUID();
		questionId = UUID.randomUUID(); secondQuestionId = UUID.randomUUID(); attemptId = UUID.randomUUID();
		jdbcTemplate.update("INSERT INTO users(id,email,password_hash,full_name,created_at,updated_at) VALUES (?,?,?,?,?,?)",
				userId, userId + "@question-test.test", "test-hash", "Question test", Timestamp.from(now), Timestamp.from(now));
		jdbcTemplate.update("INSERT INTO subjects(id,user_id,name,created_at,updated_at) VALUES (?,?,?,?,?)",
				subjectId, userId, "Question subject", Timestamp.from(now), Timestamp.from(now));
		jdbcTemplate.update("INSERT INTO quizzes(id,subject_id,title,difficulty,question_count,created_at,updated_at) VALUES (?,?,?,?,?,?,?)",
				quizId, subjectId, "Question quiz", "MEDIUM", 2, Timestamp.from(now), Timestamp.from(now));
		insertQuestion(questionId, "Original question", 1);
		insertQuestion(secondQuestionId, "Last remaining question", 2);
		jdbcTemplate.update("""
				INSERT INTO attempts(id,quiz_id,user_id,status,attempt_type,started_at,deadline_at,total_questions)
				VALUES (?,?,?,'COMPLETED','NORMAL',?,?,2)
				""", attemptId, quizId, userId, Timestamp.from(now), Timestamp.from(now.plusSeconds(600)));
		jdbcTemplate.update("""
				INSERT INTO attempt_answers(attempt_id,question_id,question_snapshot,options_snapshot,correct_answer_snapshot,
					explanation_snapshot,selected_option,is_correct,order_index)
				VALUES (?,?,?,'{"A":"old A","B":"old B","C":"old C","D":"old D"}'::jsonb,'B',?,'B',true,1)
				""", attemptId, questionId, "Original snapshot question", "Original snapshot explanation");
	}

	@AfterEach
	void cleanup() { if (userId != null) jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId); }

	@Test
	void updateAndDeleteQuestionKeepAttemptSnapshotsAndPreventDeletingLastQuestion() {
		questionService.update(userId, questionId, new QuestionUpdateRequest("Edited question",
				Map.of("A", "new A", "B", "new B", "C", "new C", "D", "new D"), "C", "Edited explanation", "Chapter 2"));
		assertThat(jdbcTemplate.queryForObject("SELECT question_snapshot FROM attempt_answers WHERE attempt_id = ?", String.class, attemptId))
				.isEqualTo("Original snapshot question");
		assertThat(jdbcTemplate.queryForObject("SELECT correct_answer_snapshot FROM attempt_answers WHERE attempt_id = ?", String.class, attemptId))
				.isEqualTo("B");

		questionService.delete(userId, questionId);
		assertThat(jdbcTemplate.queryForObject("SELECT question_id IS NULL FROM attempt_answers WHERE attempt_id = ?", Boolean.class, attemptId)).isTrue();
		assertThat(jdbcTemplate.queryForObject("SELECT question_snapshot FROM attempt_answers WHERE attempt_id = ?", String.class, attemptId))
				.isEqualTo("Original snapshot question");
		assertThat(jdbcTemplate.queryForObject("SELECT question_count FROM quizzes WHERE id = ?", Integer.class, quizId)).isEqualTo(1);
		assertThatThrownBy(() -> questionService.delete(userId, secondQuestionId))
				.isInstanceOf(ResponseStatusException.class)
				.satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode().value()).isEqualTo(409));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM questions WHERE quiz_id = ?", Integer.class, quizId)).isEqualTo(1);
	}

	private void insertQuestion(UUID id, String content, int order) {
		jdbcTemplate.update("""
				INSERT INTO questions(id,quiz_id,content,options,correct_answer,explanation,order_index,created_at,updated_at)
				VALUES (?,?,?, '{"A":"A","B":"B","C":"C","D":"D"}'::jsonb,'A','Explanation',?,?,?)
				""", id, quizId, content, order, Timestamp.from(now), Timestamp.from(now));
	}
}
