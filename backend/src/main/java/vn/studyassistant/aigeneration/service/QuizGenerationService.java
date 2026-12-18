package vn.studyassistant.aigeneration.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.subject.repository.SubjectRepository;

@Service
public class QuizGenerationService {
	private final AiRateLimitService rateLimitService;
	private final PromptBuilder promptBuilder;
	private final GeminiClient geminiClient;
	private final AIResponseParser responseParser;
	private final AIResponseValidator responseValidator;
	private final QuizPreviewService previewService;
	private final SubjectRepository subjectRepository;

	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient,
			AIResponseParser responseParser, AIResponseValidator responseValidator, QuizPreviewService previewService,
			SubjectRepository subjectRepository) {
		this.rateLimitService = rateLimitService;
		this.promptBuilder = promptBuilder;
		this.geminiClient = geminiClient;
		this.responseParser = responseParser;
		this.responseValidator = responseValidator;
		this.previewService = previewService;
		this.subjectRepository = subjectRepository;
	}

	public QuizPreviewResponse generate(java.util.UUID userId, GenerateQuizRequest request) {
		String normalized = request.sourceText().strip();
		int length = normalized.codePointCount(0, normalized.length());
		if (length < 150 || length > 15_000) {
			throw new InvalidSourceLengthException(length);
		}
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(request.subjectId(), userId).isEmpty()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
		}
		rateLimitService.checkAndReserve(userId); // Transaction commits before the external network call.
		PromptBuilder.Prompt prompt = promptBuilder.build(normalized, request.numberOfQuestions(), request.difficulty().name());
		List<GeneratedQuestion> questions = null;
		AIResponseValidationException lastError = null;
		for (int attempt = 0; attempt < 2; attempt++) {
			try {
				String output = geminiClient.generate(attempt == 0 ? prompt : promptBuilder.retry(prompt));
				questions = responseValidator.validate(responseParser.parse(output), request.numberOfQuestions());
				break;
			} catch (AIResponseValidationException exception) {
				lastError = exception;
			}
		}
		if (questions == null) throw new InvalidAIResponseException(lastError == null ? "Kết quả AI không hợp lệ" : lastError.getMessage());
		// Chỉ ghi nhận thời điểm thành công sau khi sinh đề hoàn tất — cooldown
		// sẽ không bị kích hoạt nếu lần này thất bại, cho phép thử lại ngay.
		rateLimitService.commitSuccess(userId);
		return previewService.create(userId, request.subjectId(), request.difficulty().name(), questions);
	}
}
