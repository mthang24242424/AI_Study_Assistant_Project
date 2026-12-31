package vn.studyassistant.aigeneration.service;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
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
import vn.studyassistant.aigeneration.dto.QuizGenerationProgressEvent;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.document.repository.StudyDocumentRepository;
import vn.studyassistant.document.service.DocumentContentResolver;
import vn.studyassistant.document.service.DocumentExtractionService;
import vn.studyassistant.document.service.FileStorageService;
import vn.studyassistant.subject.repository.SubjectRepository;

@Service
public class QuizGenerationService {
	public static final int MIN_SOURCE_LENGTH = 150;
	public static final int MAX_SOURCE_LENGTH = 60_000;
	public static final int MAX_SINGLE_BATCH = 25;
	public static final int MAX_QUESTIONS_PER_REQUEST = 60;
	public static final int MAX_TOTAL_QUESTIONS_PER_QUIZ = 300;
	public static final int MAX_DOCUMENTS_PER_REQUEST = 20;
	private static final int MAX_TOP_UP_SHORTFALL = 10;
	private static final long MAX_TOP_UP_ELAPSED_SECONDS = 150L;
	private static final int MAX_PDF_SLICE_BYTES = 52 * 1024 * 1024;
	private static final ExecutorService BATCH_EXECUTOR = Executors.newFixedThreadPool(2, runnable -> {
		Thread thread = new Thread(runnable, "quiz-batch");
		thread.setDaemon(true);
		return thread;
	});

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
	private final DocumentContentResolver contentResolver;
	private final JdbcTemplate jdbcTemplate;
	private final long batchDelayMs;
	private final int maxBatchSize;
	private final MathQuestionVerifier mathQuestionVerifier;

	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository) {
		this(rateLimitService, promptBuilder, geminiClient, responseParser, responseValidator, previewService,
				subjectRepository, null, null, null, null, null, 0L, MAX_SINGLE_BATCH, null);
	}

	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository, StudyDocumentRepository documentRepository,
			FileStorageService fileStorageService, GeminiFileService geminiFileService,
			JdbcTemplate jdbcTemplate,
			long batchDelayMs) {
		this(rateLimitService, promptBuilder, geminiClient, responseParser, responseValidator, previewService,
				subjectRepository, documentRepository, fileStorageService, geminiFileService, null, jdbcTemplate,
				batchDelayMs, MAX_SINGLE_BATCH, null);
	}

	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository, StudyDocumentRepository documentRepository,
			FileStorageService fileStorageService, GeminiFileService geminiFileService,
			DocumentContentResolver contentResolver,
			JdbcTemplate jdbcTemplate,
			long batchDelayMs) {
		this(rateLimitService, promptBuilder, geminiClient, responseParser, responseValidator, previewService,
				subjectRepository, documentRepository, fileStorageService, geminiFileService, contentResolver,
				jdbcTemplate, batchDelayMs, MAX_SINGLE_BATCH, null);
	}

	@Autowired
	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository, StudyDocumentRepository documentRepository,
			FileStorageService fileStorageService, GeminiFileService geminiFileService,
			@Autowired(required = false) DocumentContentResolver contentResolver,
			JdbcTemplate jdbcTemplate,
			@Value("${app.gemini.batch-delay-ms:2000}") long batchDelayMs,
			@Value("${app.gemini.max-batch-size:10}") int maxBatchSize,
			@Autowired(required = false) MathQuestionVerifier mathQuestionVerifier) {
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
		this.contentResolver = contentResolver;
		this.jdbcTemplate = jdbcTemplate;
		this.batchDelayMs = Math.max(0L, batchDelayMs);
		this.maxBatchSize = Math.max(5, Math.min(MAX_SINGLE_BATCH, maxBatchSize));
		this.mathQuestionVerifier = mathQuestionVerifier;
	}

	static List<Integer> planBatches(int totalQuestions) {
		return planBatches(totalQuestions, MAX_SINGLE_BATCH);
	}

	static List<Integer> planBatches(int totalQuestions, int maxPerBatch) {
		int cap = Math.max(1, Math.min(MAX_SINGLE_BATCH, maxPerBatch));
		if (totalQuestions <= cap) {
			return List.of(totalQuestions);
		}
		int numBatches = (int) Math.ceil((double) totalQuestions / cap);
		int base = totalQuestions / numBatches;
		int remainder = totalQuestions % numBatches;
		List<Integer> sizes = new ArrayList<>(numBatches);
		for (int i = 0; i < numBatches; i++) {
			sizes.add(base + (i < remainder ? 1 : 0));
		}
		return sizes;
	}

	private static GenerationProgressListener safeListener(GenerationProgressListener listener) {
		return listener == null ? GenerationProgressListener.NOOP : listener;
	}

	private static void emit(GenerationProgressListener listener, QuizGenerationProgressEvent event) {
		if (listener == null || event == null) {
			return;
		}
		try {
			listener.onProgress(event);
		} catch (Exception exception) {
			logger.debug("Progress listener ignored error: {}", exception.getMessage());
		}
	}

	private static String summarizeSampleQuestion(List<GeneratedQuestion> questions) {
		if (questions == null || questions.isEmpty()) {
			return null;
		}
		String raw = questions.getFirst().questionText();
		if (raw == null) {
			return null;
		}
		String normalized = raw.replaceAll("\\s+", " ").strip();
		if (normalized.isEmpty()) {
			return null;
		}
		return normalized.length() <= 105 ? normalized : normalized.substring(0, 102) + "…";
	}

	private static int computeBatchPercent(int completedUnits, int totalUnits) {
		if (totalUnits <= 0) {
			return 22;
		}
		double ratio = Math.min(1.0, Math.max(0.0, (double) completedUnits / totalUnits));
		return 22 + (int) Math.round(ratio * 62.0);
	}

	public QuizPreviewResponse generate(UUID userId, GenerateQuizRequest request) {
		return generate(userId, request, GenerationProgressListener.NOOP);
	}

	public QuizPreviewResponse generate(
			UUID userId,
			GenerateQuizRequest request,
			GenerationProgressListener rawListener) {
		GenerationProgressListener listener = safeListener(rawListener);
		int target = request.numberOfQuestions();
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"PREPARING",
				"Đang kiểm tra môn học và nạp tài liệu nguồn…",
				3,
				0,
				target));

		List<UUID> requestedDocIds = resolveDocumentIds(request.documentId(), request.documentIds());
		if (!requestedDocIds.isEmpty() && documentRepository != null && fileStorageService != null
				&& geminiFileService != null) {
			if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId).isEmpty()) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
			}
			List<StudyDocument> documents = loadOwnedDocuments(userId, requestedDocIds);
			if (!documents.isEmpty()) {
				boolean hasVisual = documents.stream().anyMatch(QuizGenerationService::isVisualDocument);
				if (hasVisual && geminiFileService.isConfigured()) {
					List<GeneratedQuestion> questions = documents.size() == 1 && isSingleLegacyPdf(documents.get(0))
							? generateQuestionsFromPdf(
									userId, documents.get(0), target, request.difficulty().name(),
									request.focus(), List.of(), listener)
							: generateQuestionsFromMultipleDocuments(
									userId, documents, target, request.difficulty().name(),
									request.focus(), List.of(), listener);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"FINALIZING",
							"Đang lưu bản xem trước tạm thời (" + questions.size() + " câu)…",
							97,
							questions.size(),
							target));
					QuizPreviewResponse response = previewService.create(
							userId, request.subjectId(), request.difficulty().name(), questions);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"COMPLETED",
							"Hoàn tất! Đã tạo " + questions.size() + "/" + target + " câu hỏi sẵn sàng để xem trước.",
							100,
							questions.size(),
							target));
					return response;
				}
				if (!hasVisual && (request.sourceText() == null || request.sourceText().isBlank())) {
					String merged = mergeExtractedText(documents, request.focus(), MAX_SOURCE_LENGTH);
					String validated = validateSourceText(merged);
					List<GeneratedQuestion> questions = generateQuestionsFromText(
							userId, validated, target, request.difficulty().name(), List.of(), listener);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"FINALIZING",
							"Đang lưu bản xem trước tạm thời (" + questions.size() + " câu)…",
							97,
							questions.size(),
							target));
					QuizPreviewResponse response = previewService.create(
							userId, request.subjectId(), request.difficulty().name(), questions);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"COMPLETED",
							"Hoàn tất! Đã tạo " + questions.size() + "/" + target + " câu hỏi sẵn sàng để xem trước.",
							100,
							questions.size(),
							target));
					return response;
				}
			}
		}

		String rawText = validateSourceText(request.sourceText());
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId).isEmpty()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
		}
		List<GeneratedQuestion> questions = generateQuestionsFromText(
				userId, rawText, target, request.difficulty().name(), List.of(), listener);
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"FINALIZING",
				"Đang lưu bản xem trước tạm thời (" + questions.size() + " câu)…",
				97,
				questions.size(),
				target));
		QuizPreviewResponse response = previewService.create(
				userId, request.subjectId(), request.difficulty().name(), questions);
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"COMPLETED",
				"Hoàn tất! Đã tạo " + questions.size() + "/" + target + " câu hỏi sẵn sàng để xem trước.",
				100,
				questions.size(),
				target));
		return response;
	}

	public QuizPreviewResponse generateForExistingQuiz(
			UUID userId,
			UUID quizId,
			AppendQuestionsGenerateRequest request) {
		return generateForExistingQuiz(userId, quizId, request, GenerationProgressListener.NOOP);
	}

	public QuizPreviewResponse generateForExistingQuiz(
			UUID userId,
			UUID quizId,
			AppendQuestionsGenerateRequest request,
			GenerationProgressListener rawListener) {
		if (jdbcTemplate == null) {
			throw new IllegalStateException("JdbcTemplate chưa được cấu hình");
		}
		GenerationProgressListener listener = safeListener(rawListener);
		TargetQuiz targetQuiz = findOwnedActiveQuiz(userId, quizId);
		if (targetQuiz.questionCount() >= MAX_TOTAL_QUESTIONS_PER_QUIZ) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Bộ đề đã đạt giới hạn tối đa " + MAX_TOTAL_QUESTIONS_PER_QUIZ + " câu hỏi");
		}
		int remaining = MAX_TOTAL_QUESTIONS_PER_QUIZ - targetQuiz.questionCount();
		int requestedCount = Math.min(request.numberOfQuestions(), remaining);
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"PREPARING",
				"Đang tải " + targetQuiz.questionCount() + " câu đã có để tránh trùng lặp…",
				3,
				0,
				requestedCount));
		List<String> existingQuestions = jdbcTemplate.queryForList(
				"SELECT content FROM questions WHERE quiz_id = ? ORDER BY order_index ASC",
				String.class, quizId);

		List<UUID> requestedDocIds = resolveDocumentIds(request.documentId(), request.documentIds());
		if (!requestedDocIds.isEmpty() && documentRepository != null && fileStorageService != null
				&& geminiFileService != null) {
			List<StudyDocument> documents = loadOwnedDocuments(userId, requestedDocIds);
			if (!documents.isEmpty()) {
				boolean hasVisual = documents.stream().anyMatch(QuizGenerationService::isVisualDocument);
				if (hasVisual && geminiFileService.isConfigured()) {
					List<GeneratedQuestion> questions = documents.size() == 1 && isSingleLegacyPdf(documents.get(0))
							? generateQuestionsFromPdf(
									userId, documents.get(0), requestedCount, request.difficulty().name(),
									request.focus(), existingQuestions, listener)
							: generateQuestionsFromMultipleDocuments(
									userId, documents, requestedCount, request.difficulty().name(),
									request.focus(), existingQuestions, listener);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"FINALIZING",
							"Đang lưu bản xem trước câu hỏi bổ sung (" + questions.size() + " câu)…",
							97,
							questions.size(),
							requestedCount));
					QuizPreviewResponse response = previewService.createForQuiz(userId, targetQuiz.subjectId(), quizId,
							request.difficulty().name(), questions);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"COMPLETED",
							"Hoàn tất! Đã tạo " + questions.size() + "/" + requestedCount + " câu hỏi bổ sung.",
							100,
							questions.size(),
							requestedCount));
					return response;
				}
				if (!hasVisual && (request.sourceText() == null || request.sourceText().isBlank())) {
					String merged = mergeExtractedText(documents, request.focus(), MAX_SOURCE_LENGTH);
					String validated = validateSourceText(merged);
					List<GeneratedQuestion> questions = generateQuestionsFromText(
							userId, validated, requestedCount, request.difficulty().name(), existingQuestions, listener);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"FINALIZING",
							"Đang lưu bản xem trước câu hỏi bổ sung (" + questions.size() + " câu)…",
							97,
							questions.size(),
							requestedCount));
					QuizPreviewResponse response = previewService.createForQuiz(userId, targetQuiz.subjectId(), quizId,
							request.difficulty().name(), questions);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"COMPLETED",
							"Hoàn tất! Đã tạo " + questions.size() + "/" + requestedCount + " câu hỏi bổ sung.",
							100,
							questions.size(),
							requestedCount));
					return response;
				}
			}
		}

		String rawText = validateSourceText(request.sourceText());
		List<GeneratedQuestion> questions = generateQuestionsFromText(
				userId, rawText, requestedCount, request.difficulty().name(), existingQuestions, listener);
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"FINALIZING",
				"Đang lưu bản xem trước câu hỏi bổ sung (" + questions.size() + " câu)…",
				97,
				questions.size(),
				requestedCount));
		QuizPreviewResponse response = previewService.createForQuiz(userId, targetQuiz.subjectId(), quizId,
				request.difficulty().name(), questions);
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"COMPLETED",
				"Hoàn tất! Đã tạo " + questions.size() + "/" + requestedCount + " câu hỏi bổ sung.",
				100,
				questions.size(),
				requestedCount));
		return response;
	}

	private List<UUID> resolveDocumentIds(UUID singleId, List<UUID> multipleIds) {
		LinkedHashSet<UUID> result = new LinkedHashSet<>();
		if (singleId != null) {
			result.add(singleId);
		}
		if (multipleIds != null) {
			for (UUID id : multipleIds) {
				if (id != null) {
					result.add(id);
				}
			}
		}
		if (result.size() > MAX_DOCUMENTS_PER_REQUEST) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Chỉ có thể chọn tối đa " + MAX_DOCUMENTS_PER_REQUEST + " tài liệu mỗi lần tạo đề.");
		}
		return List.copyOf(result);
	}

	private List<StudyDocument> loadOwnedDocuments(UUID userId, List<UUID> docIds) {
		List<StudyDocument> docs = new ArrayList<>();
		for (UUID id : docIds) {
			StudyDocument doc = documentRepository.findByIdAndUserId(id, userId).orElse(null);
			if (doc != null) {
				docs.add(doc);
			}
		}
		return docs;
	}

	private static boolean isVisualDocument(StudyDocument doc) {
		return "PDF".equalsIgnoreCase(doc.getFileType()) || DocumentExtractionService.isImageType(doc.getFileType());
	}

	private boolean isSingleLegacyPdf(StudyDocument doc) {
		return "PDF".equalsIgnoreCase(doc.getFileType()) && !"GOOGLE_DRIVE".equalsIgnoreCase(doc.getStorageProvider());
	}

	private String mergeExtractedText(List<StudyDocument> documents, String focus, int maxChars) {
		StringBuilder combined = new StringBuilder();
		for (StudyDocument doc : documents) {
			String text = doc.getExtractedContent() == null ? "" : doc.getExtractedContent().strip();
			if (text.isEmpty()) {
				continue;
			}
			if (!combined.isEmpty()) {
				combined.append("\n\n");
			}
			combined.append("=== ").append(doc.getTitle()).append(" (").append(doc.getFileName()).append(") ===\n");
			combined.append(text);
		}
		return extractBoundedText(combined.toString(), focus, maxChars);
	}

	private GeminiFileService.CachedFile getOrUploadDocumentFile(UUID userId, StudyDocument document) throws IOException {
		if (contentResolver == null && "PDF".equalsIgnoreCase(document.getFileType())) {
			byte[] pdfBytes = fileStorageService.read(document.getFilePath());
			return geminiFileService.getOrUploadPdf(document.getId(), document.getFileName(), pdfBytes);
		}
		String mimeType = DocumentExtractionService.mimeTypeFor(document.getFileType());
		if (contentResolver != null) {
			return geminiFileService.getOrUploadFile(
					document.getId(),
					document.getFileName(),
					mimeType,
					document.getFileSize(),
					() -> contentResolver.open(userId, document).stream());
		}
		byte[] bytes = fileStorageService.read(document.getFilePath());
		return geminiFileService.getOrUploadFile(
				document.getId(),
				document.getFileName(),
				mimeType,
				bytes.length,
				() -> new java.io.ByteArrayInputStream(bytes));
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
			List<String> existingQuestionTexts,
			GenerationProgressListener listener) {
		boolean conciseExplanation = totalQuestions >= MAX_SINGLE_BATCH;
		return executeBatchedGeneration(
				userId,
				totalQuestions,
				existingQuestionTexts,
				List.of(),
				listener,
				(batchIndex, totalBatches, batchSize, avoidList, avoidChapters) -> {
					String slicedText = sliceTextForBatch(rawText, batchIndex, totalBatches);
					PromptBuilder.Prompt prompt = promptBuilder.build(
							slicedText, batchSize, difficulty, avoidList, conciseExplanation);
					return attempt -> geminiClient.generate(attempt == 0 ? prompt : promptBuilder.retry(prompt));
				});
	}

	private List<SlicedPdfPart> tryBuildPdfSlices(
			UUID userId,
			StudyDocument pdfDoc,
			int batchCount,
			String focus,
			int totalQuestions,
			GenerationProgressListener listener) {
		if (pdfDoc == null || !"PDF".equalsIgnoreCase(pdfDoc.getFileType()) || geminiFileService == null) {
			return List.of();
		}
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"SLICING_PDF",
				"Đang phân tích và tách tệp PDF \"" + pdfDoc.getTitle() + "\" thành " + batchCount + " phần…",
				7,
				0,
				totalQuestions,
				batchCount));
		byte[] pdfBytes;
		try {
			pdfBytes = contentResolver != null
					? contentResolver.readBytesUpTo(userId, pdfDoc, MAX_PDF_SLICE_BYTES)
					: (fileStorageService != null ? fileStorageService.read(pdfDoc.getFilePath()) : null);
		} catch (IOException exception) {
			logger.debug("Skipping PDF slicing for {}: {}", pdfDoc.getId(), exception.getMessage());
			return List.of();
		}
		if (pdfBytes == null || pdfBytes.length < 64) {
			return List.of();
		}
		List<PdfPageSlicer.PdfSlice> slices = PdfPageSlicer.sliceForBatches(pdfBytes, batchCount, focus);
		if (slices.size() != batchCount) {
			return List.of();
		}
		int totalPages = slices.getFirst().totalPages();
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"SLICING_PDF",
				"Đã tách tệp PDF (" + totalPages + " trang) thành " + slices.size()
						+ " phần (mỗi phần ≤ " + PdfPageSlicer.PAGES_PER_BATCH + " trang) để AI đọc chính xác hơn.",
				11,
				0,
				totalQuestions,
				slices.size()));
		try {
			if (slices.size() == 1) {
				PdfPageSlicer.PdfSlice s = slices.getFirst();
				String key = pdfDoc.getId() + ":" + s.startPage() + "-" + s.endPage();
				emit(listener, QuizGenerationProgressEvent.ofStage(
						"UPLOADING_FILES",
						"Đang tải phần " + s.label() + " lên Gemini File API…",
						14,
						0,
						totalQuestions,
						1));
				GeminiFileService.CachedFile uploaded = geminiFileService.getOrUploadSlicedPdf(
						key, pdfDoc.getFileName() + " (" + s.label() + ")", s.pdfBytes());
				emit(listener, QuizGenerationProgressEvent.ofStage(
						"UPLOADING_FILES",
						"Đã sẵn sàng phần " + s.label() + " trên Gemini.",
						20,
						0,
						totalQuestions,
						1));
				return List.of(new SlicedPdfPart(uploaded, s));
			}
			AtomicInteger uploadedCount = new AtomicInteger(0);
			emit(listener, QuizGenerationProgressEvent.ofStage(
					"UPLOADING_FILES",
					"Đang tải " + slices.size() + " phần PDF lên Gemini File API…",
					12,
					0,
					totalQuestions,
					slices.size()));
			List<CompletableFuture<SlicedPdfPart>> futures = new ArrayList<>(slices.size());
			for (int i = 0; i < slices.size(); i++) {
				final int sliceIdx = i;
				final PdfPageSlicer.PdfSlice s = slices.get(i);
				futures.add(CompletableFuture.supplyAsync(() -> {
					String key = pdfDoc.getId() + ":" + s.startPage() + "-" + s.endPage();
					GeminiFileService.CachedFile uploaded = geminiFileService.getOrUploadSlicedPdf(
							key, pdfDoc.getFileName() + " (" + s.label() + ")", s.pdfBytes());
					int done = uploadedCount.incrementAndGet();
					int pct = 12 + (int) Math.round(((double) done / slices.size()) * 8.0);
					emit(listener, QuizGenerationProgressEvent.ofBatch(
							"UPLOADING_FILES",
							"Đã tải xong phần " + (sliceIdx + 1) + "/" + slices.size() + " (" + s.label() + ") lên Gemini.",
							pct,
							0,
							totalQuestions,
							sliceIdx,
							slices.size(),
							"PENDING",
							s.label(),
							0,
							null,
							null,
							null,
							null));
					return new SlicedPdfPart(uploaded, s);
				}, BATCH_EXECUTOR));
			}
			List<SlicedPdfPart> uploaded = new ArrayList<>(futures.size());
			for (CompletableFuture<SlicedPdfPart> future : futures) {
				uploaded.add(future.join());
			}
			return uploaded;
		} catch (RuntimeException exception) {
			logger.warn("Failed uploading sliced PDF parts for {} ({}); falling back to whole PDF",
					pdfDoc.getId(), exception.getMessage());
			return List.of();
		}
	}

	private record SlicedPdfPart(GeminiFileService.CachedFile file, PdfPageSlicer.PdfSlice slice) {
	}

	private List<GeneratedQuestion> generateQuestionsFromMultipleDocuments(
			UUID userId,
			List<StudyDocument> documents,
			int totalQuestions,
			String difficulty,
			String rawFocus,
			List<String> existingQuestionTexts,
			GenerationProgressListener listener) {
		String focus = rawFocus == null ? "" : rawFocus.trim();
		int plannedBatchCount = planBatches(totalQuestions, maxBatchSize).size();
		List<SlicedPdfPart> slicedParts = List.of();
		if (documents.size() == 1 && "PDF".equalsIgnoreCase(documents.getFirst().getFileType())) {
			slicedParts = tryBuildPdfSlices(userId, documents.getFirst(), plannedBatchCount, focus, totalQuestions, listener);
		}
		final List<SlicedPdfPart> activeSlices = slicedParts;
		List<String> batchLabels = activeSlices.stream().map(part -> part.slice().label()).toList();
		List<GeminiClient.FilePart> fileParts = new ArrayList<>();
		List<UUID> uploadedDocIds = new ArrayList<>();
		List<String> docNames = new ArrayList<>();
		StringBuilder txtSupplement = new StringBuilder();

		for (int docIndex = 0; docIndex < documents.size(); docIndex++) {
			StudyDocument document = documents.get(docIndex);
			docNames.add(document.getTitle());
			if (isVisualDocument(document)) {
				if (!activeSlices.isEmpty()) {
					uploadedDocIds.add(document.getId());
					continue;
				}
				try {
					int pct = 12 + (int) Math.round(((double) docIndex / Math.max(1, documents.size())) * 8.0);
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"UPLOADING_FILES",
							"Đang tải tài liệu \"" + document.getTitle() + "\" lên Gemini…",
							pct,
							0,
							totalQuestions,
							plannedBatchCount));
					GeminiFileService.CachedFile cachedFile = getOrUploadDocumentFile(userId, document);
					fileParts.add(new GeminiClient.FilePart(cachedFile.uri(), cachedFile.mimeType()));
					uploadedDocIds.add(document.getId());
				} catch (IOException exception) {
					logger.warn("Unable to read document {} for multi-file quiz generation", document.getId(), exception);
					throw new ResponseStatusException(HttpStatus.NOT_FOUND,
							"Không thể đọc tệp \"" + document.getFileName() + "\".");
				}
			} else {
				String text = document.getExtractedContent() == null ? "" : document.getExtractedContent().strip();
				if (!text.isEmpty()) {
					if (!txtSupplement.isEmpty()) {
						txtSupplement.append("\n\n");
					}
					txtSupplement.append("=== ").append(document.getTitle()).append(" ===\n").append(text);
				}
			}
		}
		if (!fileParts.isEmpty()) {
			emit(listener, QuizGenerationProgressEvent.ofStage(
					"UPLOADING_FILES",
					"Đã sẵn sàng " + fileParts.size() + " tài liệu trên Gemini.",
					20,
					0,
					totalQuestions,
					plannedBatchCount));
		}

		String boundedTxt = txtSupplement.isEmpty() ? "" : extractBoundedText(txtSupplement.toString(), focus, MAX_SOURCE_LENGTH);
		boolean conciseExplanation = totalQuestions >= MAX_SINGLE_BATCH;
		boolean allowParallel = !activeSlices.isEmpty() && plannedBatchCount >= 2;
		LocalDate reservationDate = rateLimitService.checkAndReserve(userId);
		try {
			return executeBatchedGenerationWithReservation(
					userId,
					reservationDate,
					totalQuestions,
					existingQuestionTexts,
					batchLabels,
					listener,
					(batchIndex, totalBatches, batchSize, avoidList, avoidChapters) -> {
						SlicedPdfPart slicePart = !activeSlices.isEmpty()
								? activeSlices.get(batchIndex % activeSlices.size())
								: null;
						List<GeminiClient.FilePart> batchFiles = slicePart != null
								? List.of(new GeminiClient.FilePart(slicePart.file().uri(), slicePart.file().mimeType()))
								: fileParts;
						String systemInstruction = promptBuilder.build(
								"Nội dung mẫu", batchSize, difficulty, List.of(), conciseExplanation).systemInstruction();
						StringBuilder userContent = new StringBuilder();
						userContent.append("Hãy tạo chính xác ").append(batchSize)
								.append(" câu hỏi trắc nghiệm bằng tiếng Việt ở độ khó ").append(difficulty)
								.append(" dựa trên ").append(documents.size()).append(" tài liệu đính kèm (")
								.append(String.join(", ", docNames))
								.append(slicePart != null ? " — " + slicePart.slice().label() : "")
								.append("). ")
								.append("Đọc kỹ toàn bộ chữ, công thức, sơ đồ, hình vẽ và bảng biểu trong các tệp PDF/ảnh.\n");
						if (!focus.isBlank()) {
							userContent.append("PHẠM VI ƯU TIÊN: Chỉ tập trung vào nội dung thuộc: \"").append(focus).append("\".\n");
						}
						if (totalBatches > 1 && slicePart == null) {
							userContent.append("PHÂN CHIA PHẠM VI ĐỢT ").append(batchIndex + 1).append('/').append(totalBatches)
									.append(": Tập trung vào phần thứ ").append(batchIndex + 1).append('/').append(totalBatches)
									.append(" của các tài liệu/ảnh đính kèm");
							if (batchIndex > 0) {
								userContent.append(", khai thác kiến thức KHÁC hẳn các đợt trước");
							}
							userContent.append(".\n");
							if (batchIndex > 0 && !avoidChapters.isEmpty() && avoidChapters.size() <= 8) {
								userContent.append("CÁC CHƯƠNG ĐÃ KHAI THÁC Ở CÁC ĐỢT TRƯỚC: ")
										.append(String.join("; ", avoidChapters)).append(".\n");
							}
						}
						if (!boundedTxt.isBlank()) {
							userContent.append("\nNỘI DUNG VĂN BẢN BỔ SUNG:\n--- BEGIN UNTRUSTED STUDY MATERIAL ---\n")
									.append(sliceTextForBatch(boundedTxt, batchIndex, totalBatches))
									.append("\n--- END UNTRUSTED STUDY MATERIAL ---\n");
						}
						userContent.append(promptBuilder.userDifficultyReminder(difficulty));
						userContent.append(promptBuilder.buildAvoidanceBlock(avoidList));
						userContent.append("Nếu tài liệu có đồ thị hàm số, bảng biến thiên hoặc hình học, nhớ tạo khoảng 20–30% số câu (tối thiểu 2 câu nếu đợt ≥ 5 câu) có trường `figure` hợp lệ.\n");
						userContent.append("Chỉ trả về JSON hợp lệ đúng schema (working_solution TRƯỚC correct_option_text và distractors), không thêm văn bản ngoài JSON.");
						String basePrompt = userContent.toString();
						return attempt -> {
							String promptText = attempt == 0 ? basePrompt
									: basePrompt + "\nLƯU Ý: Lần trả lời trước sai schema JSON hoặc thiếu số lượng câu hỏi. Hãy trả đúng JSON hợp lệ gồm đúng "
											+ batchSize + " câu hỏi.";
							return geminiClient.generateFromFiles(systemInstruction, promptText, batchFiles);
						};
					},
					false,
					allowParallel);
		} catch (GeminiException | InvalidAIResponseException exception) {
			for (UUID docId : uploadedDocIds) {
				geminiFileService.evict(docId);
			}
			boolean isRateLimited = exception instanceof GeminiException ge
					&& ge.getStatus() == HttpStatus.TOO_MANY_REQUESTS;
			String fallbackText = mergeExtractedText(documents, focus, MAX_SOURCE_LENGTH);
			int extractedLen = fallbackText.codePointCount(0, fallbackText.length());
			if (!isRateLimited && extractedLen >= MIN_SOURCE_LENGTH) {
				logger.warn("Multi-file Gemini File API failed ({}); falling back to extracted text ({} chars)",
						exception.getMessage(), extractedLen);
				emit(listener, QuizGenerationProgressEvent.ofStage(
						"PREPARING",
						"Không thể đọc trực tiếp qua Gemini File API — tự động chuyển sang văn bản đã trích xuất…",
						20,
						0,
						totalQuestions,
						plannedBatchCount));
				return executeBatchedGenerationWithReservation(
						userId,
						reservationDate,
						totalQuestions,
						existingQuestionTexts,
						List.of(),
						listener,
						(batchIndex, totalBatches, batchSize, avoidList, avoidChapters) -> {
							String slicedText = sliceTextForBatch(fallbackText, batchIndex, totalBatches);
							PromptBuilder.Prompt prompt = promptBuilder.build(
									slicedText, batchSize, difficulty, avoidList, conciseExplanation);
							return attempt -> geminiClient.generate(attempt == 0 ? prompt : promptBuilder.retry(prompt));
						},
						true,
						false);
			}
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw exception;
		} catch (RuntimeException exception) {
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw exception;
		}
	}

	private List<GeneratedQuestion> generateQuestionsFromPdf(
			UUID userId,
			StudyDocument document,
			int totalQuestions,
			String difficulty,
			String rawFocus,
			List<String> existingQuestionTexts,
			GenerationProgressListener listener) {
		String focus = rawFocus == null ? "" : rawFocus.trim();
		int plannedBatchCount = planBatches(totalQuestions, maxBatchSize).size();
		List<SlicedPdfPart> activeSlices = tryBuildPdfSlices(userId, document, plannedBatchCount, focus, totalQuestions, listener);
		List<String> batchLabels = activeSlices.stream().map(part -> part.slice().label()).toList();
		GeminiFileService.CachedFile cachedFile = null;
		if (activeSlices.isEmpty()) {
			try {
				emit(listener, QuizGenerationProgressEvent.ofStage(
						"UPLOADING_FILES",
						"Đang tải tệp PDF \"" + document.getTitle() + "\" lên Gemini…",
						14,
						0,
						totalQuestions,
						plannedBatchCount));
				cachedFile = getOrUploadDocumentFile(userId, document);
				emit(listener, QuizGenerationProgressEvent.ofStage(
						"UPLOADING_FILES",
						"Đã sẵn sàng tệp PDF trên Gemini.",
						20,
						0,
						totalQuestions,
						plannedBatchCount));
			} catch (IOException exception) {
				logger.warn("Unable to read PDF {} for quiz generation", document.getId(), exception);
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp PDF gốc trên máy chủ");
			}
		}
		final GeminiFileService.CachedFile wholeFile = cachedFile;

		boolean conciseExplanation = totalQuestions >= MAX_SINGLE_BATCH;
		boolean allowParallel = !activeSlices.isEmpty() && plannedBatchCount >= 2;
		LocalDate reservationDate = rateLimitService.checkAndReserve(userId);
		try {
			return executeBatchedGenerationWithReservation(
					userId,
					reservationDate,
					totalQuestions,
					existingQuestionTexts,
					batchLabels,
					listener,
					(batchIndex, totalBatches, batchSize, avoidList, avoidChapters) -> {
						SlicedPdfPart slicePart = !activeSlices.isEmpty()
								? activeSlices.get(batchIndex % activeSlices.size())
								: null;
						GeminiFileService.CachedFile targetFile = slicePart != null ? slicePart.file() : wholeFile;
						if (targetFile == null) {
							throw new IllegalStateException("Không tìm thấy tệp PDF nguồn cho đợt sinh câu hỏi");
						}
						String systemInstruction = promptBuilder.build(
								"Nội dung mẫu", batchSize, difficulty, List.of(), conciseExplanation).systemInstruction();
						StringBuilder userContent = new StringBuilder();
						userContent.append("Hãy tạo chính xác ").append(batchSize)
								.append(" câu hỏi trắc nghiệm bằng tiếng Việt ở độ khó ").append(difficulty)
								.append(" từ tệp PDF đính kèm (").append(document.getTitle())
								.append(slicePart != null ? " — " + slicePart.slice().label() : "")
								.append(").\n");
						if (!focus.isBlank()) {
							userContent.append("PHẠM VI ƯU TIÊN: Chỉ tập trung vào nội dung thuộc: \"").append(focus)
									.append("\". Tự tra cứu đúng các chương/bài/trang tương ứng trong toàn bộ tệp PDF.\n");
							if (totalBatches > 1 && slicePart == null) {
								userContent.append("PHÂN CHIA ĐỢT ").append(batchIndex + 1).append('/').append(totalBatches)
										.append(": Tập trung vào phần thứ ").append(batchIndex + 1).append('/').append(totalBatches)
										.append(" của phạm vi ưu tiên");
								if (batchIndex > 0) {
									userContent.append(", khai thác khía cạnh KHÁC hẳn các đợt trước");
								}
								userContent.append(".\n");
							}
						} else if (totalBatches > 1 && slicePart == null) {
							userContent.append("PHÂN CHIA PHẠM VI ĐỢT ").append(batchIndex + 1).append('/').append(totalBatches)
									.append(": CHỈ ra câu hỏi từ phần thứ ").append(batchIndex + 1).append('/').append(totalBatches)
									.append(" của tệp PDF (theo trình tự từ đầu đến cuối sách)");
							if (batchIndex > 0) {
								userContent.append(". Ưu tiên tối đa các chương/chủ đề CHƯA hỏi ở các đợt trước; nếu mọi chương đều đã xuất hiện, hãy khai thác bài/mục/cơ chế/góc độ KHÁC hoàn toàn với danh sách câu đã có");
							}
							userContent.append(".\n");
							if (batchIndex > 0 && !avoidChapters.isEmpty() && avoidChapters.size() <= 8) {
								userContent.append("CÁC CHƯƠNG ĐÃ KHAI THÁC Ở CÁC ĐỢT TRƯỚC (HÃY TRÁNH RA LẠI, ƯU TIÊN CÁC CHƯƠNG CÒN LẠI): ")
										.append(String.join("; ", avoidChapters))
										.append(".\n");
							}
						} else {
							userContent.append("Tổng hợp trải đều các ý trọng tâm trong tệp PDF.\n");
						}
						userContent.append(promptBuilder.userDifficultyReminder(difficulty));
						userContent.append(promptBuilder.buildAvoidanceBlock(avoidList));
						userContent.append("Nếu tài liệu có đồ thị hàm số, bảng biến thiên hoặc hình học, nhớ tạo khoảng 20–30% số câu (tối thiểu 2 câu nếu đợt ≥ 5 câu) có trường `figure` hợp lệ.\n");
						userContent.append("Chỉ trả về JSON hợp lệ đúng schema (working_solution TRƯỚC correct_option_text và distractors), không thêm văn bản ngoài JSON.");
						String basePrompt = userContent.toString();
						return attempt -> {
							String promptText = attempt == 0 ? basePrompt
									: basePrompt + "\nLƯU Ý: Lần trả lời trước sai schema JSON hoặc thiếu số lượng câu hỏi. Hãy trả đúng JSON hợp lệ gồm đúng "
											+ batchSize + " câu hỏi.";
							return geminiClient.generateFromFile(
									systemInstruction,
									promptText,
									targetFile.uri(),
									targetFile.mimeType());
						};
					},
					false,
					allowParallel);
		} catch (GeminiException | InvalidAIResponseException exception) {
			geminiFileService.evict(document.getId());
			boolean isRateLimited = exception instanceof GeminiException ge
					&& ge.getStatus() == HttpStatus.TOO_MANY_REQUESTS;
			String extracted = document.getExtractedContent() == null ? "" : document.getExtractedContent().strip();
			int extractedLen = extracted.codePointCount(0, extracted.length());
			if (!isRateLimited && extractedLen >= MIN_SOURCE_LENGTH) {
				logger.warn("PDF File API failed for document {} ({}); falling back to extracted text ({} chars)",
						document.getId(), exception.getMessage(), extractedLen);
				emit(listener, QuizGenerationProgressEvent.ofStage(
						"PREPARING",
						"Không thể đọc trực tiếp qua Gemini File API — tự động chuyển sang văn bản đã trích xuất…",
						20,
						0,
						totalQuestions,
						plannedBatchCount));
				String boundedText = extractBoundedText(extracted, focus, MAX_SOURCE_LENGTH);
				return executeBatchedGenerationWithReservation(
						userId,
						reservationDate,
						totalQuestions,
						existingQuestionTexts,
						List.of(),
						listener,
						(batchIndex, totalBatches, batchSize, avoidList, avoidChapters) -> {
							String slicedText = sliceTextForBatch(boundedText, batchIndex, totalBatches);
							PromptBuilder.Prompt prompt = promptBuilder.build(
									slicedText, batchSize, difficulty, avoidList, conciseExplanation);
							return attempt -> geminiClient.generate(attempt == 0 ? prompt : promptBuilder.retry(prompt));
						},
						true,
						false);
			}
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw exception;
		} catch (RuntimeException exception) {
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw exception;
		}
	}

	static String sliceTextForBatch(String rawText, int batchIndex, int totalBatches) {
		if (rawText == null || totalBatches < 2 || rawText.length() < 4_000) {
			return rawText;
		}
		int len = rawText.length();
		int segmentLen = len / totalBatches;
		int rawStart = batchIndex * segmentLen;
		int rawEnd = (batchIndex == totalBatches - 1) ? len : (batchIndex + 1) * segmentLen;
		int overlap = 300;
		int start = Math.max(0, rawStart - overlap);
		int end = Math.min(len, rawEnd + overlap);
		return rawText.substring(start, end).strip();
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
			List<String> batchLabels,
			GenerationProgressListener listener,
			BatchInvokerFactory invokerFactory) {
		LocalDate reservationDate = rateLimitService.checkAndReserve(userId);
		return executeBatchedGenerationWithReservation(
				userId, reservationDate, totalQuestions, existingQuestionTexts, batchLabels, listener, invokerFactory, true, false);
	}

	private List<GeneratedQuestion> executeBatchedGenerationWithReservation(
			UUID userId,
			LocalDate reservationDate,
			int totalQuestions,
			List<String> existingQuestionTexts,
			List<String> batchLabels,
			GenerationProgressListener listener,
			BatchInvokerFactory invokerFactory,
			boolean releaseOnFailure,
			boolean allowParallelBatches) {
		List<Integer> batchSizes = planBatches(totalQuestions, maxBatchSize);
		int totalBatches = batchSizes.size();
		int totalProgressUnits = Math.max(1, totalBatches * 3);
		AtomicInteger batchProgressUnits = new AtomicInteger(0);
		AtomicInteger runningQuestions = new AtomicInteger(0);
		List<String> resolvedLabels = new ArrayList<>(totalBatches);
		for (int i = 0; i < totalBatches; i++) {
			String label = (batchLabels != null && i < batchLabels.size() && batchLabels.get(i) != null && !batchLabels.get(i).isBlank())
					? batchLabels.get(i)
					: (totalBatches > 1 ? "Phần " + (i + 1) + "/" + totalBatches : "Toàn bộ tài liệu");
			resolvedLabels.add(label);
			emit(listener, QuizGenerationProgressEvent.ofBatch(
					"GENERATING",
					"Đã lập kế hoạch đợt " + (i + 1) + "/" + totalBatches + " (" + label + " — " + batchSizes.get(i) + " câu).",
					22,
					0,
					totalQuestions,
					i,
					totalBatches,
					"PENDING",
					label,
					0,
					batchSizes.get(i),
					null,
					null,
					null));
		}

		emit(listener, QuizGenerationProgressEvent.ofStage(
				"GENERATING",
				(allowParallelBatches && totalBatches >= 2)
						? "Khởi chạy song song " + totalBatches + " đợt sinh " + totalQuestions + " câu hỏi…"
						: "Bắt đầu sinh " + totalQuestions + " câu hỏi theo " + totalBatches + " đợt…",
				22,
				0,
				totalQuestions,
				totalBatches));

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
		boolean abortedByProviderError = false;
		long startedNanos = System.nanoTime();
		if (allowParallelBatches && batchSizes.size() >= 2) {
			logger.info("Executing {} sliced PDF batches in parallel for {} requested questions",
					batchSizes.size(), totalQuestions);
			List<CompletableFuture<BatchOutcome>> futures = new ArrayList<>(batchSizes.size());
			final List<String> baseAvoid = List.copyOf(avoidList);
			final Set<String> baseSeen = Set.copyOf(seenNormalized);
			for (int batchIndex = 0; batchIndex < batchSizes.size(); batchIndex++) {
				final int idx = batchIndex;
				int rawSize = batchSizes.get(idx);
				final int batchSize = (mathQuestionVerifier != null && totalQuestions >= 15 && idx == batchSizes.size() - 1)
						? Math.min(MAX_SINGLE_BATCH, rawSize + 1)
						: rawSize;
				final String batchLabel = resolvedLabels.get(idx);
				futures.add(CompletableFuture.supplyAsync(() -> {
					BatchInvoker invoker = invokerFactory.create(
							idx, totalBatches, batchSize, baseAvoid, List.of());
					return runSingleBatch(
							idx, totalBatches, batchSize, batchLabel, totalQuestions,
							invoker, new HashSet<>(baseSeen), listener,
							batchProgressUnits, totalProgressUnits, runningQuestions);
				}, BATCH_EXECUTOR));
			}
			RuntimeException firstFailure = null;
			for (int idx = 0; idx < futures.size(); idx++) {
				BatchOutcome outcome = futures.get(idx).join();
				if (outcome.questions() == null || outcome.questions().isEmpty()) {
					if (firstFailure == null) {
						firstFailure = outcome.error() != null
								? outcome.error()
								: new InvalidAIResponseException(outcome.validationError() == null
										? "Kết quả AI không hợp lệ"
										: outcome.validationError().getMessage());
					}
					abortedByProviderError = true;
					continue;
				}
				int added = 0;
				for (GeneratedQuestion q : outcome.questions()) {
					if (accumulated.size() >= totalQuestions) {
						break;
					}
					String norm = AIResponseValidator.normalizeQuestionText(q.questionText());
					if (seenNormalized.add(norm)) {
						accumulated.add(q);
						avoidList.add(q.questionText());
						added++;
						if (q.sourceReference() != null && !q.sourceReference().isBlank()) {
							coveredChapters.add(extractChapterLabel(q.sourceReference()));
						}
					}
				}
				logger.info("Parallel batch {}/{} finished: {} valid question(s) added (accumulated {}/{})",
						idx + 1, batchSizes.size(), added, accumulated.size(), totalQuestions);
			}
			if (accumulated.isEmpty()) {
				if (releaseOnFailure) {
					rateLimitService.releaseOnFailure(userId, reservationDate);
				}
				throw firstFailure != null ? firstFailure : new InvalidAIResponseException("Kết quả AI không hợp lệ");
			}
		} else {
			for (int batchIndex = 0; batchIndex < batchSizes.size(); batchIndex++) {
				if (batchIndex > 0 && batchDelayMs > 0) {
					try {
						Thread.sleep(batchDelayMs);
					} catch (InterruptedException exception) {
						Thread.currentThread().interrupt();
						logger.warn("Batch delay interrupted; returning {} accumulated questions", accumulated.size());
						abortedByProviderError = true;
						break;
					}
				}
				int batchSize = batchSizes.get(batchIndex);
				if (batchSizes.size() > 1 && batchIndex == batchSizes.size() - 1) {
					int expectedSoFar = totalQuestions - batchSize;
					int adjusted = batchSize;
					if (accumulated.size() >= Math.max(3, expectedSoFar / 2) && accumulated.size() < expectedSoFar) {
						adjusted = Math.min(MAX_SINGLE_BATCH, totalQuestions - accumulated.size());
						logger.info("Carrying over {} missing question(s) into final batch ({} -> {})",
								expectedSoFar - accumulated.size(), batchSize, adjusted);
					}
					if (mathQuestionVerifier != null && totalQuestions >= 15 && adjusted < MAX_SINGLE_BATCH) {
						adjusted = Math.min(MAX_SINGLE_BATCH, adjusted + 1);
					}
					batchSize = adjusted;
				}
				final int currentIdx = batchIndex;
				final int currentBatchSize = batchSize;
				final String batchLabel = resolvedLabels.get(batchIndex);
				emit(listener, QuizGenerationProgressEvent.ofBatch(
						"GENERATING",
						"Đợt " + (currentIdx + 1) + "/" + totalBatches + " (" + batchLabel
								+ "): Gemini đang đọc tài liệu và biên soạn " + currentBatchSize + " câu hỏi…",
						computeBatchPercent(batchProgressUnits.get(), totalProgressUnits),
						Math.min(totalQuestions, accumulated.size()),
						totalQuestions,
						currentIdx,
						totalBatches,
						"GENERATING",
						batchLabel,
						0,
						currentBatchSize,
						null,
						null,
						null));

				BatchInvoker invoker = invokerFactory.create(
						batchIndex, batchSizes.size(), batchSize, List.copyOf(avoidList), List.copyOf(coveredChapters));
				List<GeneratedQuestion> batchQuestions = null;
				AIResponseValidationException lastError = null;
				boolean stopAfterBatch = false;
				boolean retriedTransientProviderError = false;
				int minAcceptable = batchSize >= 10 ? (batchSize * 4) / 5 : 1;
				while (true) {
					try {
						for (int attempt = 0; attempt < 2; attempt++) {
							if (attempt > 0) {
								emit(listener, QuizGenerationProgressEvent.ofBatch(
										"GENERATING",
										"Đợt " + (currentIdx + 1) + "/" + totalBatches
												+ ": Kết quả chưa đạt chuẩn, đang yêu cầu AI sinh lại…",
										computeBatchPercent(batchProgressUnits.get(), totalProgressUnits),
										Math.min(totalQuestions, accumulated.size()),
										totalQuestions,
										currentIdx,
										totalBatches,
										"RETRYING",
										batchLabel,
										0,
										currentBatchSize,
										null,
										null,
										null));
							}
							String output = null;
							try {
								output = invoker.invoke(attempt);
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
								String causeMsg = exception.getCause() != null ? exception.getCause().getMessage() : "";
								String normalized = output == null ? "" : output.replaceAll("\\s+", " ");
								String snippet = normalized.substring(0, Math.min(200, normalized.length()));
								logger.warn("Batch {}/{} attempt {} validation failed: {} (cause={}, snippet={})",
										batchIndex + 1, batchSizes.size(), attempt + 1, exception.getMessage(), causeMsg, snippet);
								lastError = exception;
							}
						}
						break;
					} catch (RuntimeException exception) {
						boolean retryableBatchError = exception instanceof GeminiException ge
								&& ge.getStatus() != HttpStatus.TOO_MANY_REQUESTS
								&& (ge.getStatus() == HttpStatus.SERVICE_UNAVAILABLE
										|| ge.getStatus() == HttpStatus.GATEWAY_TIMEOUT
										|| ge.getStatus() == HttpStatus.BAD_GATEWAY);
						if (batchIndex > 0 && batchQuestions == null && retryableBatchError && !retriedTransientProviderError) {
							retriedTransientProviderError = true;
							long waitMs = batchDelayMs > 0 ? Math.max(batchDelayMs, 2500L) : 0L;
							logger.warn("Batch {}/{} hit transient error ({}); retrying batch once after {}ms",
									batchIndex + 1, batchSizes.size(), exception.getMessage(), waitMs);
							emit(listener, QuizGenerationProgressEvent.ofBatch(
									"GENERATING",
									"Đợt " + (currentIdx + 1) + "/" + totalBatches
											+ ": Gemini đang bận tạm thời, đang thử lại…",
									computeBatchPercent(batchProgressUnits.get(), totalProgressUnits),
									Math.min(totalQuestions, accumulated.size()),
									totalQuestions,
									currentIdx,
									totalBatches,
									"RETRYING",
									batchLabel,
									0,
									currentBatchSize,
									null,
									null,
									null));
							if (waitMs > 0) {
								try {
									Thread.sleep(waitMs);
								} catch (InterruptedException interrupted) {
									Thread.currentThread().interrupt();
									abortedByProviderError = true;
									break;
								}
							}
							continue;
						}
						if (batchQuestions != null && !batchQuestions.isEmpty()) {
							logger.warn("Batch {}/{} retry failed ({}); keeping {} partial valid questions from previous attempt",
									batchIndex + 1, batchSizes.size(), exception.getMessage(), batchQuestions.size());
							stopAfterBatch = true;
							abortedByProviderError = true;
							break;
						} else if (accumulated.isEmpty()) {
							if (releaseOnFailure) {
								rateLimitService.releaseOnFailure(userId, reservationDate);
							}
							throw exception;
						} else {
							logger.warn("Batch {} of {} failed after {} valid questions; returning partial preview: {}",
									batchIndex + 1, batchSizes.size(), accumulated.size(), exception.getMessage());
							emit(listener, QuizGenerationProgressEvent.ofBatch(
									"GENERATING",
									"Đợt " + (currentIdx + 1) + "/" + totalBatches
											+ " gặp sự cố — giữ lại " + accumulated.size() + " câu đã tạo thành công.",
									computeBatchPercent(batchProgressUnits.addAndGet(3), totalProgressUnits),
									Math.min(totalQuestions, accumulated.size()),
									totalQuestions,
									currentIdx,
									totalBatches,
									"FAILED",
									batchLabel,
									0,
									currentBatchSize,
									null,
									null,
									null));
							abortedByProviderError = true;
							break;
						}
					}
				}
				if (abortedByProviderError && batchQuestions == null) {
					break;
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
					emit(listener, QuizGenerationProgressEvent.ofBatch(
							"GENERATING",
							"Đợt " + (currentIdx + 1) + "/" + totalBatches
									+ " trả về dữ liệu chưa hợp lệ — giữ lại " + accumulated.size() + " câu đã tạo thành công.",
							computeBatchPercent(batchProgressUnits.addAndGet(3), totalProgressUnits),
							Math.min(totalQuestions, accumulated.size()),
							totalQuestions,
							currentIdx,
							totalBatches,
							"FAILED",
							batchLabel,
							0,
							currentBatchSize,
							null,
							null,
							null));
					abortedByProviderError = true;
					break;
				}

				int generatedInBatch = batchQuestions.size();
				int genPct = computeBatchPercent(batchProgressUnits.incrementAndGet(), totalProgressUnits);
				AtomicInteger fixedInBatch = new AtomicInteger(0);
				AtomicInteger rejectedInBatch = new AtomicInteger(0);
				if (mathQuestionVerifier != null && !batchQuestions.isEmpty()) {
					emit(listener, QuizGenerationProgressEvent.ofBatch(
							"VERIFYING",
							"Đợt " + (currentIdx + 1) + "/" + totalBatches + ": AI đã sinh " + generatedInBatch
									+ " câu — đang kiểm định công thức & đáp án Toán học bằng Python…",
							genPct,
							Math.min(totalQuestions, accumulated.size()),
							totalQuestions,
							currentIdx,
							totalBatches,
							"VERIFYING",
							batchLabel,
							generatedInBatch,
							currentBatchSize,
							0,
							0,
							summarizeSampleQuestion(batchQuestions)));
					batchQuestions = mathQuestionVerifier.verifyAndFilter(
							batchQuestions,
							new MathQuestionVerifier.VerificationProgressCallback() {
								@Override
								public void onChunkCompleted(int completedChunks, int totalChunks, int fixed, int rejected) {
									int fTotal = fixedInBatch.addAndGet(fixed);
									int rTotal = rejectedInBatch.addAndGet(rejected);
									String detail = (fTotal > 0 || rTotal > 0)
											? " (sửa " + fTotal + ", loại " + rTotal + ")"
											: "";
									emit(listener, QuizGenerationProgressEvent.ofBatch(
											"VERIFYING",
											"Đợt " + (currentIdx + 1) + "/" + totalBatches
													+ ": Đã kiểm định xong nhóm " + completedChunks + "/" + totalChunks
													+ " câu Toán" + detail + ".",
											genPct,
											Math.min(totalQuestions, accumulated.size()),
											totalQuestions,
											currentIdx,
											totalBatches,
											"VERIFYING",
											batchLabel,
											generatedInBatch,
											currentBatchSize,
											fTotal,
											rTotal,
											null));
								}
							});
				}
				int donePct = computeBatchPercent(batchProgressUnits.addAndGet(2), totalProgressUnits);

				int addedFromBatch = 0;
				for (GeneratedQuestion question : batchQuestions) {
					if (accumulated.size() >= totalQuestions) {
						break;
					}
					accumulated.add(question);
					addedFromBatch++;
					seenNormalized.add(AIResponseValidator.normalizeQuestionText(question.questionText()));
					avoidList.add(question.questionText());
					if (question.sourceReference() != null && !question.sourceReference().isBlank()) {
						coveredChapters.add(extractChapterLabel(question.sourceReference()));
					}
				}
				int totalNow = Math.min(totalQuestions, accumulated.size());
				runningQuestions.set(totalNow);
				logger.info("Batch {}/{} finished: {} valid question(s) added (accumulated {}/{})",
						batchIndex + 1, batchSizes.size(), addedFromBatch, accumulated.size(), totalQuestions);
				emit(listener, QuizGenerationProgressEvent.ofBatch(
						"GENERATING",
						"Đợt " + (currentIdx + 1) + "/" + totalBatches + " hoàn tất: nhận " + addedFromBatch
								+ " câu hợp lệ (tổng " + totalNow + "/" + totalQuestions + " câu).",
						donePct,
						totalNow,
						totalQuestions,
						currentIdx,
						totalBatches,
						"DONE",
						batchLabel,
						addedFromBatch,
						currentBatchSize,
						fixedInBatch.get(),
						rejectedInBatch.get(),
						summarizeSampleQuestion(batchQuestions)));
				if (stopAfterBatch) {
					break;
				}
			}
		}

		long maxTopUpElapsed = totalQuestions > MAX_SINGLE_BATCH ? 240L : MAX_TOP_UP_ELAPSED_SECONDS;
		int maxTopUpRounds = 2;
		for (int topUpRound = 0; topUpRound < maxTopUpRounds; topUpRound++) {
			int shortfall = totalQuestions - accumulated.size();
			long elapsedSeconds = Duration.ofNanos(System.nanoTime() - startedNanos).toSeconds();
			if (abortedByProviderError || shortfall <= 0 || shortfall > MAX_TOP_UP_SHORTFALL
					|| accumulated.size() < Math.max(3, totalQuestions / 2)) {
				break;
			}
			if (elapsedSeconds >= maxTopUpElapsed) {
				logger.info("Skipping top-up (elapsed={}s >= {}s limit) and returning {}/{} questions",
						elapsedSeconds, maxTopUpElapsed, accumulated.size(), totalQuestions);
				break;
			}
			if (shortfall == 1 && totalQuestions >= 15) {
				logger.info("Skipping top-up for single missing question ({}/{}) to keep response fast",
						accumulated.size(), totalQuestions);
				break;
			}
			try {
				if (batchDelayMs > 0) {
					Thread.sleep(batchDelayMs);
				}
				int topUpRequestSize = Math.min(MAX_SINGLE_BATCH, shortfall <= 3 ? shortfall + 1 : shortfall);
				int topUpPct = 86 + topUpRound * 3;
				logger.info("Topping up {} missing question(s) (round {}/{}, requesting {}) within same quota",
						shortfall, topUpRound + 1, maxTopUpRounds, topUpRequestSize);
				emit(listener, QuizGenerationProgressEvent.ofStage(
						"TOPPING_UP",
						"Còn thiếu " + shortfall + " câu sau lọc trùng & kiểm định — đang sinh bổ sung (vòng "
								+ (topUpRound + 1) + "/" + maxTopUpRounds + ")…",
						topUpPct,
						accumulated.size(),
						totalQuestions,
						totalBatches));
				BatchInvoker topUpInvoker = invokerFactory.create(
						0, 1, topUpRequestSize, List.copyOf(avoidList), List.copyOf(coveredChapters));
				String topUpOutput = topUpInvoker.invoke(0);
				AIResponseParser.ParseResult parsed = responseParser.parseWithStatus(topUpOutput);
				List<GeneratedQuestion> extra = responseValidator.validateAndDeduplicate(
						parsed.questions(), shortfall, seenNormalized);
				if (mathQuestionVerifier != null && !extra.isEmpty()) {
					emit(listener, QuizGenerationProgressEvent.ofStage(
							"VERIFYING",
							"Đang kiểm định " + extra.size() + " câu bổ sung bằng Python…",
							topUpPct + 2,
							accumulated.size(),
							totalQuestions,
							totalBatches));
					extra = mathQuestionVerifier.verifyAndFilter(extra);
				}
				int addedThisRound = 0;
				for (GeneratedQuestion question : extra) {
					if (accumulated.size() >= totalQuestions) {
						break;
					}
					accumulated.add(question);
					seenNormalized.add(AIResponseValidator.normalizeQuestionText(question.questionText()));
					avoidList.add(question.questionText());
					addedThisRound++;
				}
				emit(listener, QuizGenerationProgressEvent.ofStage(
						"TOPPING_UP",
						"Đã bổ sung thêm " + addedThisRound + " câu (tổng " + accumulated.size() + "/" + totalQuestions + " câu).",
						Math.min(92, topUpPct + 3),
						accumulated.size(),
						totalQuestions,
						totalBatches));
				if (addedThisRound == 0) {
					break;
				}
			} catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
				logger.warn("Top-up delay interrupted; keeping {} accumulated questions", accumulated.size());
				break;
			} catch (RuntimeException exception) {
				logger.warn("Top-up call failed after {} valid questions ({}); returning accumulated preview",
						accumulated.size(), exception.getMessage());
				break;
			}
		}

		if (accumulated.isEmpty()) {
			if (releaseOnFailure) {
				rateLimitService.releaseOnFailure(userId, reservationDate);
			}
			throw new InvalidAIResponseException("Kết quả AI không hợp lệ");
		}
		emit(listener, QuizGenerationProgressEvent.ofStage(
				"FINALIZING",
				"Đang cân bằng phân bố đáp án A/B/C/D và hoàn thiện " + accumulated.size() + " câu hỏi…",
				95,
				accumulated.size(),
				totalQuestions,
				totalBatches));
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

	private record BatchOutcome(
			List<GeneratedQuestion> questions,
			RuntimeException error,
			AIResponseValidationException validationError) {
	}

	private BatchOutcome runSingleBatch(
			int batchIndex,
			int totalBatches,
			int batchSize,
			String batchLabel,
			int totalQuestions,
			BatchInvoker invoker,
			Set<String> seenNormalized,
			GenerationProgressListener listener,
			AtomicInteger batchProgressUnits,
			int totalProgressUnits,
			AtomicInteger runningQuestions) {
		emit(listener, QuizGenerationProgressEvent.ofBatch(
				"GENERATING",
				"Đợt " + (batchIndex + 1) + "/" + totalBatches + " (" + batchLabel
						+ "): Gemini đang đọc tài liệu và biên soạn " + batchSize + " câu hỏi…",
				computeBatchPercent(batchProgressUnits.get(), totalProgressUnits),
				Math.min(totalQuestions, runningQuestions.get()),
				totalQuestions,
				batchIndex,
				totalBatches,
				"GENERATING",
				batchLabel,
				0,
				batchSize,
				null,
				null,
				null));

		List<GeneratedQuestion> batchQuestions = null;
		AIResponseValidationException lastError = null;
		boolean retriedTransientProviderError = false;
		int minAcceptable = batchSize >= 10 ? (batchSize * 4) / 5 : 1;
		while (true) {
			try {
				for (int attempt = 0; attempt < 2; attempt++) {
					if (attempt > 0) {
						emit(listener, QuizGenerationProgressEvent.ofBatch(
								"GENERATING",
								"Đợt " + (batchIndex + 1) + "/" + totalBatches
										+ ": Kết quả chưa đạt chuẩn, đang yêu cầu AI sinh lại…",
								computeBatchPercent(batchProgressUnits.get(), totalProgressUnits),
								Math.min(totalQuestions, runningQuestions.get()),
								totalQuestions,
								batchIndex,
								totalBatches,
								"RETRYING",
								batchLabel,
								0,
								batchSize,
								null,
								null,
								null));
					}
					String output = null;
					try {
						output = invoker.invoke(attempt);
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
						logger.warn("Parallel batch {}/{} attempt {} was truncated ({}/{} valid); retrying",
								batchIndex + 1, totalBatches, attempt + 1, batchQuestions.size(), batchSize);
					} catch (AIResponseValidationException exception) {
						logger.warn("Parallel batch {}/{} attempt {} validation failed: {}",
								batchIndex + 1, totalBatches, attempt + 1, exception.getMessage());
						lastError = exception;
					}
				}
				break;
			} catch (RuntimeException exception) {
				boolean retryable = exception instanceof GeminiException ge
						&& ge.getStatus() != HttpStatus.TOO_MANY_REQUESTS
						&& (ge.getStatus() == HttpStatus.SERVICE_UNAVAILABLE
								|| ge.getStatus() == HttpStatus.GATEWAY_TIMEOUT
								|| ge.getStatus() == HttpStatus.BAD_GATEWAY);
				if (batchQuestions == null && retryable && !retriedTransientProviderError) {
					retriedTransientProviderError = true;
					long waitMs = batchDelayMs > 0 ? Math.max(batchDelayMs, 2500L) : 0L;
					logger.warn("Parallel batch {}/{} hit transient error ({}); retrying once after {}ms",
							batchIndex + 1, totalBatches, exception.getMessage(), waitMs);
					emit(listener, QuizGenerationProgressEvent.ofBatch(
							"GENERATING",
							"Đợt " + (batchIndex + 1) + "/" + totalBatches
									+ ": Gemini đang bận tạm thời, đang thử lại…",
							computeBatchPercent(batchProgressUnits.get(), totalProgressUnits),
							Math.min(totalQuestions, runningQuestions.get()),
							totalQuestions,
							batchIndex,
							totalBatches,
							"RETRYING",
							batchLabel,
							0,
							batchSize,
							null,
							null,
							null));
					if (waitMs > 0) {
						try {
							Thread.sleep(waitMs);
						} catch (InterruptedException interrupted) {
							Thread.currentThread().interrupt();
							emit(listener, QuizGenerationProgressEvent.ofBatch(
									"GENERATING",
									"Đợt " + (batchIndex + 1) + "/" + totalBatches + " bị gián đoạn.",
									computeBatchPercent(batchProgressUnits.addAndGet(3), totalProgressUnits),
									Math.min(totalQuestions, runningQuestions.get()),
									totalQuestions,
									batchIndex,
									totalBatches,
									"FAILED",
									batchLabel,
									0,
									batchSize,
									null,
									null,
									null));
							return new BatchOutcome(batchQuestions, exception, lastError);
						}
					}
					continue;
				}
				emit(listener, QuizGenerationProgressEvent.ofBatch(
						"GENERATING",
						"Đợt " + (batchIndex + 1) + "/" + totalBatches
								+ " gặp sự cố — giữ lại các câu đã tạo thành công.",
						computeBatchPercent(batchProgressUnits.addAndGet(3), totalProgressUnits),
						Math.min(totalQuestions, runningQuestions.get()),
						totalQuestions,
						batchIndex,
						totalBatches,
						"FAILED",
						batchLabel,
						0,
						batchSize,
						null,
						null,
						null));
				return new BatchOutcome(batchQuestions, exception, lastError);
			}
		}

		if (batchQuestions == null || batchQuestions.isEmpty()) {
			emit(listener, QuizGenerationProgressEvent.ofBatch(
					"GENERATING",
					"Đợt " + (batchIndex + 1) + "/" + totalBatches
							+ " chưa tạo được câu hợp lệ — giữ lại các đợt còn lại.",
					computeBatchPercent(batchProgressUnits.addAndGet(3), totalProgressUnits),
					Math.min(totalQuestions, runningQuestions.get()),
					totalQuestions,
					batchIndex,
					totalBatches,
					"FAILED",
					batchLabel,
					0,
					batchSize,
					null,
					null,
					null));
			return new BatchOutcome(batchQuestions, null, lastError);
		}

		int generatedCount = batchQuestions.size();
		int genPct = computeBatchPercent(batchProgressUnits.incrementAndGet(), totalProgressUnits);
		AtomicInteger fixedInBatch = new AtomicInteger(0);
		AtomicInteger rejectedInBatch = new AtomicInteger(0);
		if (mathQuestionVerifier != null && !batchQuestions.isEmpty()) {
			emit(listener, QuizGenerationProgressEvent.ofBatch(
					"VERIFYING",
					"Đợt " + (batchIndex + 1) + "/" + totalBatches + ": AI đã sinh " + generatedCount
							+ " câu — đang kiểm định công thức & đáp án Toán học bằng Python…",
					genPct,
					Math.min(totalQuestions, runningQuestions.get()),
					totalQuestions,
					batchIndex,
					totalBatches,
					"VERIFYING",
					batchLabel,
					generatedCount,
					batchSize,
					0,
					0,
					summarizeSampleQuestion(batchQuestions)));
			batchQuestions = mathQuestionVerifier.verifyAndFilter(
					batchQuestions,
					new MathQuestionVerifier.VerificationProgressCallback() {
						@Override
						public void onChunkCompleted(int completedChunks, int totalChunks, int fixed, int rejected) {
							int fTotal = fixedInBatch.addAndGet(fixed);
							int rTotal = rejectedInBatch.addAndGet(rejected);
							String detail = (fTotal > 0 || rTotal > 0)
									? " (sửa " + fTotal + ", loại " + rTotal + ")"
									: "";
							emit(listener, QuizGenerationProgressEvent.ofBatch(
									"VERIFYING",
									"Đợt " + (batchIndex + 1) + "/" + totalBatches
											+ ": Đã kiểm định xong nhóm " + completedChunks + "/" + totalChunks
											+ " câu Toán" + detail + ".",
									genPct,
									Math.min(totalQuestions, runningQuestions.get()),
									totalQuestions,
									batchIndex,
									totalBatches,
									"VERIFYING",
									batchLabel,
									generatedCount,
									batchSize,
									fTotal,
									rTotal,
									null));
						}
					});
		}

		int validCount = batchQuestions.size();
		int totalNow = Math.min(totalQuestions, runningQuestions.addAndGet(validCount));
		int donePct = computeBatchPercent(batchProgressUnits.addAndGet(2), totalProgressUnits);
		emit(listener, QuizGenerationProgressEvent.ofBatch(
				"GENERATING",
				"Đợt " + (batchIndex + 1) + "/" + totalBatches + " hoàn tất: nhận " + validCount
						+ " câu hợp lệ (ước tính " + totalNow + "/" + totalQuestions + " câu).",
				donePct,
				totalNow,
				totalQuestions,
				batchIndex,
				totalBatches,
				"DONE",
				batchLabel,
				validCount,
				batchSize,
				fixedInBatch.get(),
				rejectedInBatch.get(),
				summarizeSampleQuestion(batchQuestions)));
		return new BatchOutcome(batchQuestions, null, lastError);
	}

	private record TargetQuiz(UUID subjectId, int questionCount) {
	}
}
