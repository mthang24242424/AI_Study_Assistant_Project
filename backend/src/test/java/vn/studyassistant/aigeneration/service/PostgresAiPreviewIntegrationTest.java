package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.aigeneration.dto.ConfirmQuizPreviewRequest;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.aigeneration.dto.GeneratedQuestion;

@Tag("integration")
@SpringBootTest
class PostgresAiPreviewIntegrationTest {
	private static final String VALID_GEMINI_JSON = """
			{"questions":[{"question_text":"Câu hỏi tích hợp?","options":{"A":"Đáp án A","B":"Đáp án B","C":"Đáp án C","D":"Đáp án D"},"correct_answer":"B","explanation":"Dựa trên tài liệu","source_reference":"Mục 1"}]}
			""";

	@Autowired JdbcTemplate jdbcTemplate;
	@Autowired QuizGenerationService generationService;
	@Autowired QuizPreviewService previewService;
	@MockitoBean GeminiClient geminiClient;

	private UUID userId;
	private UUID subjectId;

	@BeforeEach
	void createOwnerAndSubject() {
		userId = UUID.randomUUID();
		subjectId = UUID.randomUUID();
		Instant now = Instant.now();
		jdbcTemplate.update("INSERT INTO users(id,email,password_hash,full_name,created_at,updated_at) VALUES (?,?,?,?,?,?)",
				userId, userId + "@integration.test", "test-hash", "Integration test", Timestamp.from(now), Timestamp.from(now));
		jdbcTemplate.update("INSERT INTO subjects(id,user_id,name,created_at,updated_at) VALUES (?,?,?,?,?)",
				subjectId, userId, "Integration subject", Timestamp.from(now), Timestamp.from(now));
		when(geminiClient.generate(any())).thenReturn(VALID_GEMINI_JSON);
	}

	@AfterEach
	void removeFixture() {
		if (userId != null) jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
	}

	@Test
	void persistsPreviewThenConsumesItOnceWithQuizAndQuestionsAtomically() {
		var preview = generationService.generate(userId, new GenerateQuizRequest(subjectId,
				"Nội dung tài liệu dùng cho kiểm thử tích hợp. ".repeat(5), 3, GenerateQuizRequest.Difficulty.MEDIUM));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ai_generation_previews WHERE id = ? AND user_id = ?", Integer.class,
				preview.previewId(), userId)).isEqualTo(1);
		ConfirmQuizPreviewRequest confirmation = confirmation(preview.previewId(), preview.questions());
		var quiz = previewService.confirm(userId, subjectId, confirmation);

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM quizzes WHERE id = ?", Integer.class, quiz.id())).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM questions WHERE quiz_id = ?", Integer.class, quiz.id())).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT used_at IS NOT NULL FROM ai_generation_previews WHERE id = ?", Boolean.class,
				preview.previewId())).isTrue();
		assertThatThrownBy(() -> previewService.confirm(userId, subjectId, confirmation))
				.isInstanceOf(ResponseStatusException.class)
				.satisfies(exception -> assertThat(((ResponseStatusException) exception).getStatusCode().value()).isEqualTo(409));
	}

	@Test
	void doesNotConsumePreviewWhenEditedQuestionsFailValidation() {
		var preview = generationService.generate(userId, new GenerateQuizRequest(subjectId,
				"Nội dung tài liệu dùng cho kiểm thử tích hợp. ".repeat(5), 3, GenerateQuizRequest.Difficulty.MEDIUM));
		GeneratedQuestion duplicate = preview.questions().getFirst();
		ConfirmQuizPreviewRequest invalid = confirmation(preview.previewId(), java.util.List.of(duplicate, duplicate));

		assertThatThrownBy(() -> previewService.confirm(userId, subjectId, invalid))
				.isInstanceOf(AIResponseValidationException.class);
		assertThat(jdbcTemplate.queryForObject("SELECT used_at IS NULL FROM ai_generation_previews WHERE id = ?", Boolean.class,
				preview.previewId())).isTrue();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM quizzes WHERE subject_id = ?", Integer.class, subjectId)).isZero();
	}

	private ConfirmQuizPreviewRequest confirmation(UUID previewId, java.util.List<GeneratedQuestion> questions) {
		return new ConfirmQuizPreviewRequest(previewId, "Quiz tích hợp", GenerateQuizRequest.Difficulty.MEDIUM, questions);
	}
}
