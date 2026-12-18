package vn.studyassistant.aigeneration.controller;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import io.swagger.v3.oas.annotations.tags.Tag;
import vn.studyassistant.aigeneration.dto.SubjectDetectionResponse;
import vn.studyassistant.aigeneration.service.SubjectDetectionService;

@RestController
@Tag(name = "04. Sinh đề AI")
public class SubjectDetectionController {

	private final SubjectDetectionService service;

	public SubjectDetectionController(SubjectDetectionService service) {
		this.service = service;
	}

	@PostMapping(path = "/api/subjects/detect", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public SubjectDetectionResponse detect(
			@AuthenticationPrincipal Jwt jwt,
			@RequestParam(value = "file", required = false) MultipartFile file,
			@RequestParam(value = "text", required = false) String text,
			@RequestParam(value = "fileName", required = false) String fileName) {
		return service.detect(UUID.fromString(jwt.getSubject()), file, text, fileName);
	}
}
