package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.dto.AppendQuestionsGenerateRequest;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.aigeneration.dto.GeneratedQuestion;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.subject.entity.Subject;
import vn.studyassistant.subject.repository.SubjectRepository;

class QuizGenerationServiceTest {
	private AiRateLimitService rateLimit;
	private PromptBuilder promptBuilder;
	private GeminiClient client;
	private QuizPreviewService previewService;
	private SubjectRepository subjectRepository;
	private JdbcTemplate jdbcTemplate;
	private QuizGenerationService service;
	private final UUID userId = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		rateLimit = mock(AiRateLimitService.class);
		promptBuilder = new PromptBuilder();
		client = mock(GeminiClient.class);
		previewService = mock(QuizPreviewService.class);
		subjectRepository = mock(SubjectRepository.class);
		jdbcTemplate = mock(JdbcTemplate.class);
		service = new QuizGenerationService(rateLimit, promptBuilder, client, new AIResponseParser(new ObjectMapper()),
				new AIResponseValidator(), previewService, subjectRepository, null, null, null, jdbcTemplate, 0L);
	}

	@Test
	void rejectsTextUnderMinimumBeforeRateLimitOrProviderCall() {
		GenerateQuizRequest request = request("x".repeat(149));

		assertThatThrownBy(() -> service.generate(userId, request)).isInstanceOf(InvalidSourceLengthException.class);
		verify(rateLimit, never()).checkAndReserve(userId);
		verify(client, never()).generate(any());
	}

	@Test
	void acceptsMinimumLengthAndCallsProviderAfterRateLimit() {
		GenerateQuizRequest request = request("x".repeat(150));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(client.generate(any())).thenReturn(jsonOf("Câu hỏi?"));
		when(previewService.create(eq(userId), eq(request.subjectId()), eq("EASY"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		service.generate(userId, request);

		InOrder order = org.mockito.Mockito.inOrder(rateLimit, client);
		order.verify(rateLimit).checkAndReserve(userId);
		order.verify(client).generate(any());
	}

	@Test
	void acceptsMaximumLengthOf60000AndRejects60001() {
		GenerateQuizRequest maxOk = request("x".repeat(60_000));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(maxOk.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(client.generate(any())).thenReturn(jsonOf("Câu hỏi 60k?"));
		when(previewService.create(eq(userId), eq(maxOk.subjectId()), eq("EASY"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		service.generate(userId, maxOk);
		verify(client, times(1)).generate(any());

		GenerateQuizRequest tooLong = request("x".repeat(60_001));
		assertThatThrownBy(() -> service.generate(userId, tooLong)).isInstanceOf(InvalidSourceLengthException.class);
		verify(rateLimit, times(1)).checkAndReserve(userId);
	}

	@Test
	void splits40QuestionsIntoTwoBatchesWithSingleRateLimitAndAvoidanceList() {
		GenerateQuizRequest request = new GenerateQuizRequest(
				UUID.randomUUID(), "x".repeat(200), 40, GenerateQuizRequest.Difficulty.MEDIUM);
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(client.generate(any())).thenReturn(
				jsonOf("Câu đợt 1 số 1?", "Câu đợt 1 số 2?"),
				jsonOf("Câu đợt 1 số 1?", "Câu đợt 2 duy nhất?"));
		when(previewService.create(eq(userId), eq(request.subjectId()), eq("MEDIUM"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		service.generate(userId, request);

		verify(rateLimit, times(1)).checkAndReserve(userId);
		ArgumentCaptor<PromptBuilder.Prompt> promptCaptor = ArgumentCaptor.forClass(PromptBuilder.Prompt.class);
		verify(client, times(2)).generate(promptCaptor.capture());
		assertThat(promptCaptor.getAllValues().get(0).systemInstruction()).contains("20 câu", "ngắn gọn");
		assertThat(promptCaptor.getAllValues().get(1).userContent()).contains("Câu đợt 1 số 1?", "Câu đợt 1 số 2?");

		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<GeneratedQuestion>> savedCaptor = ArgumentCaptor.forClass(List.class);
		verify(previewService, times(1)).create(eq(userId), eq(request.subjectId()), eq("MEDIUM"), savedCaptor.capture());
		assertThat(savedCaptor.getValue().stream().map(q -> q.questionText()).toList())
				.containsExactly("Câu đợt 1 số 1?", "Câu đợt 1 số 2?", "Câu đợt 2 duy nhất?");
	}

	@Test
	void returnsBatch1PreviewWhenBatch2ProviderCallFails() {
		GenerateQuizRequest request = new GenerateQuizRequest(
				UUID.randomUUID(), "x".repeat(200), 40, GenerateQuizRequest.Difficulty.HARD);
		LocalDate reservationDate = LocalDate.of(2026, 12, 28);
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(rateLimit.checkAndReserve(userId)).thenReturn(reservationDate);
		when(client.generate(any()))
				.thenReturn(jsonOf("Câu đợt 1?"))
				.thenThrow(new GeminiException(HttpStatus.TOO_MANY_REQUESTS, "Rate limited"));
		when(previewService.create(eq(userId), eq(request.subjectId()), eq("HARD"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		service.generate(userId, request);

		verify(rateLimit, never()).releaseOnFailure(userId, reservationDate);
		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<GeneratedQuestion>> savedCaptor = ArgumentCaptor.forClass(List.class);
		verify(previewService).create(eq(userId), eq(request.subjectId()), eq("HARD"), savedCaptor.capture());
		assertThat(savedCaptor.getValue().stream().map(q -> q.questionText()).toList())
				.containsExactly("Câu đợt 1?");
	}

	@Test
	@SuppressWarnings("unchecked")
	void generateForExistingQuizPassesExistingQuestionsAndDeduplicates() {
		UUID quizId = UUID.randomUUID();
		UUID subjectId = UUID.randomUUID();
		when(jdbcTemplate.queryForObject(any(String.class), any(RowMapper.class), eq(quizId), eq(userId)))
				.thenAnswer(invocation -> {
					java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
					when(rs.getObject(1, UUID.class)).thenReturn(subjectId);
					when(rs.getInt(2)).thenReturn(10);
					return ((RowMapper<Object>) invocation.getArgument(1)).mapRow(rs, 0);
				});
		when(jdbcTemplate.queryForList(any(String.class), eq(String.class), eq(quizId)))
				.thenReturn(List.of("Câu cũ đã tồn tại?"));
		when(client.generate(any())).thenReturn(jsonOf("Câu cũ đã tồn tại?", "Câu mới bổ sung?"));
		when(previewService.createForQuiz(eq(userId), eq(subjectId), eq(quizId), eq("MEDIUM"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		AppendQuestionsGenerateRequest request = new AppendQuestionsGenerateRequest(
				"x".repeat(200), 5, GenerateQuizRequest.Difficulty.MEDIUM, null, null);
		service.generateForExistingQuiz(userId, quizId, request);

		ArgumentCaptor<PromptBuilder.Prompt> promptCaptor = ArgumentCaptor.forClass(PromptBuilder.Prompt.class);
		verify(client).generate(promptCaptor.capture());
		assertThat(promptCaptor.getValue().userContent()).contains("Câu cũ đã tồn tại?");

		ArgumentCaptor<List<GeneratedQuestion>> savedCaptor = ArgumentCaptor.forClass(List.class);
		verify(previewService).createForQuiz(eq(userId), eq(subjectId), eq(quizId), eq("MEDIUM"), savedCaptor.capture());
		assertThat(savedCaptor.getValue().stream().map(q -> q.questionText()).toList())
				.containsExactly("Câu mới bổ sung?");
	}

	@Test
	void retriesMalformedAIJsonAtMostOnceAndPersistsOnlyValidPreview() {
		GenerateQuizRequest request = request("x".repeat(150));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(client.generate(any())).thenReturn("not json", jsonOf("Q"));
		when(previewService.create(any(), any(), any(), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		service.generate(userId, request);

		verify(client, times(2)).generate(any());
		verify(previewService).create(eq(userId), eq(request.subjectId()), eq("EASY"), anyList());
	}

	@Test
	void stopsAfterOneRetryAndDoesNotCreatePreviewWhenBothResponsesAreInvalid() {
		GenerateQuizRequest request = request("x".repeat(150));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(client.generate(any())).thenReturn("bad json", "{\"questions\":[]}");

		assertThatThrownBy(() -> service.generate(userId, request))
				.isInstanceOf(InvalidAIResponseException.class);
		verify(client, times(2)).generate(any());
		verify(previewService, never()).create(any(), any(), any(), anyList());
	}

	@Test
	void releasesDailyReservationWhenGeminiCallFails() {
		GenerateQuizRequest request = request("x".repeat(150));
		LocalDate reservationDate = LocalDate.of(2026, 12, 15);
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn", null)));
		when(rateLimit.checkAndReserve(userId)).thenReturn(reservationDate);
		when(client.generate(any()))
				.thenThrow(new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "AI unavailable"));

		assertThatThrownBy(() -> service.generate(userId, request)).isInstanceOf(GeminiException.class);

		verify(rateLimit).releaseOnFailure(userId, reservationDate);
		verify(previewService, never()).create(any(), any(), any(), anyList());
	}

	private GenerateQuizRequest request(String text) {
		return new GenerateQuizRequest(UUID.randomUUID(), text, 5, GenerateQuizRequest.Difficulty.EASY);
	}

	private String jsonOf(String... questionTexts) {
		StringBuilder sb = new StringBuilder("{\"questions\":[");
		for (int i = 0; i < questionTexts.length; i++) {
			if (i > 0) sb.append(',');
			sb.append("{\"question_text\":\"").append(questionTexts[i])
					.append("\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"correct_answer\":\"A\",\"explanation\":\"Vì A\",\"source_reference\":\"\"}");
		}
		sb.append("]}");
		return sb.toString();
	}
}
