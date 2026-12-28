package vn.studyassistant.aigeneration.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import vn.studyassistant.aigeneration.dto.AppendQuestionsGenerateRequest;
import vn.studyassistant.aigeneration.dto.ConfirmAppendQuestionsRequest;
import vn.studyassistant.aigeneration.dto.ConfirmQuizPreviewRequest;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.aigeneration.dto.QuizResponse;
import vn.studyassistant.aigeneration.service.QuizGenerationService;
import vn.studyassistant.aigeneration.service.QuizPreviewService;
import vn.studyassistant.quiz.dto.QuizDetailResponse;

@RestController
@Tag(name = "04. Sinh đề AI")
public class QuizGenerationController {
	private final QuizGenerationService service;
	private final QuizPreviewService previewService;
	public QuizGenerationController(QuizGenerationService service, QuizPreviewService previewService) {
		this.service = service;
		this.previewService = previewService;
	}

	@PostMapping("/api/quizzes/generate")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizPreviewResponse generate(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody GenerateQuizRequest request) {
		return service.generate(UUID.fromString(jwt.getSubject()), request);
	}

	@PostMapping("/api/subjects/{subjectId}/quizzes")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizResponse confirm(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID subjectId,
			@Valid @RequestBody ConfirmQuizPreviewRequest request) {
		return previewService.confirm(UUID.fromString(jwt.getSubject()), subjectId, request);
	}

	@PostMapping("/api/quizzes/{quizId}/questions/generate")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizPreviewResponse generateAdditionalQuestions(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID quizId,
			@Valid @RequestBody AppendQuestionsGenerateRequest request) {
		return service.generateForExistingQuiz(UUID.fromString(jwt.getSubject()), quizId, request);
	}

	@PostMapping("/api/quizzes/{quizId}/questions/append")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizDetailResponse confirmAppendQuestions(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID quizId,
			@Valid @RequestBody ConfirmAppendQuestionsRequest request) {
		return previewService.confirmAppend(UUID.fromString(jwt.getSubject()), quizId, request);
	}
}
