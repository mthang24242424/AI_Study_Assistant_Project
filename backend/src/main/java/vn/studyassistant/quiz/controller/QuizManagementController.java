package vn.studyassistant.quiz.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import vn.studyassistant.quiz.dto.QuizDetailResponse;
import vn.studyassistant.quiz.dto.QuizPageResponse;
import vn.studyassistant.quiz.dto.QuizUpdateRequest;
import vn.studyassistant.quiz.service.QuizManagementService;

@Validated
@RestController
@Tag(name = "05. Bộ đề & câu hỏi")
public class QuizManagementController {
	private final QuizManagementService quizManagementService;

	public QuizManagementController(QuizManagementService quizManagementService) {
		this.quizManagementService = quizManagementService;
	}

	@GetMapping("/api/subjects/{subjectId}/quizzes")
	public QuizPageResponse list(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID subjectId,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "10") @Min(1) @Max(100) int size) {
		return quizManagementService.list(userId(jwt), subjectId, page, size);
	}

	@GetMapping("/api/quizzes/{id}")
	public QuizDetailResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return quizManagementService.get(userId(jwt), id);
	}

	@PostMapping("/api/quizzes/{id}/duplicate")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizDetailResponse duplicate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return quizManagementService.duplicate(userId(jwt), id);
	}

	@PutMapping("/api/quizzes/{id}")
	public QuizDetailResponse update(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID id,
			@Valid @RequestBody QuizUpdateRequest request) {
		return quizManagementService.update(userId(jwt), id, request);
	}

	@DeleteMapping("/api/quizzes/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		quizManagementService.delete(userId(jwt), id);
	}

	private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
