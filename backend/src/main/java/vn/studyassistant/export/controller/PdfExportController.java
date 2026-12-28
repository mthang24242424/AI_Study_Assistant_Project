package vn.studyassistant.export.controller;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import vn.studyassistant.export.dto.PdfExportRequest;
import vn.studyassistant.export.service.PdfExportService;

@RestController
@Tag(name = "08. Xuất PDF")
public class PdfExportController {
	private final PdfExportService pdfExportService;

	public PdfExportController(PdfExportService pdfExportService) {
		this.pdfExportService = pdfExportService;
	}

	@GetMapping(value = "/api/quizzes/{id}/export", produces = MediaType.APPLICATION_PDF_VALUE)
	public ResponseEntity<byte[]> export(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
			@RequestParam String mode) {
		byte[] pdf = pdfExportService.export(UUID.fromString(jwt.getSubject()), id, mode);
		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_PDF)
				.contentLength(pdf.length)
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
						.filename("quiz-" + id + "-" + mode + ".pdf").build().toString())
				.body(pdf);
	}

	@PostMapping(value = "/api/quizzes/{id}/export", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_PDF_VALUE)
	public ResponseEntity<byte[]> exportCustom(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID id,
			@Valid @RequestBody PdfExportRequest request) {
		byte[] pdf = pdfExportService.export(UUID.fromString(jwt.getSubject()), id, request);
		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_PDF)
				.contentLength(pdf.length)
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
						.filename("quiz-" + id + "-" + request.mode() + ".pdf").build().toString())
				.body(pdf);
	}
}
