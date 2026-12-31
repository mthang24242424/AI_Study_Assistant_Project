package vn.studyassistant.googledrive.service;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.document.service.DocumentExtractionService;
import vn.studyassistant.googledrive.dto.GoogleDriveFileItem;

@Component
public class GoogleDriveApiClient {

	private static final Logger logger = LoggerFactory.getLogger(GoogleDriveApiClient.class);
	private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
	private static final String REVOKE_URL = "https://oauth2.googleapis.com/revoke";
	private static final String USERINFO_URL = "https://www.googleapis.com/oauth2/v2/userinfo";
	private static final String DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files";
	private static final String DRIVE_UPLOAD_URL = "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,name,mimeType,size,webViewLink";
	public static final String GOOGLE_DOC_MIME = "application/vnd.google-apps.document";
	public static final String GOOGLE_SLIDES_MIME = "application/vnd.google-apps.presentation";
	private static final String FOLDER_MIME = "application/vnd.google-apps.folder";
	private static final String SUPPORTED_MIME_FILTER = "(mimeType='application/pdf' or mimeType='text/plain' or mimeType='image/png' or mimeType='image/jpeg' or mimeType='image/webp' or mimeType='"
			+ GOOGLE_DOC_MIME + "' or mimeType='" + GOOGLE_SLIDES_MIME + "')";

	public static boolean isExportableWorkspaceMime(String mimeType) {
		return GOOGLE_DOC_MIME.equalsIgnoreCase(mimeType) || GOOGLE_SLIDES_MIME.equalsIgnoreCase(mimeType);
	}

	public record TokenResponse(String accessToken, String refreshToken, long expiresInSeconds, String scope) {
	}

	public record DriveFileMetadata(
			String id,
			String name,
			String mimeType,
			long size,
			String webViewLink,
			boolean trashed) {
	}

	public record DriveDownloadStream(InputStream stream, long contentLength, String contentType) implements AutoCloseable {
		@Override
		public void close() throws IOException {
			if (stream != null) {
				stream.close();
			}
		}
	}

	public static class DriveUnauthorizedException extends RuntimeException {
		public DriveUnauthorizedException(String message) {
			super(message);
		}
	}

	private final ObjectMapper objectMapper;
	private final HttpClient httpClient;

