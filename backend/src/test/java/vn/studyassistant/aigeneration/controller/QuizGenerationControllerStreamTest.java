package vn.studyassistant.aigeneration.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.jwt.Jwt;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.aigeneration.dto.GeneratedQuestion;
import vn.studyassistant.aigeneration.dto.QuizGenerationProgressEvent;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.aigeneration.service.GeminiException;
import vn.studyassistant.aigeneration.service.GenerationProgressListener;
import vn.studyassistant.aigeneration.service.QuizGenerationService;
import vn.studyassistant.aigeneration.service.QuizPreviewService;

class QuizGenerationControllerStreamTest {

	@Test
	void generateStreamEmitsProgressAndResultEvents() throws Exception {
		QuizGenerationService generationService = mock(QuizGenerationService.class);
		QuizPreviewService previewService = mock(QuizPreviewService.class);
		ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
		QuizGenerationController controller = new QuizGenerationController(
				generationService, previewService, objectMapper);

		UUID userId = UUID.randomUUID();
		UUID previewId = UUID.randomUUID();
		Jwt jwt = Jwt.withTokenValue("token")
				.header("alg", "none")
				.subject(userId.toString())
				.build();
		GenerateQuizRequest request = new GenerateQuizRequest(
				UUID.randomUUID(), "Nội dung học tập dài ".repeat(15), 2, GenerateQuizRequest.Difficulty.HARD);

		QuizPreviewResponse expected = new QuizPreviewResponse(
				previewId,
				Instant.parse("2026-12-30T08:00:00Z"),
				List.of(new GeneratedQuestion(
						"Đạo hàm của x^2 là gì?",
						Map.of("A", "2x", "B", "x", "C", "2", "D", "x^2"),
						"A",
						"Áp dụng quy tắc lũy thừa.",
						"Chương 1")));

		when(generationService.generate(eq(userId), eq(request), any(GenerationProgressListener.class)))
				.thenAnswer(invocation -> {
					GenerationProgressListener listener = invocation.getArgument(2);
					listener.onProgress(QuizGenerationProgressEvent.ofStage(
							"GENERATING", "Đang sinh câu hỏi…", 45, 0, 2, 1));
					listener.onProgress(QuizGenerationProgressEvent.ofStage(
							"COMPLETED", "Hoàn tất!", 100, 2, 2, 1));
					return expected;
				});

		MockHttpServletResponse response = new MockHttpServletResponse();
		controller.generateStream(jwt, request, response);

		String body = response.getContentAsString();
		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(response.getContentType()).startsWith("text/event-stream");
		assertThat(body).contains("event: progress");
		assertThat(body).contains("Đang sinh câu hỏi…");
		assertThat(body).contains("event: result");
		assertThat(body).contains(previewId.toString());
		assertThat(body).doesNotContain("event: error");
	}

	@Test
	void generateStreamEmitsStructuredErrorEventOnRateLimit() throws Exception {
		QuizGenerationService generationService = mock(QuizGenerationService.class);
		QuizPreviewService previewService = mock(QuizPreviewService.class);
		ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
		QuizGenerationController controller = new QuizGenerationController(
				generationService, previewService, objectMapper);

		UUID userId = UUID.randomUUID();
		Jwt jwt = Jwt.withTokenValue("token")
				.header("alg", "none")
				.subject(userId.toString())
				.build();
		GenerateQuizRequest request = new GenerateQuizRequest(
				UUID.randomUUID(), "Nội dung học tập dài ".repeat(15), 20, GenerateQuizRequest.Difficulty.HARD);
		Instant retryAt = Instant.parse("2026-12-30T08:01:00Z");

		when(generationService.generate(eq(userId), eq(request), any(GenerationProgressListener.class)))
				.thenThrow(new GeminiException(HttpStatus.TOO_MANY_REQUESTS, "Đã đạt giới hạn", retryAt));

		MockHttpServletResponse response = new MockHttpServletResponse();
		controller.generateStream(jwt, request, response);

		String body = response.getContentAsString();
		assertThat(body).contains("event: progress");
		assertThat(body).contains("event: error");
		assertThat(body).contains("AI_RATE_LIMITED");
		assertThat(body).contains("429");
		assertThat(body).contains("retry_at");
	}
}
