package vn.studyassistant.subject.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import vn.studyassistant.subject.dto.SubjectRequest;
import vn.studyassistant.subject.dto.SubjectResponse;
import vn.studyassistant.subject.service.SubjectService;

@RestController
@RequestMapping("/api/subjects")
@Tag(name = "02. Môn học")
public class SubjectController {

	private final SubjectService subjectService;

	public SubjectController(SubjectService subjectService) {
		this.subjectService = subjectService;
	}

	@GetMapping
	public List<SubjectResponse> list(
			@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) String search) {
		return subjectService.list(userId(jwt), search);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public SubjectResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody SubjectRequest request) {
		return subjectService.create(userId(jwt), request);
	}

	@GetMapping("/{id}")
	public SubjectResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return subjectService.get(userId(jwt), id);
	}

	@PutMapping("/{id}")
	public SubjectResponse update(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID id,
			@Valid @RequestBody SubjectRequest request) {
		return subjectService.update(userId(jwt), id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		subjectService.delete(userId(jwt), id);
	}

	private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