	@Autowired
	public GoogleDriveApiClient(ObjectMapper objectMapper) {
		this(objectMapper, HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(10))
				.build());
	}

	GoogleDriveApiClient(ObjectMapper objectMapper, HttpClient httpClient) {
		this.objectMapper = objectMapper;
		this.httpClient = httpClient;
	}

	public TokenResponse exchangeCode(String code, String clientId, String clientSecret, String redirectUri) {
		String form = "code=" + urlEncode(code)
				+ "&client_id=" + urlEncode(clientId)
				+ "&client_secret=" + urlEncode(clientSecret)
				+ "&redirect_uri=" + urlEncode(redirectUri)
				+ "&grant_type=authorization_code";
		return requestToken(form, "Không thể trao đổi mã xác thực Google Drive.");
	}

	public TokenResponse refreshAccessToken(String refreshToken, String clientId, String clientSecret) {
		String form = "refresh_token=" + urlEncode(refreshToken)
				+ "&client_id=" + urlEncode(clientId)
				+ "&client_secret=" + urlEncode(clientSecret)
				+ "&grant_type=refresh_token";
		return requestToken(form, "Không thể làm mới phiên kết nối Google Drive.");
	}

	public String fetchUserEmail(String accessToken) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(USERINFO_URL))
					.timeout(Duration.ofSeconds(15))
					.header("Authorization", "Bearer " + accessToken)
					.GET()
					.build();
			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() >= 200 && response.statusCode() < 300) {
				String email = objectMapper.readTree(response.body()).path("email").asText("");
				return email.isBlank() ? null : email;
			}
			logger.warn("Google userinfo HTTP {}: {}", response.statusCode(), response.body());
		} catch (Exception exception) {
			logger.warn("Unable to fetch Google user email: {}", exception.getMessage());
		}
		return null;
	}

	public void revokeToken(String token) {
		if (token == null || token.isBlank()) {
			return;
		}
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(REVOKE_URL))
					.timeout(Duration.ofSeconds(10))
					.header("Content-Type", "application/x-www-form-urlencoded")
					.POST(HttpRequest.BodyPublishers.ofString("token=" + urlEncode(token)))
					.build();
			httpClient.send(request, HttpResponse.BodyHandlers.discarding());
		} catch (Exception exception) {
			logger.debug("Ignoring Google token revoke error: {}", exception.getMessage());
		}
	}

	public String findOrCreateAppFolder(String accessToken, String folderName) {
		String escapedName = folderName.replace("'", "\\'");
		String q = "name='" + escapedName + "' and mimeType='" + FOLDER_MIME + "' and trashed=false";
		String searchUrl = DRIVE_FILES_URL + "?q=" + urlEncode(q) + "&fields=files(id,name)&pageSize=1";
		try {
			HttpRequest searchReq = HttpRequest.newBuilder(URI.create(searchUrl))
					.timeout(Duration.ofSeconds(15))
					.header("Authorization", "Bearer " + accessToken)
					.GET()
					.build();
			HttpResponse<String> searchRes = httpClient.send(searchReq, HttpResponse.BodyHandlers.ofString());
			checkUnauthorized(searchRes.statusCode());
			if (searchRes.statusCode() >= 200 && searchRes.statusCode() < 300) {
				JsonNode files = objectMapper.readTree(searchRes.body()).path("files");
				if (files.isArray() && !files.isEmpty()) {
					String existingId = files.get(0).path("id").asText("");
					if (!existingId.isBlank()) {
						return existingId;
					}
				}
			}

			String body = objectMapper.writeValueAsString(Map.of(
					"name", folderName,
					"mimeType", FOLDER_MIME));
			HttpRequest createReq = HttpRequest.newBuilder(URI.create(DRIVE_FILES_URL + "?fields=id"))
					.timeout(Duration.ofSeconds(15))
					.header("Authorization", "Bearer " + accessToken)
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(body))
					.build();
			HttpResponse<String> createRes = httpClient.send(createReq, HttpResponse.BodyHandlers.ofString());
			checkUnauthorized(createRes.statusCode());
			if (createRes.statusCode() < 200 || createRes.statusCode() >= 300) {
				logger.warn("Drive create folder HTTP {}: {}", createRes.statusCode(), createRes.body());
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể tạo thư mục trên Google Drive.");
			}
			String folderId = objectMapper.readTree(createRes.body()).path("id").asText("");
			if (folderId.isBlank()) {
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Google Drive không trả về mã thư mục.");
			}
			return folderId;
		} catch (DriveUnauthorizedException | ResponseStatusException exception) {
			throw exception;
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Thao tác Google Drive bị gián đoạn.");
		} catch (Exception exception) {
			logger.warn("Drive folder error: {}", exception.getMessage());
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể truy cập thư mục Google Drive.");
		}
	}

	public DriveFileMetadata uploadFileResumable(
			String accessToken,
			String folderId,
			String fileName,
			String mimeType,
			Path filePath,
			long fileSize) {
		try {
			Map<String, Object> metadata = new LinkedHashMap<>();
			metadata.put("name", fileName);
			if (folderId != null && !folderId.isBlank()) {
				metadata.put("parents", List.of(folderId));
			}
			String metadataJson = objectMapper.writeValueAsString(metadata);

			HttpRequest startRequest = HttpRequest.newBuilder(URI.create(DRIVE_UPLOAD_URL))
					.timeout(Duration.ofSeconds(30))
					.header("Authorization", "Bearer " + accessToken)
					.header("Content-Type", "application/json; charset=UTF-8")
					.header("X-Upload-Content-Type", mimeType)
					.header("X-Upload-Content-Length", String.valueOf(fileSize))
					.POST(HttpRequest.BodyPublishers.ofString(metadataJson))
					.build();
			HttpResponse<String> startResponse = httpClient.send(startRequest, HttpResponse.BodyHandlers.ofString());
			checkUnauthorized(startResponse.statusCode());
			if (startResponse.statusCode() < 200 || startResponse.statusCode() >= 300) {
				logger.warn("Drive resumable start HTTP {}: {}", startResponse.statusCode(), startResponse.body());
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
						"Không thể khởi tạo tải tệp lên Google Drive (HTTP " + startResponse.statusCode() + ").");
			}

			String uploadUrl = startResponse.headers().firstValue("location")
					.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_GATEWAY,
							"Google Drive không trả về URL tải lên."));

			HttpRequest uploadRequest = HttpRequest.newBuilder(URI.create(uploadUrl))
					.timeout(Duration.ofMinutes(3))
					.header("Content-Type", mimeType)
					.PUT(HttpRequest.BodyPublishers.ofFile(filePath))
					.build();
			HttpResponse<String> uploadResponse = httpClient.send(uploadRequest, HttpResponse.BodyHandlers.ofString());
			checkUnauthorized(uploadResponse.statusCode());
			if (uploadResponse.statusCode() < 200 || uploadResponse.statusCode() >= 300) {
				logger.warn("Drive resumable upload HTTP {}: {}", uploadResponse.statusCode(), uploadResponse.body());
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
						"Không thể tải tệp lên Google Drive (HTTP " + uploadResponse.statusCode() + ").");
			}
			JsonNode node = objectMapper.readTree(uploadResponse.body());
			return new DriveFileMetadata(
					node.path("id").asText(""),
					node.path("name").asText(fileName),
					node.path("mimeType").asText(mimeType),
					parseLong(node.path("size").asText(""), fileSize),
					emptyToNull(node.path("webViewLink").asText("")),
					false);
		} catch (DriveUnauthorizedException | ResponseStatusException exception) {
			throw exception;
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Quá trình tải tệp lên Google Drive bị gián đoạn.");
		} catch (Exception exception) {
			logger.warn("Drive upload error: {}", exception.getMessage());
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể tải tệp lên Google Drive.");
		}
	}

	public List<GoogleDriveFileItem> listSupportedFiles(String accessToken, String query, int pageSize) {
		StringBuilder q = new StringBuilder("trashed=false and ").append(SUPPORTED_MIME_FILTER);
		if (query != null && !query.isBlank()) {
			String escaped = query.trim().replace("'", "\\'");
			q.append(" and name contains '").append(escaped).append("'");
		}
		String url = DRIVE_FILES_URL
				+ "?q=" + urlEncode(q.toString())
				+ "&orderBy=modifiedTime%20desc"
				+ "&pageSize=" + Math.max(1, Math.min(100, pageSize))
				+ "&supportsAllDrives=true&includeItemsFromAllDrives=true"
				+ "&fields=files(id,name,mimeType,size,webViewLink,modifiedTime)";
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(url))
					.timeout(Duration.ofSeconds(20))
					.header("Authorization", "Bearer " + accessToken)
					.GET()
					.build();
			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			checkUnauthorized(response.statusCode());
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				logger.warn("Drive list files HTTP {}: {}", response.statusCode(), response.body());
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể lấy danh sách tệp từ Google Drive.");
			}
			List<GoogleDriveFileItem> items = new ArrayList<>();
			JsonNode files = objectMapper.readTree(response.body()).path("files");
			if (files.isArray()) {
				for (JsonNode node : files) {
					String mime = node.path("mimeType").asText("");
					String fileType = isExportableWorkspaceMime(mime)
							? "PDF"
							: DocumentExtractionService.fileTypeFromMime(mime);
					if (fileType == null) {
						continue;
					}
					items.add(new GoogleDriveFileItem(
							node.path("id").asText(""),
							node.path("name").asText(""),
							mime,
							fileType,
							parseLong(node.path("size").asText(""), 0L),
							emptyToNull(node.path("webViewLink").asText("")),
							emptyToNull(node.path("modifiedTime").asText(""))));
				}
			}
			return items;
		} catch (DriveUnauthorizedException | ResponseStatusException exception) {
			throw exception;
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Thao tác Google Drive bị gián đoạn.");
		} catch (Exception exception) {
			logger.warn("Drive list error: {}", exception.getMessage());
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể lấy danh sách tệp từ Google Drive.");
		}
	}

	public DriveFileMetadata getFileMetadata(String accessToken, String driveFileId) {
		String url = DRIVE_FILES_URL + "/" + urlEncode(driveFileId)
				+ "?supportsAllDrives=true&fields=id,name,mimeType,size,webViewLink,trashed";
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(url))
					.timeout(Duration.ofSeconds(15))
					.header("Authorization", "Bearer " + accessToken)
					.GET()
					.build();
			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			checkUnauthorized(response.statusCode());
			if (response.statusCode() == 404) {
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp trên Google Drive.");
			}
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				logger.warn("Drive metadata HTTP {}: {}", response.statusCode(), response.body());
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể đọc thông tin tệp trên Google Drive.");
			}
			JsonNode node = objectMapper.readTree(response.body());
			return new DriveFileMetadata(
					node.path("id").asText(driveFileId),
					node.path("name").asText("document"),
					node.path("mimeType").asText("application/octet-stream"),
					parseLong(node.path("size").asText(""), 0L),
					emptyToNull(node.path("webViewLink").asText("")),
					node.path("trashed").asBoolean(false));
		} catch (DriveUnauthorizedException | ResponseStatusException exception) {
			throw exception;
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Thao tác Google Drive bị gián đoạn.");
		} catch (Exception exception) {
			logger.warn("Drive metadata error: {}", exception.getMessage());
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể đọc thông tin tệp trên Google Drive.");
		}
	}

	public DriveDownloadStream openDownloadStream(String accessToken, String driveFileId) {
		String url = DRIVE_FILES_URL + "/" + urlEncode(driveFileId) + "?alt=media&supportsAllDrives=true";
		return openStreamFromUrl(accessToken, url);
	}

	public DriveDownloadStream openExportPdfStream(String accessToken, String driveFileId) {
		String url = DRIVE_FILES_URL + "/" + urlEncode(driveFileId) + "/export?mimeType=application%2Fpdf";
		return openStreamFromUrl(accessToken, url);
	}

	private DriveDownloadStream openStreamFromUrl(String accessToken, String url) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(url))
					.timeout(Duration.ofMinutes(2))
					.header("Authorization", "Bearer " + accessToken)
					.GET()
					.build();
			HttpResponse<InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
			int status = response.statusCode();
			if (status == 401) {
				closeQuietly(response.body());
				throw new DriveUnauthorizedException("Google Drive token hết hạn");
			}
			if (status == 404) {
				closeQuietly(response.body());
				throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp trên Google Drive.");
			}
			if (status < 200 || status >= 300) {
				closeQuietly(response.body());
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
						"Không thể tải tệp từ Google Drive (HTTP " + status + ").");
			}
			long contentLength = response.headers().firstValueAsLong("content-length").orElse(-1L);
			String contentType = response.headers().firstValue("content-type").orElse("application/octet-stream");
			return new DriveDownloadStream(response.body(), contentLength, contentType);
		} catch (DriveUnauthorizedException | ResponseStatusException exception) {
			throw exception;
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Quá trình đọc tệp từ Google Drive bị gián đoạn.");
		} catch (Exception exception) {
			logger.warn("Drive download stream error: {}", exception.getMessage());
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể đọc tệp từ Google Drive.");
		}
	}

	private TokenResponse requestToken(String formBody, String errorMessage) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(TOKEN_URL))
					.timeout(Duration.ofSeconds(20))
					.header("Content-Type", "application/x-www-form-urlencoded")
					.POST(HttpRequest.BodyPublishers.ofString(formBody))
					.build();
			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() < 200 || response.statusCode() >= 300) {
				logger.warn("Google OAuth token HTTP {}: {}", response.statusCode(), response.body());
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, errorMessage);
			}
			JsonNode node = objectMapper.readTree(response.body());
			String accessToken = node.path("access_token").asText("");
			if (accessToken.isBlank()) {
				throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, errorMessage);
			}
			return new TokenResponse(
					accessToken,
					emptyToNull(node.path("refresh_token").asText("")),
					node.path("expires_in").asLong(3600L),
					emptyToNull(node.path("scope").asText("")));
		} catch (ResponseStatusException exception) {
			throw exception;
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Kết nối Google OAuth bị gián đoạn.");
		} catch (Exception exception) {
			logger.warn("Google OAuth token error: {}", exception.getMessage());
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, errorMessage);
		}
	}

	private static void checkUnauthorized(int statusCode) {
		if (statusCode == 401) {
			throw new DriveUnauthorizedException("Google Drive token hết hạn");
		}
	}

	private static void closeQuietly(InputStream stream) {
		if (stream != null) {
			try {
				stream.close();
			} catch (IOException ignored) {
			}
		}
	}

	private static long parseLong(String value, long fallback) {
		if (value == null || value.isBlank()) {
			return fallback;
		}
		try {
			return Long.parseLong(value.trim());
		} catch (NumberFormatException ignored) {
			return fallback;
		}
	}

	private static String emptyToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	private static String urlEncode(String value) {
		return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
	}
}
