package vn.studyassistant.aigeneration.service;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.aigeneration.dto.AppendQuestionsGenerateRequest;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.aigeneration.dto.GeneratedQuestion;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.document.repository.StudyDocumentRepository;
import vn.studyassistant.document.service.FileStorageService;
import vn.studyassistant.subject.repository.SubjectRepository;

@Service
public class QuizGenerationService {
	public static final int MIN_SOURCE_LENGTH = 150;
	public static final int MAX_SOURCE_LENGTH = 60_000;
	public static final int MAX_SINGLE_BATCH = 25;
	public static final int MAX_QUESTIONS_PER_REQUEST = 60;
	public static final int MAX_TOTAL_QUESTIONS_PER_QUIZ = 300;

	private static final Logger logger = LoggerFactory.getLogger(QuizGenerationService.class);
	private final AiRateLimitService rateLimitService;
	private final PromptBuilder promptBuilder;
	private final GeminiClient geminiClient;
	private final AIResponseParser responseParser;
	private final AIResponseValidator responseValidator;
	private final QuizPreviewService previewService;
	private final SubjectRepository subjectRepository;
	private final StudyDocumentRepository documentRepository;
	private final FileStorageService fileStorageService;
	private final GeminiFileService geminiFileService;
	private final JdbcTemplate jdbcTemplate;
	private final long batchDelayMs;

	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository) {
		this(rateLimitService, promptBuilder, geminiClient, responseParser, responseValidator, previewService,
				subjectRepository, null, null, null, null, 0L);
	}

	@Autowired
	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository, StudyDocumentRepository documentRepository,
			FileStorageService fileStorageService, GeminiFileService geminiFileService,
			JdbcTemplate jdbcTemplate,
			@Value("${app.gemini.batch-delay-ms:2000}") long batchDelayMs) {
		this.rateLimitService = rateLimitService;
		this.promptBuilder = promptBuilder;
		this.geminiClient = geminiClient;
		this.responseParser = responseParser;
		this.responseValidator = responseValidator;
		this.previewService = previewService;
		this.subjectRepository = subjectRepository;
		this.documentRepository = documentRepository;
		this.fileStorageService = fileStorageService;
		this.geminiFileService = geminiFileService;
		this.jdbcTemplate = jdbcTemplate;
		this.batchDelayMs = Math.max(0L, batchDelayMs);
	}

	static List<Integer> planBatches(int totalQuestions) {
		if (totalQuestions <= MAX_SINGLE_BATCH) {
			return List.of(totalQuestions);
		}
		int first = (totalQuestions + 1) / 2;
		int second = totalQuestions - first;
		return List.of(first, second);
	}

	public QuizPreviewResponse generate(UUID userId, GenerateQuizRequest request) {
		if (request.documentId() != null && documentRepository != null && fileStorageService != null
				&& geminiFileService != null && geminiFileService.isConfigured()) {
			if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId).isEmpty()) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
			}
			StudyDocument document = documentRepository.findByIdAndUserId(request.documentId(), userId).orElse(null);
			if (document != null && "PDF".equalsIgnoreCase(document.getFileType())) {
				List<GeneratedQuestion> questions = generateQuestionsFromPdf(
						userId, document, request.numberOfQuestions(), request.difficulty().name(),
						request.focus(), List.of());
				return previewService.create(userId, request.subjectId(), request.difficulty().name(), questions);
			}
		}

		String rawText = validateSourceText(request.sourceText());
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId).isEmpty()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
		}
		List<GeneratedQuestion> questions = generateQuestionsFromText(
				userId, rawText, request.numberOfQuestions(), request.difficulty().name(), List.of());
		return previewService.create(userId, request.subjectId(), request.difficulty().name(), questions);
	}

	public QuizPreviewResponse generateForExistingQuiz(
			UUID userId,
			UUID quizId,
			AppendQuestionsGenerateRequest request) {
		if (jdbcTemplate == null) {
			throw new IllegalStateException("JdbcTemplate chưa được cấu hình");
		}
		TargetQuiz targetQuiz = findOwnedActiveQuiz(userId, quizId);
		if (targetQuiz.questionCount() >= MAX_TOTAL_QUESTIONS_PER_QUIZ) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Bộ đề đã đạt giới hạn tối đa " + MAX_TOTAL_QUESTIONS_PER_QUIZ + " câu hỏi");
		}
		int remaining = MAX_TOTAL_QUESTIONS_PER_QUIZ - targetQuiz.questionCount();
		int requestedCount = Math.min(request.numberOfQuestions(), remaining);
		List<String> existingQuestions = jdbcTemplate.queryForList(
				"SELECT content FROM questions WHERE quiz_id = ? ORDER BY order_index ASC",
				String.class, quizId);

		List<GeneratedQuestion> questions;
		if (request.documentId() != null && documentRepository != null && fileStorageService != null
				&& geminiFileService != null && geminiFileService.isConfigured()) {
			StudyDocument document = documentRepository.findByIdAndUserId(request.documentId(), userId).orElse(null);
			if (document != null && "PDF".equalsIgnoreCase(document.getFileType())) {
				questions = generateQuestionsFromPdf(
						userId, document, requestedCount, request.difficulty().name(),
						request.focus(), existingQuestions);
				return previewService.createForQuiz(userId, targetQuiz.subjectId(), quizId,
						request.difficulty().name(), questions);
			}
		}

		String rawText = validateSourceText(request.sourceText());
		questions = generateQuestionsFromText(
				userId, rawText, requestedCount, request.difficulty().name(), existingQuestions);
		return previewService.createForQuiz(userId, targetQuiz.subjectId(), quizId,
				request.difficulty().name(), questions);
	}

	private String validateSourceText(String sourceText) {
		String rawText = sourceText == null ? "" : sourceText.strip();
		int length = rawText.codePointCount(0, rawText.length());
		if (length < MIN_SOURCE_LENGTH || length > MAX_SOURCE_LENGTH) {
			throw new InvalidSourceLengthException(length);
		}
		return rawText;
	}

	private List<GeneratedQuestion> generateQuestionsFromText(
			UUID userId,
			String rawText,
			int totalQuestions,
			String difficulty,
			List<String> existingQuestionTexts) {
		boolean conciseExplanation = totalQuestions >= MAX_SINGLE_BATCH;
		return executeBatchedGeneration(
				userId,
				totalQuestions,
				existingQuestionTexts,
				(batchSize, avoidList) -> {
					PromptBuilder.Prompt prompt = promptBuilder.build(
							rawText, batchSize, difficulty, avoidList, conciseExplanation);
					return attempt -> geminiClient.generate(attempt == 0 ? prompt : promptBuilder.retry(prompt));
				});
	}

	private List<GeneratedQuestion> generateQuestionsFromPdf(
			UUID userId,
			StudyDocument document,
			int totalQuestions,
			String difficulty,
			String rawFocus,
			List<String> existingQuestionTexts) {
		final GeminiFileService.CachedFile cachedFile;
		try {
			byte[] pdfBytes = fileStorageService.read(document.getFilePath());
			cachedFile = geminiFileService.getOrUploadPdf(document.getId(), document.getFileName(), pdfBytes);
		} catch (IOException exception) {
			logger.warn("Unable to read PDF {} for quiz generation", document.getId(), exception);
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp PDF gốc trên máy chủ");
		}

		String focus = rawFocus == null ? "" : rawFocus.trim();
		boolean conciseExplanation = totalQuestions >= MAX_SINGLE_BATCH;
		return executeBatchedGeneration(
				userId,
				totalQuestions,
				existingQuestionTexts,
				(batchSize, avoidList) -> {
					String systemInstruction = promptBuilder.build(
							"Nội dung mẫu", batchSize, difficulty, List.of(), conciseExplanation).systemInstruction();
					StringBuilder userContent = new StringBuilder();
					userContent.append("Hãy tạo chính xác ").append(batchSize)
							.append(" câu hỏi trắc nghiệm bằng tiếng Việt ở độ khó ").append(difficulty)
							.append(" từ tệp PDF đính kèm (").append(document.getTitle()).append(").\n");
					if (!focus.isBlank()) {
						userContent.append("PHẠM VI ƯU TIÊN: Chỉ tập trung vào nội dung thuộc: \"").append(focus)
								.append("\". Tự tra cứu đúng các chương/bài/trang tương ứng trong toàn bộ tệp PDF.\n");
					} else {
						userContent.append("Tổng hợp trải đều các ý trọng tâm trong tệp PDF.\n");
					}
					userContent.append(promptBuilder.buildAvoidanceBlock(avoidList));
					userContent.append("Chỉ trả về JSON hợp lệ đúng schema đã yêu cầu, không thêm văn bản ngoài JSON.");
					String basePrompt = userContent.toString();
					return attempt -> {
						String promptText = attempt == 0 ? basePrompt
								: basePrompt + "\nLƯU Ý: Lần trả lời trước sai schema JSON hoặc thiếu số lượng câu hỏi. Hãy trả đúng JSON hợp lệ gồm đúng "
										+ batchSize + " câu hỏi.";
						return geminiClient.generateFromFile(
								systemInstruction,
								promptText,
								cachedFile.uri(),
								cachedFile.mimeType());
					};
				});
	}

	private List<GeneratedQuestion> executeBatchedGeneration(
			UUID userId,
			int totalQuestions,
			List<String> existingQuestionTexts,
			BatchInvokerFactory invokerFactory) {
		LocalDate reservationDate = rateLimitService.checkAndReserve(userId);
		List<Integer> batchSizes = planBatches(totalQuestions);
		Set<String> seenNormalized = new HashSet<>();
		List<String> avoidList = new ArrayList<>();
		if (existingQuestionTexts != null) {
			for (String text : existingQuestionTexts) {
				if (text != null && !text.isBlank()) {
					seenNormalized.add(AIResponseValidator.normalizeQuestionText(text));
					avoidList.add(text);
				}
			}
		}

		List<GeneratedQuestion> accumulated = new ArrayList<>();
		for (int batchIndex = 0; batchIndex < batchSizes.size(); batchIndex++) {
			if (batchIndex > 0 && batchDelayMs > 0) {
				try {
					Thread.sleep(batchDelayMs);
				} catch (InterruptedException exception) {
					Thread.currentThread().interrupt();
					logger.warn("Batch delay interrupted; returning {} accumulated questions", accumulated.size());
					break;
				}
			}
			int batchSize = batchSizes.get(batchIndex);
			BatchInvoker invoker = invokerFactory.create(batchSize, List.copyOf(avoidList));
			List<GeneratedQuestion> batchQuestions = null;
			AIResponseValidationException lastError = null;
			try {
				for (int attempt = 0; attempt < 2; attempt++) {
					try {
						String output = invoker.invoke(attempt);
						batchQuestions = responseValidator.validateAndDeduplicate(
								responseParser.parse(output), batchSize, seenNormalized);
						break;
					} catch (AIResponseValidationException exception) {
						lastError = exception;
					}
				}
			} catch (RuntimeException exception) {
				if (accumulated.isEmpty()) {
					rateLimitService.releaseOnFailure(userId, reservationDate);
					throw exception;
				}
				logger.warn("Batch {} of {} failed after {} valid questions; returning partial preview: {}",
						batchIndex + 1, batchSizes.size(), accumulated.size(), exception.getMessage());
				break;
			}

			if (batchQuestions == null) {
				if (accumulated.isEmpty()) {
					rateLimitService.releaseOnFailure(userId, reservationDate);
					throw new InvalidAIResponseException(
							lastError == null ? "Kết quả AI không hợp lệ" : lastError.getMessage());
				}
				logger.warn("Batch {} of {} returned invalid JSON after retry; returning {} accumulated questions",
						batchIndex + 1, batchSizes.size(), accumulated.size());
				break;
			}

			for (GeneratedQuestion question : batchQuestions) {
				if (accumulated.size() >= totalQuestions) {
					break;
				}
				accumulated.add(question);
				seenNormalized.add(AIResponseValidator.normalizeQuestionText(question.questionText()));
				avoidList.add(question.questionText());
			}
		}

		if (accumulated.isEmpty()) {
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw new InvalidAIResponseException("Kết quả AI không hợp lệ");
		}
		return List.copyOf(accumulated);
	}

	private TargetQuiz findOwnedActiveQuiz(UUID userId, UUID quizId) {
		try {
			return jdbcTemplate.queryForObject("""
					SELECT q.subject_id, q.question_count
					FROM quizzes q
					JOIN subjects s ON s.id = q.subject_id
					WHERE q.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
					""", (rs, row) -> new TargetQuiz(rs.getObject(1, UUID.class), rs.getInt(2)), quizId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bộ đề");
		}
	}

	@FunctionalInterface
	private interface BatchInvokerFactory {
		BatchInvoker create(int batchSize, List<String> avoidQuestions);
	}

	@FunctionalInterface
	private interface BatchInvoker {
		String invoke(int attempt);
	}

	private record TargetQuiz(UUID subjectId, int questionCount) {
	}
}
