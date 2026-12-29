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

	@Test
	void fallsBackToExtractedTextAndEvictsPdfCacheWhenFileApiFails() throws Exception {
		var documentRepository = mock(vn.studyassistant.document.repository.StudyDocumentRepository.class);
		var fileStorage = mock(vn.studyassistant.document.service.FileStorageService.class);
		var geminiFileService = mock(GeminiFileService.class);
		var pdfService = new QuizGenerationService(
				rateLimit, promptBuilder, client, new AIResponseParser(new ObjectMapper()),
				new AIResponseValidator(), previewService, subjectRepository,
				documentRepository, fileStorage, geminiFileService, jdbcTemplate, 0L);

		UUID subjectId = UUID.randomUUID();
		UUID documentId = UUID.randomUUID();
		String extracted = "Nội dung sinh học lớp 10 về tế bào nhân sơ và nhân thực. ".repeat(6);
		var document = new vn.studyassistant.document.entity.StudyDocument(
				subjectId, userId, "SGK Sinh học 10", "sgk.pdf", "PDF", "sgk.pdf", 1024L, extracted);
		LocalDate reservationDate = LocalDate.of(2026, 12, 28);

		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId))
				.thenReturn(Optional.of(new Subject(userId, "Sinh học 10", null)));
		when(geminiFileService.isConfigured()).thenReturn(true);
		when(documentRepository.findByIdAndUserId(documentId, userId)).thenReturn(Optional.of(document));
		when(fileStorage.read("sgk.pdf")).thenReturn(new byte[] { 1, 2, 3 });
		when(geminiFileService.getOrUploadPdf(any(), eq("sgk.pdf"), any()))
				.thenReturn(new GeminiFileService.CachedFile("https://files/abc", "application/pdf", "files/abc", Instant.now().plusSeconds(3600)));
		when(rateLimit.checkAndReserve(userId)).thenReturn(reservationDate);
		when(client.generateFromFile(any(), any(), any(), any()))
				.thenThrow(new GeminiException(HttpStatus.BAD_GATEWAY, "HTTP 400"));
		when(client.generate(any())).thenReturn(jsonOf("Câu fallback từ văn bản?"));
		when(previewService.create(eq(userId), eq(subjectId), eq("HARD"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		pdfService.generate(userId, new GenerateQuizRequest(
				subjectId, null, 10, GenerateQuizRequest.Difficulty.HARD, documentId, null));

		verify(rateLimit, times(1)).checkAndReserve(userId);
		verify(rateLimit, never()).releaseOnFailure(userId, reservationDate);
		verify(geminiFileService).evict(document.getId());
		verify(client).generate(any());
		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<GeneratedQuestion>> savedCaptor = ArgumentCaptor.forClass(List.class);
		verify(previewService).create(eq(userId), eq(subjectId), eq("HARD"), savedCaptor.capture());
		assertThat(savedCaptor.getValue().stream().map(q -> q.questionText()).toList())
				.containsExactly("Câu fallback từ văn bản?");
	}

	@Test
	void splitsLongTextBetweenTwoBatchesAndIncludesDifficultyReminderInUserContent() {
		String firstHalf = "NOI_DUNG_NUA_DAU_CHUONG_1_DEN_3. ".repeat(80);
		String secondHalf = "NOI_DUNG_NUA_SAU_CHUONG_4_DEN_7. ".repeat(80);
		GenerateQuizRequest request = new GenerateQuizRequest(
				UUID.randomUUID(), firstHalf + "\n" + secondHalf, 40, GenerateQuizRequest.Difficulty.HARD);
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Sinh học 10", null)));
		when(client.generate(any())).thenReturn(jsonOf("Câu đợt 1?"), jsonOf("Câu đợt 2?"));
		when(previewService.create(eq(userId), eq(request.subjectId()), eq("HARD"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		service.generate(userId, request);

		ArgumentCaptor<PromptBuilder.Prompt> promptCaptor = ArgumentCaptor.forClass(PromptBuilder.Prompt.class);
		verify(client, times(2)).generate(promptCaptor.capture());
		assertThat(promptCaptor.getAllValues().get(0).userContent())
				.contains("YÊU CẦU ĐỘ KHÓ (HARD", "NOI_DUNG_NUA_DAU_CHUONG_1_DEN_3");
		assertThat(promptCaptor.getAllValues().get(1).userContent())
				.contains("YÊU CẦU ĐỘ KHÓ (HARD", "NOI_DUNG_NUA_SAU_CHUONG_4_DEN_7");
	}

	@Test
	void passesCoveredBatch1ChaptersAsExcludedToPdfBatch2() throws Exception {
		var documentRepository = mock(vn.studyassistant.document.repository.StudyDocumentRepository.class);
		var fileStorage = mock(vn.studyassistant.document.service.FileStorageService.class);
		var geminiFileService = mock(GeminiFileService.class);
		var pdfService = new QuizGenerationService(
				rateLimit, promptBuilder, client, new AIResponseParser(new ObjectMapper()),
				new AIResponseValidator(), previewService, subjectRepository,
				documentRepository, fileStorage, geminiFileService, jdbcTemplate, 0L);

		UUID subjectId = UUID.randomUUID();
		UUID documentId = UUID.randomUUID();
		var document = new vn.studyassistant.document.entity.StudyDocument(
				subjectId, userId, "SGK Sinh học 10", "sgk.pdf", "PDF", "sgk.pdf", 1024L, "Nội dung ngắn");
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId))
				.thenReturn(Optional.of(new Subject(userId, "Sinh học 10", null)));
		when(geminiFileService.isConfigured()).thenReturn(true);
		when(documentRepository.findByIdAndUserId(documentId, userId)).thenReturn(Optional.of(document));
		when(fileStorage.read("sgk.pdf")).thenReturn(new byte[] { 1, 2, 3 });
		when(geminiFileService.getOrUploadPdf(any(), eq("sgk.pdf"), any()))
				.thenReturn(new GeminiFileService.CachedFile("https://files/abc", "application/pdf", "files/abc", Instant.now().plusSeconds(3600)));
		when(rateLimit.checkAndReserve(userId)).thenReturn(LocalDate.of(2026, 12, 28));
		String batch1 = "{\"questions\":[{\"question_text\":\"Q1?\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"explanation\":\"Vì A\",\"correct_answer\":\"A\",\"source_reference\":\"Chương 1: Thành phần hóa học\"},{\"question_text\":\"Q2?\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"explanation\":\"Vì B\",\"correct_answer\":\"B\",\"source_reference\":\"Chương 4: Chuyển hóa năng lượng\"}]}";
		String batch2 = "{\"questions\":[{\"question_text\":\"Q3?\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"explanation\":\"Vì C\",\"correct_answer\":\"C\",\"source_reference\":\"Chương 6: Sinh học vi sinh vật\"}]}";
		when(client.generateFromFile(any(), any(), any(), any())).thenReturn(batch1, batch2);
		when(previewService.create(eq(userId), eq(subjectId), eq("HARD"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		pdfService.generate(userId, new GenerateQuizRequest(
				subjectId, null, 40, GenerateQuizRequest.Difficulty.HARD, documentId, null));

		ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
		verify(client, times(2)).generateFromFile(any(), userPromptCaptor.capture(), eq("https://files/abc"), eq("application/pdf"));
		assertThat(userPromptCaptor.getAllValues().get(0)).contains("NỬA ĐẦU");
		assertThat(userPromptCaptor.getAllValues().get(1))
				.contains("CÁC CHƯƠNG ĐÃ KHAI THÁC Ở ĐỢT 1", "Chương 1", "Chương 4");
	}

	@Test
	void retriesSeverelyTruncatedBatchAndKeepsLargerValidResult() {
		GenerateQuizRequest request = new GenerateQuizRequest(
				UUID.randomUUID(), "x".repeat(200), 20, GenerateQuizRequest.Difficulty.HARD);
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Sinh học 10", null)));
		String truncated = "{\"questions\":[{\"question_text\":\"Q1?\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"explanation\":\"Vì A\",\"correct_answer\":\"A\",\"source_reference\":\"\"},{\"question_text\":\"Q2";
		when(client.generate(any())).thenReturn(truncated, jsonOf("Q1?", "Q2?", "Q3?"));
		when(previewService.create(eq(userId), eq(request.subjectId()), eq("HARD"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		service.generate(userId, request);

		verify(client, times(2)).generate(any());
		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<GeneratedQuestion>> savedCaptor = ArgumentCaptor.forClass(List.class);
		verify(previewService).create(eq(userId), eq(request.subjectId()), eq("HARD"), savedCaptor.capture());
		assertThat(savedCaptor.getValue()).hasSize(3);
	}

	@Test
	void keepsPartialValidQuestionsWhenTruncatedBatchRetryThrows() {
		GenerateQuizRequest request = new GenerateQuizRequest(
				UUID.randomUUID(), "x".repeat(200), 20, GenerateQuizRequest.Difficulty.HARD);
		LocalDate reservationDate = LocalDate.of(2026, 12, 28);
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId))
				.thenReturn(Optional.of(new Subject(userId, "Sinh học 10", null)));
		when(rateLimit.checkAndReserve(userId)).thenReturn(reservationDate);
		String truncated = "{\"questions\":[{\"question_text\":\"Giữ lại Q1?\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"explanation\":\"Vì A\",\"correct_answer\":\"A\",\"source_reference\":\"\"},{\"question_text\":\"Q2 cut";
		when(client.generate(any()))
				.thenReturn(truncated)
				.thenThrow(new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Overloaded"));
		when(previewService.create(eq(userId), eq(request.subjectId()), eq("HARD"), anyList()))
				.thenReturn(new QuizPreviewResponse(UUID.randomUUID(), Instant.now(), List.of()));

		service.generate(userId, request);

		verify(rateLimit, never()).releaseOnFailure(userId, reservationDate);
		@SuppressWarnings("unchecked")
		ArgumentCaptor<List<GeneratedQuestion>> savedCaptor = ArgumentCaptor.forClass(List.class);
		verify(previewService).create(eq(userId), eq(request.subjectId()), eq("HARD"), savedCaptor.capture());
		assertThat(savedCaptor.getValue().stream().map(GeneratedQuestion::questionText).toList())
				.containsExactly("Giữ lại Q1?");
	}

	@Test
	void extractsChapterLabelFromLessonSourceReference() {
		assertThat(QuizGenerationService.extractChapterLabel("Chương 1 - Bài 3")).isEqualTo("Chương 1");
		assertThat(QuizGenerationService.extractChapterLabel("Chương 5: Chu kì tế bào - Bài 16")).isEqualTo("Chương 5");
		assertThat(QuizGenerationService.extractChapterLabel("Chapter IV - Section 2")).isEqualTo("Chapter IV");
		assertThat(QuizGenerationService.extractChapterLabel("Chuyên đề nâng cao")).isEqualTo("Chuyên đề nâng cao");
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
