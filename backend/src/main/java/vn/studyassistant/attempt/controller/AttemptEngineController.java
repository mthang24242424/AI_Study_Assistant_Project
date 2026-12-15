package vn.studyassistant.attempt.controller;

import java.util.UUID;
import java.time.Instant;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.format.annotation.DateTimeFormat;

import jakarta.validation.Valid;
import vn.studyassistant.attempt.dto.AttemptResponse;
import vn.studyassistant.attempt.dto.AttemptHistoryPageResponse;
import vn.studyassistant.attempt.dto.SaveAnswersRequest;
import vn.studyassistant.attempt.dto.SaveAnswersResponse;
import vn.studyassistant.attempt.dto.StartAttemptRequest;
import vn.studyassistant.attempt.service.AttemptEngineService;

@Validated
@RestController
@Tag(name = "06. Lượt thi & ôn tập")
public class AttemptEngineController {
	private final AttemptEngineService service;
	public AttemptEngineController(AttemptEngineService service) { this.service = service; }

	@PostMapping("/api/quizzes/{id}/start")
	public AttemptResponse start(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestBody(required = false) StartAttemptRequest request) {
		return service.start(userId(jwt), id, request == null ? new StartAttemptRequest(false) : request);
	}

	@GetMapping("/api/attempts/{id}")
	public AttemptResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return service.get(userId(jwt), id);
	}

	@GetMapping("/api/attempts/{id}/result")
	public AttemptResponse result(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return service.result(userId(jwt), id);
	}

	@GetMapping("/api/attempts")
	public AttemptHistoryPageResponse history(@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
			@RequestParam(defaultValue = "10") @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) int size,
			@RequestParam(required = false) UUID subjectId,
			@RequestParam(required = false) UUID quizId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
			@RequestParam(required = false) String attemptType) {
		return service.history(userId(jwt), page, size, subjectId, quizId, from, to, attemptType);
	}

	@PutMapping("/api/attempts/{id}/answers")
	public SaveAnswersResponse save(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody SaveAnswersRequest request) {
		return service.saveAnswers(userId(jwt), id, request);
	}

	@PostMapping("/api/attempts/{id}/submit")
	public AttemptResponse submit(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return service.submit(userId(jwt), id);
	}

	@PostMapping("/api/attempts/{id}/review-wrong-answers")
	public AttemptResponse reviewWrongAnswers(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return service.reviewWrongAnswers(userId(jwt), id);
	}

	private UUID userId(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
}
