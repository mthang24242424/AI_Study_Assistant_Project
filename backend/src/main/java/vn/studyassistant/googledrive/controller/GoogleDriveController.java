package vn.studyassistant.googledrive.controller;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import vn.studyassistant.googledrive.dto.GoogleDriveAuthUrlResponse;
import vn.studyassistant.googledrive.dto.GoogleDriveFileItem;
import vn.studyassistant.googledrive.dto.GoogleDrivePickerTokenResponse;
import vn.studyassistant.googledrive.dto.GoogleDriveStatusResponse;
import vn.studyassistant.googledrive.service.GoogleDriveOAuthStateService;
import vn.studyassistant.googledrive.service.GoogleDriveService;

@RestController
@RequestMapping("/api/integrations/google-drive")
@Tag(name = "09. Google Drive")
public class GoogleDriveController {

	private final GoogleDriveService googleDriveService;
	private final String frontendBaseUrl;

	public GoogleDriveController(
			GoogleDriveService googleDriveService,
			@Value("${app.frontend.base-url:http://localhost:8080}") String frontendBaseUrl) {
		this.googleDriveService = googleDriveService;
		this.frontendBaseUrl = (frontendBaseUrl == null || frontendBaseUrl.isBlank()
				? "http://localhost:8080"
				: frontendBaseUrl.trim()).replaceAll("/+$", "");
	}

	@GetMapping("/status")
	public GoogleDriveStatusResponse status(@AuthenticationPrincipal Jwt jwt) {
		return googleDriveService.getStatus(userId(jwt));
	}

	@GetMapping("/auth-url")
	public GoogleDriveAuthUrlResponse authUrl(
			@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "/documents") String returnTo) {
		return googleDriveService.buildAuthUrl(userId(jwt), returnTo);
	}

	@GetMapping("/callback")
	public ResponseEntity<Void> callback(
			@RequestParam(required = false) String code,
			@RequestParam(required = false) String state,
			@RequestParam(required = false) String error) {
		if (error != null && !error.isBlank()) {
			return redirect("/documents", "drive=error&reason=" + encode(error));
		}
		try {
			String returnTo = googleDriveService.handleCallback(code, state);
			return redirect(returnTo, "drive=connected");
		} catch (RuntimeException exception) {
			String reason = exception.getMessage() == null ? "oauth_failed" : exception.getMessage();
			return redirect("/documents", "drive=error&reason=" + encode(reason));
		}
	}

	@PostMapping("/disconnect")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void disconnect(@AuthenticationPrincipal Jwt jwt) {
		googleDriveService.disconnect(userId(jwt));
	}

	@GetMapping("/picker-token")
	public GoogleDrivePickerTokenResponse pickerToken(@AuthenticationPrincipal Jwt jwt) {
		return googleDriveService.getPickerToken(userId(jwt));
	}

	@GetMapping("/files")
	public List<GoogleDriveFileItem> files(
			@AuthenticationPrincipal Jwt jwt,
			@RequestParam(required = false) String q) {
		return googleDriveService.listFiles(userId(jwt), q);
	}

	private ResponseEntity<Void> redirect(String rawPath, String query) {
		String safePath = GoogleDriveOAuthStateService.sanitizeReturnTo(rawPath);
		String separator = safePath.contains("?") ? "&" : "?";
		URI target = URI.create(frontendBaseUrl + safePath + separator + query);
		return ResponseEntity.status(HttpStatus.FOUND)
				.header(HttpHeaders.LOCATION, target.toString())
				.build();
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private static UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
