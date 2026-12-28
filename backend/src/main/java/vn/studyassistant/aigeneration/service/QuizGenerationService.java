package vn.studyassistant.aigeneration.service;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.document.repository.StudyDocumentRepository;
import vn.studyassistant.document.service.FileStorageService;
import vn.studyassistant.subject.repository.SubjectRepository;

@Service
public class QuizGenerationService {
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

	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository) {
		this(rateLimitService, promptBuilder, geminiClient, responseParser, responseValidator, previewService,
				subjectRepository, null, null, null);
	}

	@Autowired
	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository, StudyDocumentRepository documentRepository,
			FileStorageService fileStorageService, GeminiFileService geminiFileService) {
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
	}

	public QuizPreviewResponse generate(UUID userId, GenerateQuizRequest request) {
		if (request.documentId() != null && documentRepository != null && fileStorageService != null
				&& geminiFileService != null && geminiFileService.isConfigured()) {
			if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId).isEmpty()) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
			}
			StudyDocument document = documentRepository.findByIdAndUserId(request.documentId(), userId).orElse(null);
			if (document != null && "PDF".equalsIgnoreCase(document.getFileType())) {
				return generateFromPdfDocument(userId, request, document);
			}
		}

		String rawText = request.sourceText() == null ? "" : request.sourceText().strip();
		int length = rawText.codePointCount(0, rawText.length());
		if (length < 150 || length > 15_000) {
			throw new InvalidSourceLengthException(length);
		}
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId).isEmpty()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
		}
		java.time.LocalDate reservationDate = rateLimitService.checkAndReserve(userId);
		PromptBuilder.Prompt prompt = promptBuilder.build(rawText, request.numberOfQuestions(), request.difficulty().name());
		List<GeneratedQuestion> questions = null;
		AIResponseValidationException lastError = null;
		try {
			for (int attempt = 0; attempt < 2; attempt++) {
				try {
					String output = geminiClient.generate(attempt == 0 ? prompt : promptBuilder.retry(prompt));
					questions = responseValidator.validate(responseParser.parse(output), request.numberOfQuestions());
					break;
				} catch (AIResponseValidationException exception) {
					lastError = exception;
				}
			}
		} catch (RuntimeException exception) {
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw exception;
		}
		if (questions == null) throw new InvalidAIResponseException(lastError == null ? "Kết quả AI không hợp lệ" : lastError.getMessage());
		return previewService.create(userId, request.subjectId(), request.difficulty().name(), questions);
	}

	private QuizPreviewResponse generateFromPdfDocument(
			UUID userId,
			GenerateQuizRequest request,
			StudyDocument document) {
		final GeminiFileService.CachedFile cachedFile;
		try {
			byte[] pdfBytes = fileStorageService.read(document.getFilePath());
			cachedFile = geminiFileService.getOrUploadPdf(document.getId(), document.getFileName(), pdfBytes);
		} catch (IOException exception) {
			logger.warn("Unable to read PDF {} for quiz generation", document.getId(), exception);
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp PDF gốc trên máy chủ");
		}

		java.time.LocalDate reservationDate = rateLimitService.checkAndReserve(userId);
		String focus = request.focus() == null ? "" : request.focus().trim();
		String systemInstruction = promptBuilder.build("Nội dung mẫu", request.numberOfQuestions(), request.difficulty().name()).systemInstruction();
		StringBuilder userContent = new StringBuilder();
		userContent.append("Hãy tạo chính xác ").append(request.numberOfQuestions())
				.append(" câu hỏi trắc nghiệm bằng tiếng Việt ở độ khó ").append(request.difficulty().name())
				.append(" từ tệp PDF đính kèm (").append(document.getTitle()).append(").\n");
		if (!focus.isBlank()) {
			userContent.append("PHẠM VI ƯU TIÊN: Chỉ tập trung vào nội dung thuộc: \"").append(focus)
					.append("\". Tự tra cứu đúng các chương/bài/trang tương ứng trong toàn bộ tệp PDF.\n");
		} else {
			userContent.append("Tổng hợp trải đều các ý trọng tâm trong tệp PDF.\n");
		}
		userContent.append("Chỉ trả về JSON hợp lệ đúng schema đã yêu cầu, không thêm văn bản ngoài JSON.");

		List<GeneratedQuestion> questions = null;
		AIResponseValidationException lastError = null;
		try {
			for (int attempt = 0; attempt < 2; attempt++) {
				try {
					String promptText = attempt == 0 ? userContent.toString()
							: userContent + "\nLƯU Ý: Lần trả lời trước sai schema JSON hoặc thiếu số lượng câu hỏi. Hãy trả đúng JSON hợp lệ gồm đúng "
									+ request.numberOfQuestions() + " câu hỏi.";
					String output = geminiClient.generateFromFile(
							systemInstruction,
							promptText,
							cachedFile.uri(),
							cachedFile.mimeType());
					questions = responseValidator.validate(responseParser.parse(output), request.numberOfQuestions());
					break;
				} catch (AIResponseValidationException exception) {
					lastError = exception;
				}
			}
		} catch (RuntimeException exception) {
			rateLimitService.releaseOnFailure(userId, reservationDate);
			throw exception;
		}
		if (questions == null) {
			throw new InvalidAIResponseException(lastError == null ? "Kết quả AI không hợp lệ" : lastError.getMessage());
		}
		return previewService.create(userId, request.subjectId(), request.difficulty().name(), questions);
	}
}
