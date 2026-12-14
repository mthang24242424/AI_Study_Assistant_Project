package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;

class QuizGenerationServiceTest {
	private AiRateLimitService rateLimit;
	private PromptBuilder promptBuilder;
	private GeminiClient client;
	private QuizGenerationService service;
	private final UUID userId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		rateLimit = mock(AiRateLimitService.class);
		promptBuilder = new PromptBuilder();
		client = mock(GeminiClient.class);
		service = new QuizGenerationService(rateLimit, promptBuilder, client);
	}

	@Test
	void rejectsTextUnderMinimumBeforeRateLimitOrProviderCall() {
		GenerateQuizRequest request = new GenerateQuizRequest("x".repeat(149), 5, GenerateQuizRequest.Difficulty.EASY);

		assertThatThrownBy(() -> service.generate(userId, request)).isInstanceOf(InvalidSourceLengthException.class);
		verify(rateLimit, never()).acquire(userId);
		verify(client, never()).generate(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void acceptsMinimumLengthAndCallsProviderAfterRateLimit() {
		GenerateQuizRequest request = new GenerateQuizRequest("x".repeat(150), 5, GenerateQuizRequest.Difficulty.EASY);
		when(client.generate(org.mockito.ArgumentMatchers.any())).thenReturn("{\"questions\":[]}");

		service.generate(userId, request);

		org.mockito.InOrder order = org.mockito.Mockito.inOrder(rateLimit, client);
		order.verify(rateLimit).acquire(userId);
		order.verify(client).generate(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void rejectsTextOverMaximum() {
		GenerateQuizRequest request = new GenerateQuizRequest("x".repeat(15_001), 5, GenerateQuizRequest.Difficulty.EASY);
		assertThatThrownBy(() -> service.generate(userId, request)).isInstanceOf(InvalidSourceLengthException.class);
		verify(rateLimit, never()).acquire(userId);
	}
}
