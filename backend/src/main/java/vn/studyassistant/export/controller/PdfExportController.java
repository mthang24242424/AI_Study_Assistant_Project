package vn.studyassistant.export.controller;

import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import vn.studyassistant.export.service.PdfExportService;

@RestController
@Tag(name = "08. Xuất PDF")
public class PdfExportController {
	private final PdfExportService pdfExportService;

	public PdfExportController(PdfExportService pdfExportService) {
		this.pdfExportService = pdfExportService;
	}

	@GetMapping(value = "/api/quizzes/{id}/export", produces = MediaType.APPLICATION_PDF_VALUE)
	public ResponseEntity<StreamingResponseBody> export(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam String mode) {
		byte[] pdf = pdfExportService.export(UUID.fromString(jwt.getSubject()), id, mode);
		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_PDF)
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
						.filename("quiz-" + id + "-" + mode + ".pdf").build().toString())
				.body(outputStream -> outputStream.write(pdf));
	}
}
