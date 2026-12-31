package vn.studyassistant.googledrive.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.googledrive.dto.GoogleDriveAuthUrlResponse;
import vn.studyassistant.googledrive.dto.GoogleDriveFileItem;
import vn.studyassistant.googledrive.dto.GoogleDrivePickerTokenResponse;
import vn.studyassistant.googledrive.dto.GoogleDriveStatusResponse;
import vn.studyassistant.googledrive.entity.UserGoogleDriveToken;
import vn.studyassistant.googledrive.repository.UserGoogleDriveTokenRepository;

@Service
public class GoogleDriveService {

	private static final String GOOGLE_AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
	private static final String DEFAULT_SCOPE =
			"https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/userinfo.email";
	private static final Duration REFRESH_BUFFER = Duration.ofMinutes(2);

	private final UserGoogleDriveTokenRepository tokenRepository;
	private final GoogleDriveApiClient apiClient;
	private final GoogleDriveTokenCrypto tokenCrypto;
	private final GoogleDriveOAuthStateService stateService;
	private final String clientId;
	private final String clientSecret;
	private final String apiKey;
	private final String appId;
	private final String redirectUri;
	private final String folderName;
	private final Clock clock;

	@Autowired
	public GoogleDriveService(
			UserGoogleDriveTokenRepository tokenRepository,
			GoogleDriveApiClient apiClient,
			GoogleDriveTokenCrypto tokenCrypto,
			GoogleDriveOAuthStateService stateService,
			@Value("${app.google-drive.client-id:}") String clientId,
			@Value("${app.google-drive.client-secret:}") String clientSecret,
			@Value("${app.google-drive.api-key:}") String apiKey,
			@Value("${app.google-drive.app-id:}") String appId,
			@Value("${app.google-drive.redirect-uri:http://localhost:8080/api/integrations/google-drive/callback}") String redirectUri,
			@Value("${app.google-drive.folder-name:AI Study Assistant}") String folderName) {
		this(tokenRepository, apiClient, tokenCrypto, stateService,
				clientId, clientSecret, apiKey, appId, redirectUri, folderName, Clock.systemUTC());
	}

	GoogleDriveService(
			UserGoogleDriveTokenRepository tokenRepository,
			GoogleDriveApiClient apiClient,
			GoogleDriveTokenCrypto tokenCrypto,
			GoogleDriveOAuthStateService stateService,
			String clientId,
			String clientSecret,
			String apiKey,
			String appId,
			String redirectUri,
			String folderName,
			Clock clock) {
		this.tokenRepository = tokenRepository;
		this.apiClient = apiClient;
		this.tokenCrypto = tokenCrypto;
		this.stateService = stateService;
		this.clientId = trimOrEmpty(clientId);
		this.clientSecret = trimOrEmpty(clientSecret);
		this.apiKey = trimOrEmpty(apiKey);
		this.appId = trimOrEmpty(appId);
		this.redirectUri = trimOrEmpty(redirectUri);
		this.folderName = folderName == null || folderName.isBlank() ? "AI Study Assistant" : folderName.trim();
		this.clock = clock;
	}

	public boolean isConfigured() {
		return !clientId.isBlank() && !clientSecret.isBlank();
	}

	@Transactional(readOnly = true)
	public GoogleDriveStatusResponse getStatus(UUID userId) {
		boolean configured = isConfigured();
		UserGoogleDriveToken token = configured ? tokenRepository.findById(userId).orElse(null) : null;
		boolean connected = token != null;
		boolean pickerEnabled = configured && !apiKey.isBlank();
		return new GoogleDriveStatusResponse(
				configured,
				connected,
				token != null ? token.getGoogleEmail() : null,
				pickerEnabled,
				configured ? clientId : null,
				pickerEnabled ? apiKey : null,
				pickerEnabled && !appId.isBlank() ? appId : null,
				token != null ? token.getAppFolderId() : null);
	}

