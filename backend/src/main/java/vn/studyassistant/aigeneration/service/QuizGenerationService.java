package vn.studyassistant.aigeneration.service;

import org.springframework.stereotype.Service;

import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;

@Service
public class QuizGenerationService {
	private final AiRateLimitService rateLimitService;
	private final PromptBuilder promptBuilder;
	private final GeminiClient geminiClient;

	public QuizGenerationService(AiRateLimitService rateLimitService, PromptBuilder promptBuilder, GeminiClient geminiClient) {
		this.rateLimitService = rateLimitService;
		this.promptBuilder = promptBuilder;
		this.geminiClient = geminiClient;
	}

	public String generate(java.util.UUID userId, GenerateQuizRequest request) {
		String normalized = request.sourceText().strip();
		int length = normalized.codePointCount(0, normalized.length());
		if (length < 150 || length > 15_000) {
			throw new InvalidSourceLengthException(length);
		}
		rateLimitService.acquire(userId); // Transaction commits and closes before the external network call.
		PromptBuilder.Prompt prompt = promptBuilder.build(normalized, request.numberOfQuestions(), request.difficulty().name());
		return geminiClient.generate(prompt);
	}
}
