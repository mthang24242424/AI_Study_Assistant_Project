package vn.studyassistant.quiz.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.ResponseStatus;

import jakarta.validation.Valid;
import vn.studyassistant.quiz.dto.QuestionUpdateRequest;
import vn.studyassistant.quiz.dto.QuizQuestionResponse;
import vn.studyassistant.quiz.service.QuestionManagementService;

@Validated
@RestController
@Tag(name = "05. Bộ đề & câu hỏi")
public class QuestionManagementController {
	private final QuestionManagementService service;
	public QuestionManagementController(QuestionManagementService service) { this.service = service; }

	@PutMapping("/api/questions/{id}")
	public QuizQuestionResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@Valid @RequestBody QuestionUpdateRequest request) {
		return service.update(userId(jwt), id, request);
	}

	@DeleteMapping("/api/questions/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		service.delete(userId(jwt), id);
	}

	private UUID userId(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
}
