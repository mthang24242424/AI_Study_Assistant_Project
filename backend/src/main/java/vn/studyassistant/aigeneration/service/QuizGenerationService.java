package vn.studyassistant.aigeneration.service;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
	private static final Pattern CHAPTER_PREFIX_PATTERN = Pattern.compile(
			"(?iuU)\\b((?:chương|chapter)\\s+(?:\\d+|[ivxlcdm]+))\\b");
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
				(batchIndex, totalBatches, batchSize, avoidList, avoidChapters) -> {
					String slicedText = sliceTextForBatch(rawText, batchIndex, totalBatches);
					PromptBuilder.Prompt prompt = promptBuilder.build(
							slicedText, batchSize, difficulty, avoidList, conciseExplanation);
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
		LocalDate reservationDate = rateLimitService.checkAndReserve(userId);
		try {
			return executeBatchedGenerationWithReservation(
					userId,
					reservationDate,
					totalQuestions,
					existingQuestionTexts,
					(batchIndex, totalBatches, batchSize, avoidList, avoidChapters) -> {
						String systemInstruction = promptBuilder.build(
								"Nội dung mẫu", batchSize, difficulty, List.of(), conciseExplanation).systemInstruction();
						StringBuilder userContent = new StringBuilder();
						userContent.append("Hãy tạo chính xác ").append(batchSize)
								.append(" câu hỏi trắc nghiệm bằng tiếng Việt ở độ khó ").append(difficulty)
								.append(" từ tệp PDF đính kèm (").append(document.getTitle()).append(").\n");
						if (!focus.isBlank()) {
							userContent.append("PHẠM VI ƯU TIÊN: Chỉ tập trung vào nội dung thuộc: \"").append(focus)
									.append("\". Tự tra cứu đúng các chương/bài/trang tương ứng trong toàn bộ tệp PDF.\n");
							if (totalBatches > 1) {
								userContent.append(batchIndex == 0
										? "PHÂN CHIA ĐỢT 1/2: Tập trung vào các nội dung mở đầu và cốt lõi thuộc phạm vi ưu tiên.\n"
										: "PHÂN CHIA ĐỢT 2/2: Khai thác các khía cạnh còn lại, chuyên sâu và vận dụng khác hẳn đợt 1.\n");
							}
						} else if (totalBatches > 1) {
							if (batchIndex == 0) {
								userContent.append("PHÂN CHIA PHẠM VI ĐỢT 1/2: CHỈ ra câu hỏi từ các chương ở NỬA ĐẦU tệp PDF (từ Mở đầu đến khoảng giữa sách). KHÔNG lấy câu từ nửa sau.\n");
							} else {
								userContent.append("PHÂN CHIA PHẠM VI ĐỢT 2/2: CHỈ ra câu hỏi từ các chương ở NỬA SAU tệp PDF (từ khoảng giữa sách đến hết chương cuối). Ưu tiên tối đa các chương/chủ đề CHƯA hỏi ở Đợt 1; nếu mọi chương đều đã xuất hiện, hãy khai thác bài/mục/cơ chế/góc độ KHÁC hoàn toàn với danh sách câu đã có.\n");
								if (!avoidChapters.isEmpty() && avoidChapters.size() <= 5) {
									userContent.append("CÁC CHƯƠNG ĐÃ KHAI THÁC Ở ĐỢT 1 (HÃY TRÁNH RA LẠI, ƯU TIÊN CÁC CHƯƠNG CÒN LẠI): ")
											.append(String.join("; ", avoidChapters))
											.append(".\n");
								}
							}
						} else {
							userContent.append("Tổng hợp trải đều các ý trọng tâm trong tệp PDF.\n");
						}
						userContent.append(promptBuilder.userDifficultyReminder(difficulty));
						userContent.append(promptBuilder.buildAvoidanceBlock(avoidList));
						userContent.append("Chỉ trả về JSON hợp lệ đúng schema (explanation TRƯỚC correct_answer), không thêm văn bản ngoài JSON.");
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
					},
					false);
		} catch (GeminiException exception) {
			geminiFileService.evict(document.getId());
			String extracted = document.getExtractedContent() == null ? "" : document.getExtractedContent().strip();
			int extractedLen = extracted.codePointCount(0, extracted.length());
			if (exception.getStatus() != HttpStatus.TOO_MANY_REQUESTS && extractedLen >= MIN_SOURCE_LENGTH) {
				logger.warn("PDF File API failed for document {} ({}); falling back to extracted text ({} chars)",
						document.getId(), exception.getMessage(), extractedLen);
				String boundedText = extractBoundedText(extracted, focus, MAX_SOURCE_LENGTH);
				return executeBatchedGenerationWithReservation(
						userId,
						reservationDate,
						totalQuestions,
						existingQuestionTexts,
						(batchIndex, totalBatches, batchSize, avoidList, avoidChapters) -> {
							String slicedText = sliceTextForBatch(boundedText, batchIndex, totalBatches);
							PromptBuilder.Prompt prompt = promptBuilder.build(
									slicedText, batchSize, difficulty, avoidList, conciseExplanation);
							return attempt -> geminiClient.generate(attempt == 0 ? prompt : promptBuilder.retry(prompt));
						},
						true);
			}
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw exception;
		} catch (RuntimeException exception) {
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw exception;
		}
	}

	static String sliceTextForBatch(String rawText, int batchIndex, int totalBatches) {
		if (rawText == null || totalBatches != 2 || rawText.length() < 4_000) {
			return rawText;
		}
		int mid = rawText.length() / 2;
		int splitAt = rawText.indexOf('\n', mid);
		if (splitAt < 0 || splitAt > mid + 500) {
			splitAt = rawText.indexOf(". ", mid);
		}
		if (splitAt < 0 || splitAt > mid + 500) {
			splitAt = mid;
		}
		int overlap = 300;
		if (batchIndex == 0) {
			return rawText.substring(0, Math.min(rawText.length(), splitAt + overlap)).strip();
		}
		return rawText.substring(Math.max(0, splitAt - overlap)).strip();
	}

	static String extractBoundedText(String raw, String focus, int maxChars) {
		String normalized = raw == null ? "" : raw.strip();
		if (focus != null && !focus.isBlank()) {
			String firstTopic = focus.split("[,;\\n]+")[0].trim().toLowerCase();
			if (!firstTopic.isEmpty()) {
				int matchIndex = normalized.toLowerCase().indexOf(firstTopic);
				if (matchIndex >= 0) {
					int lineStart = normalized.lastIndexOf('\n', matchIndex);
					int start = lineStart >= 0 ? lineStart + 1 : Math.max(0, matchIndex - 200);
					String focused = normalized.substring(start);
					return focused.length() <= maxChars ? focused : focused.substring(0, maxChars);
				}
			}
		}
		if (normalized.length() <= maxChars) {
			return normalized;
		}
		int part = Math.max(1000, (maxChars - 24) / 3);
		String first = normalized.substring(0, Math.min(part, normalized.length()));
		int midStart = Math.max(0, (normalized.length() / 2) - (part / 2));
		String middle = normalized.substring(midStart, Math.min(normalized.length(), midStart + part));
		int endStart = Math.max(0, normalized.length() - part);
		String last = normalized.substring(endStart);
		String combined = first + "\n\n...\n\n" + middle + "\n\n...\n\n" + last;
		return combined.length() <= maxChars ? combined : combined.substring(0, maxChars);
	}

	private List<GeneratedQuestion> executeBatchedGeneration(
			UUID userId,
			int totalQuestions,
			List<String> existingQuestionTexts,
			BatchInvokerFactory invokerFactory) {
		LocalDate reservationDate = rateLimitService.checkAndReserve(userId);
		return executeBatchedGenerationWithReservation(
				userId, reservationDate, totalQuestions, existingQuestionTexts, invokerFactory, true);
	}

	private List<GeneratedQuestion> executeBatchedGenerationWithReservation(
			UUID userId,
			LocalDate reservationDate,
			int totalQuestions,
			List<String> existingQuestionTexts,
			BatchInvokerFactory invokerFactory,
			boolean releaseOnFailure) {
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
		Set<String> coveredChapters = new LinkedHashSet<>();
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
			BatchInvoker invoker = invokerFactory.create(
					batchIndex, batchSizes.size(), batchSize, List.copyOf(avoidList), List.copyOf(coveredChapters));
			List<GeneratedQuestion> batchQuestions = null;
			AIResponseValidationException lastError = null;
			boolean stopAfterBatch = false;
			int minAcceptable = batchSize >= 10 ? (batchSize * 4) / 5 : 1;
			try {
				for (int attempt = 0; attempt < 2; attempt++) {
					try {
						String output = invoker.invoke(attempt);
						AIResponseParser.ParseResult parsed = responseParser.parseWithStatus(output);
						List<GeneratedQuestion> candidate = responseValidator.validateAndDeduplicate(
								parsed.questions(), batchSize, seenNormalized);
						if (batchQuestions == null || candidate.size() > batchQuestions.size()) {
							batchQuestions = candidate;
						}
						boolean severelyTruncated = parsed.recovered() && batchQuestions.size() < minAcceptable;
						if (!severelyTruncated) {
							break;
						}
						logger.warn("Batch {}/{} attempt {} was truncated ({}/{} valid questions); retrying",
								batchIndex + 1, batchSizes.size(), attempt + 1, batchQuestions.size(), batchSize);
					} catch (AIResponseValidationException exception) {
						logger.warn("Batch {}/{} attempt {} validation failed: {}",
								batchIndex + 1, batchSizes.size(), attempt + 1, exception.getMessage());
						lastError = exception;
					}
				}
			} catch (RuntimeException exception) {
				if (batchQuestions != null && !batchQuestions.isEmpty()) {
					logger.warn("Batch {}/{} retry failed ({}); keeping {} partial valid questions from previous attempt",
							batchIndex + 1, batchSizes.size(), exception.getMessage(), batchQuestions.size());
					stopAfterBatch = true;
				} else if (accumulated.isEmpty()) {
					if (releaseOnFailure) {
						rateLimitService.releaseOnFailure(userId, reservationDate);
					}
					throw exception;
				} else {
					logger.warn("Batch {} of {} failed after {} valid questions; returning partial preview: {}",
							batchIndex + 1, batchSizes.size(), accumulated.size(), exception.getMessage());
					break;
				}
			}

			if (batchQuestions == null) {
				if (accumulated.isEmpty()) {
					if (releaseOnFailure) {
						rateLimitService.releaseOnFailure(userId, reservationDate);
					}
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
				if (question.sourceReference() != null && !question.sourceReference().isBlank()) {
					coveredChapters.add(extractChapterLabel(question.sourceReference()));
				}
			}
			if (stopAfterBatch) {
				break;
			}
		}

		if (accumulated.isEmpty()) {
			if (releaseOnFailure) {
				rateLimitService.releaseOnFailure(userId, reservationDate);
			}
			throw new InvalidAIResponseException("Kết quả AI không hợp lệ");
		}
		return AIResponseValidator.rebalanceAnswerDistribution(List.copyOf(accumulated));
	}

	static String extractChapterLabel(String sourceReference) {
		String trimmed = sourceReference.strip();
		Matcher matcher = CHAPTER_PREFIX_PATTERN.matcher(trimmed);
		if (matcher.find()) {
			return matcher.group(1).replaceAll("\\s+", " ");
		}
		return trimmed;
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
		BatchInvoker create(
				int batchIndex,
				int totalBatches,
				int batchSize,
				List<String> avoidQuestions,
				List<String> avoidChapters);
	}

	@FunctionalInterface
	private interface BatchInvoker {
		String invoke(int attempt);
	}

	private record TargetQuiz(UUID subjectId, int questionCount) {
	}
}