	public GoogleDriveAuthUrlResponse buildAuthUrl(UUID userId, String returnTo) {
		ensureConfigured();
		String state = stateService.createState(userId, returnTo);
		String url = GOOGLE_AUTH_URL
				+ "?client_id=" + urlEncode(clientId)
				+ "&redirect_uri=" + urlEncode(redirectUri)
				+ "&response_type=code"
				+ "&scope=" + urlEncode(DEFAULT_SCOPE)
				+ "&access_type=offline"
				+ "&prompt=consent"
				+ "&state=" + urlEncode(state);
		return new GoogleDriveAuthUrlResponse(url);
	}

	@Transactional
	public String handleCallback(String code, String state) {
		ensureConfigured();
		if (code == null || code.isBlank()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu mã xác thực Google Drive.");
		}
		GoogleDriveOAuthStateService.VerifiedState verified;
		try {
			verified = stateService.verifyAndConsume(state);
		} catch (IllegalArgumentException exception) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage());
		}

		GoogleDriveApiClient.TokenResponse tokenResponse =
				apiClient.exchangeCode(code, clientId, clientSecret, redirectUri);
		String email = apiClient.fetchUserEmail(tokenResponse.accessToken());
		Instant expiresAt = clock.instant().plusSeconds(Math.max(60L, tokenResponse.expiresInSeconds()));
		String accessEnc = tokenCrypto.encrypt(tokenResponse.accessToken());
		String refreshEnc = tokenResponse.refreshToken() == null
				? null
				: tokenCrypto.encrypt(tokenResponse.refreshToken());
		String scope = tokenResponse.scope() == null || tokenResponse.scope().isBlank()
				? DEFAULT_SCOPE
				: tokenResponse.scope();

		UserGoogleDriveToken entity = tokenRepository.findById(verified.userId()).orElse(null);
		if (entity == null) {
			entity = new UserGoogleDriveToken(
					verified.userId(), email, accessEnc, refreshEnc, expiresAt, scope, null);
		} else {
			entity.updateTokens(accessEnc, refreshEnc, expiresAt, scope);
			entity.updateEmail(email);
		}
		tokenRepository.save(entity);
		return verified.returnTo();
	}

	@Transactional
	public void disconnect(UUID userId) {
		UserGoogleDriveToken entity = tokenRepository.findById(userId).orElse(null);
		if (entity == null) {
			return;
		}
		try {
			String tokenToRevoke = entity.getRefreshTokenEnc() != null
					? tokenCrypto.decrypt(entity.getRefreshTokenEnc())
					: tokenCrypto.decrypt(entity.getAccessTokenEnc());
			apiClient.revokeToken(tokenToRevoke);
		} catch (RuntimeException ignored) {
			// Best-effort revoke.
		}
		tokenRepository.delete(entity);
	}

	@Transactional
	public GoogleDrivePickerTokenResponse getPickerToken(UUID userId) {
		ensureConfigured();
		UserGoogleDriveToken entity = requireConnectedToken(userId);
		String accessToken = ensureFreshAccessToken(entity, false);
		return new GoogleDrivePickerTokenResponse(accessToken, entity.getTokenExpiresAt());
	}

	@Transactional
	public List<GoogleDriveFileItem> listFiles(UUID userId, String query) {
		ensureConfigured();
		return executeWithRetry(userId, accessToken -> apiClient.listSupportedFiles(accessToken, query, 50));
	}

	@Transactional
	public GoogleDriveApiClient.DriveFileMetadata uploadFileToDrive(
			UUID userId,
			String fileName,
			String mimeType,
			Path filePath,
			long fileSize) {
		ensureConfigured();
		return executeWithRetry(userId, accessToken -> {
			UserGoogleDriveToken entity = requireConnectedToken(userId);
			String folderId = entity.getAppFolderId();
			if (folderId == null || folderId.isBlank()) {
				folderId = apiClient.findOrCreateAppFolder(accessToken, folderName);
				entity.updateAppFolderId(folderId);
				tokenRepository.save(entity);
			}
			return apiClient.uploadFileResumable(accessToken, folderId, fileName, mimeType, filePath, fileSize);
		});
	}

	@Transactional
	public GoogleDriveApiClient.DriveFileMetadata getFileMetadata(UUID userId, String driveFileId) {
		ensureConfigured();
		return executeWithRetry(userId, accessToken -> apiClient.getFileMetadata(accessToken, driveFileId));
	}

	public GoogleDriveApiClient.DriveDownloadStream openFileStream(UUID userId, String driveFileId) {
		ensureConfigured();
		return executeWithRetry(userId, accessToken -> apiClient.openDownloadStream(accessToken, driveFileId));
	}

	public GoogleDriveApiClient.DriveDownloadStream openExportPdfStream(UUID userId, String driveFileId) {
		ensureConfigured();
		return executeWithRetry(userId, accessToken -> apiClient.openExportPdfStream(accessToken, driveFileId));
	}

	private <T> T executeWithRetry(UUID userId, Function<String, T> action) {
		UserGoogleDriveToken entity = requireConnectedToken(userId);
		String accessToken = ensureFreshAccessToken(entity, false);
		try {
			return action.apply(accessToken);
		} catch (GoogleDriveApiClient.DriveUnauthorizedException firstFailure) {
			String refreshed = ensureFreshAccessToken(entity, true);
			try {
				return action.apply(refreshed);
			} catch (GoogleDriveApiClient.DriveUnauthorizedException secondFailure) {
				throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
						"Phiên Google Drive đã hết hạn. Vui lòng kết nối lại.");
			}
		}
	}

	private String ensureFreshAccessToken(UserGoogleDriveToken entity, boolean forceRefresh) {
		Instant now = clock.instant();
		if (!forceRefresh && entity.getTokenExpiresAt().isAfter(now.plus(REFRESH_BUFFER))) {
			return tokenCrypto.decrypt(entity.getAccessTokenEnc());
		}
		if (entity.getRefreshTokenEnc() == null || entity.getRefreshTokenEnc().isBlank()) {
			throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
					"Phiên Google Drive đã hết hạn. Vui lòng kết nối lại.");
		}
		String refreshToken = tokenCrypto.decrypt(entity.getRefreshTokenEnc());
		GoogleDriveApiClient.TokenResponse refreshed =
				apiClient.refreshAccessToken(refreshToken, clientId, clientSecret);
		Instant expiresAt = now.plusSeconds(Math.max(60L, refreshed.expiresInSeconds()));
		entity.updateTokens(
				tokenCrypto.encrypt(refreshed.accessToken()),
				refreshed.refreshToken() == null ? null : tokenCrypto.encrypt(refreshed.refreshToken()),
				expiresAt,
				refreshed.scope());
		tokenRepository.save(entity);
		return refreshed.accessToken();
	}

	private UserGoogleDriveToken requireConnectedToken(UUID userId) {
		return tokenRepository.findById(userId)
				.orElseThrow(() -> new ResponseStatusException(
						HttpStatus.PRECONDITION_REQUIRED,
						"Bạn chưa kết nối Google Drive. Vui lòng kết nối trước khi sử dụng tính năng này."));
	}

	private void ensureConfigured() {
		if (!isConfigured()) {
			throw new ResponseStatusException(
					HttpStatus.SERVICE_UNAVAILABLE,
					"Tích hợp Google Drive chưa được cấu hình trên máy chủ (thiếu GOOGLE_DRIVE_CLIENT_ID / GOOGLE_DRIVE_CLIENT_SECRET).");
		}
	}

	private static String trimOrEmpty(String value) {
		return value == null ? "" : value.trim();
	}

	private static String urlEncode(String value) {
		return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
	}
}
