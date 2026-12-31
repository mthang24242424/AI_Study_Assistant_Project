package vn.studyassistant.document.controller;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import vn.studyassistant.document.dto.DocumentAskRequest;
import vn.studyassistant.document.dto.DocumentAskResponse;
import vn.studyassistant.document.dto.DocumentResponse;
import vn.studyassistant.document.dto.UpdateDocumentSubjectRequest;
import vn.studyassistant.document.service.DocumentAskService;
import vn.studyassistant.document.service.DocumentService;
import vn.studyassistant.googledrive.dto.GoogleDriveImportRequest;

@RestController
@Tag(name = "03. Tài liệu")
public class DocumentController {

	private final DocumentService documentService;
	private final DocumentAskService documentAskService;

	public DocumentController(DocumentService documentService, DocumentAskService documentAskService) {
		this.documentService = documentService;
		this.documentAskService = documentAskService;
	}

	@GetMapping("/api/subjects/{subjectId}/documents")
	public List<DocumentResponse> list(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID subjectId) {
		return documentService.list(userId(jwt), subjectId);
	}

	@PostMapping(path = "/api/subjects/{subjectId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public DocumentResponse upload(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID subjectId,
			@RequestParam("file") MultipartFile file,
			@RequestParam(required = false) String title,
			@RequestParam(defaultValue = "LOCAL") String storage) {
		return documentService.upload(userId(jwt), subjectId, file, title, storage);
	}

	@PostMapping("/api/subjects/{subjectId}/documents/google-drive/import")
	@ResponseStatus(HttpStatus.CREATED)
	public List<DocumentResponse> importFromGoogleDrive(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID subjectId,
			@Valid @RequestBody GoogleDriveImportRequest request) {
		return documentService.importFromGoogleDrive(userId(jwt), subjectId, request);
	}

	@PostMapping("/api/documents/google-drive/import")
	@ResponseStatus(HttpStatus.CREATED)
	public List<DocumentResponse> importFromGoogleDriveAutoSubject(
			@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody GoogleDriveImportRequest request) {
		return documentService.importFromGoogleDriveAutoSubject(userId(jwt), request);
	}

	@PatchMapping("/api/documents/{id}/subject")
	public DocumentResponse updateSubject(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID id,
			@Valid @RequestBody UpdateDocumentSubjectRequest request) {
		return documentService.updateSubject(userId(jwt), id, request.subjectId());
	}

	@GetMapping("/api/documents/{id}")
	public DocumentResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return documentService.get(userId(jwt), id);
	}

	@GetMapping(value = "/api/documents/{id}/content", produces = "text/plain;charset=UTF-8")
	public ResponseEntity<String> getContent(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return ResponseEntity.ok()
				.contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
				.body(documentService.getContent(userId(jwt), id));
	}

	@GetMapping("/api/documents/{id}/file")
	public ResponseEntity<StreamingResponseBody> getFile(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID id,
			@RequestParam(defaultValue = "false") boolean download) {
		DocumentService.OpenedDocumentStream file = documentService.openFileStream(userId(jwt), id);
		MediaType mediaType = resolveMediaType(file.fileType());
		ContentDisposition disposition = (download ? ContentDisposition.attachment() : ContentDisposition.inline())
				.filename(file.fileName(), StandardCharsets.UTF_8)
				.build();
		StreamingResponseBody body = outputStream -> {
			try (InputStream inputStream = file.stream()) {
				inputStream.transferTo(outputStream);
			}
		};
		ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
				.contentType(mediaType)
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString());
		if (file.contentLength() >= 0) {
			builder.contentLength(file.contentLength());
		}
		return builder.body(body);
	}

	@PostMapping("/api/documents/{id}/ask")
	public DocumentAskResponse ask(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID id,
			@RequestBody DocumentAskRequest request) {
		return documentAskService.ask(userId(jwt), id, request);
	}

	@DeleteMapping("/api/documents/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		documentService.delete(userId(jwt), id);
	}

	private static MediaType resolveMediaType(String fileType) {
		if (fileType == null) {
			return MediaType.APPLICATION_OCTET_STREAM;
		}
		return switch (fileType.toUpperCase()) {
			case "PDF" -> MediaType.APPLICATION_PDF;
			case "TXT" -> new MediaType("text", "plain", StandardCharsets.UTF_8);
			case "PNG" -> MediaType.IMAGE_PNG;
			case "JPG", "JPEG" -> MediaType.IMAGE_JPEG;
			case "WEBP" -> MediaType.parseMediaType("image/webp");
			default -> MediaType.APPLICATION_OCTET_STREAM;
		};
	}

	private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
