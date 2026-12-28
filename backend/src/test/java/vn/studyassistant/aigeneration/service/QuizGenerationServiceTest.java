package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;

import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.subject.entity.Subject;
import vn.studyassistant.subject.repository.SubjectRepository;

class QuizGenerationServiceTest {
	private AiRateLimitService rateLimit;
	private PromptBuilder promptBuilder;
	private GeminiClient client;
	private QuizPreviewService previewService;
	private SubjectRepository subjectRepository;
	private QuizGenerationService service;
	private final UUID userId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		rateLimit = mock(AiRateLimitService.class);
		promptBuilder = new PromptBuilder();
		client = mock(GeminiClient.class);
		previewService = mock(QuizPreviewService.class);
		subjectRepository = mock(SubjectRepository.class);
		service = new QuizGenerationService(rateLimit, promptBuilder, client, new AIResponseParser(new ObjectMapper()),
				new AIResponseValidator(), previewService, subjectRepository);
	}

	@Test
	void rejectsTextUnderMinimumBeforeRateLimitOrProviderCall() {
		GenerateQuizRequest request = request("x".repeat(149));

		assertThatThrownBy(() -> service.generate(userId, request)).isInstanceOf(InvalidSourceLengthException.class);
		verify(rateLimit, never()).checkAndReserve(userId);
		verify(client, never()).generate(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void acceptsMinimumLengthAndCallsProviderAfterRateLimit() {
		GenerateQuizRequest request = request("x".repeat(150));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(client.generate(org.mockito.ArgumentMatchers.any())).thenReturn("""
				{"questions":[{"question_text":"Câu hỏi?","options":{"A":"a","B":"b","C":"c","D":"d"},"correct_answer":"A","explanation":"Vì A","source_reference":""}]}
				""");
		when(previewService.create(org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq(request.subjectId()),
				org.mockito.ArgumentMatchers.eq("EASY"), org.mockito.ArgumentMatchers.anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), java.time.Instant.now(), java.util.List.of()));

		service.generate(userId, request);

		org.mockito.InOrder order = org.mockito.Mockito.inOrder(rateLimit, client);
		order.verify(rateLimit).checkAndReserve(userId);
		order.verify(client).generate(org.mockito.ArgumentMatchers.any());
	}

	@Test
	void rejectsTextOverMaximum() {
		GenerateQuizRequest request = request("x".repeat(15_001));
		assertThatThrownBy(() -> service.generate(userId, request)).isInstanceOf(InvalidSourceLengthException.class);
		verify(rateLimit, never()).checkAndReserve(userId);
	}

	@Test
	void retriesMalformedAIJsonAtMostOnceAndPersistsOnlyValidPreview() {
		GenerateQuizRequest request = request("x".repeat(150));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(client.generate(org.mockito.ArgumentMatchers.any())).thenReturn("not json", "{\"questions\":[{\"question_text\":\"Q\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"correct_answer\":\"A\",\"explanation\":\"e\"}]}");
		when(previewService.create(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), java.time.Instant.now(), java.util.List.of()));

		service.generate(userId, request);

		verify(client, org.mockito.Mockito.times(2)).generate(org.mockito.ArgumentMatchers.any());
		verify(previewService).create(org.mockito.ArgumentMatchers.eq(userId), org.mockito.ArgumentMatchers.eq(request.subjectId()),
				org.mockito.ArgumentMatchers.eq("EASY"), org.mockito.ArgumentMatchers.anyList());
	}

	@Test
	void stopsAfterOneRetryAndDoesNotCreatePreviewWhenBothResponsesAreInvalid() {
		GenerateQuizRequest request = request("x".repeat(150));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(client.generate(org.mockito.ArgumentMatchers.any())).thenReturn("bad json", "{\"questions\":[]}");

		org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.generate(userId, request))
				.isInstanceOf(InvalidAIResponseException.class);
		verify(client, org.mockito.Mockito.times(2)).generate(org.mockito.ArgumentMatchers.any());
		verify(previewService, never()).create(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList());
	}

	@Test
	void releasesDailyReservationWhenGeminiCallFails() {
		GenerateQuizRequest request = request("x".repeat(150));
		LocalDate reservationDate = LocalDate.of(2026, 12, 15);
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(rateLimit.checkAndReserve(userId)).thenReturn(reservationDate);
		when(client.generate(org.mockito.ArgumentMatchers.any()))
				.thenThrow(new GeminiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "AI unavailable"));

		assertThatThrownBy(() -> service.generate(userId, request)).isInstanceOf(GeminiException.class);

		verify(rateLimit).releaseOnFailure(userId, reservationDate);
		verify(previewService, never()).create(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
				org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList());
	}

	private GenerateQuizRequest request(String text) {
		return new GenerateQuizRequest(UUID.randomUUID(), text, 5, GenerateQuizRequest.Difficulty.EASY);
	}
}
