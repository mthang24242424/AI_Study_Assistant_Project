package vn.studyassistant.aigeneration.controller;

import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.aigeneration.service.QuizGenerationService;

@RestController
public class QuizGenerationController {
	private final QuizGenerationService service;
	public QuizGenerationController(QuizGenerationService service) { this.service = service; }

	@PostMapping("/api/ai/generate")
	public Map<String, String> generate(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody GenerateQuizRequest request) {
		return Map.of("rawJson", service.generate(UUID.fromString(jwt.getSubject()), request));
	}
}
