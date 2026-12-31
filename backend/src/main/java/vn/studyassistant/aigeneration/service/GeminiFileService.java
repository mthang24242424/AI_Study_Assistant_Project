package vn.studyassistant.aigeneration.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class GeminiFileService {

	private static final Logger logger = LoggerFactory.getLogger(GeminiFileService.class);
	private static final Duration EXPIRY_BUFFER = Duration.ofMinutes(5);
	private static final Duration DEFAULT_TTL = Duration.ofHours(47);
	private static final int MAX_POLL_ATTEMPTS = 30;

	@FunctionalInterface
	public interface InputStreamSupplier {
		InputStream open() throws IOException;
	}

	public record CachedFile(String uri, String mimeType, String name, Instant expiresAt) {
		boolean isUsable(Instant now) {
			return now.plus(EXPIRY_BUFFER).isBefore(expiresAt);
		}
	}

	private final ObjectMapper objectMapper;
	private final HttpClient httpClient;
	private final String apiKey;
	private final String baseUrl;
	private final String uploadStartUrl;
	private final Clock clock;
	private final ConcurrentHashMap<UUID, CachedFile> cache = new ConcurrentHashMap<>();
	private final ConcurrentHashMap<String, CachedFile> sliceCache = new ConcurrentHashMap<>();

	@Autowired
	public GeminiFileService(
			ObjectMapper objectMapper,
			@Value("${app.gemini.api-key:}") String apiKey,
			@Value("${app.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
			@Value("${app.gemini.timeout:PT90S}") Duration timeout) {
		this(objectMapper, apiKey, baseUrl, timeout, Clock.systemUTC());
	}

	GeminiFileService(
			ObjectMapper objectMapper,
			String apiKey,
			String baseUrl,
			Duration timeout,
			Clock clock) {
		this.objectMapper = objectMapper;
		this.apiKey = apiKey == null ? "" : apiKey;
		String normalizedBase = (baseUrl == null ? "https://generativelanguage.googleapis.com/v1beta" : baseUrl)
				.replaceAll("/+$", "");
		this.baseUrl = normalizedBase;
		String origin = normalizedBase.endsWith("/v1beta")
				? normalizedBase.substring(0, normalizedBase.length() - "/v1beta".length())
				: normalizedBase;
		this.uploadStartUrl = origin + "/upload/v1beta/files";
		this.httpClient = HttpClient.newBuilder()
				.connectTimeout(Duration.ofSeconds(10))
				.build();
		this.clock = clock;
	}

	public boolean isConfigured() {
		return !apiKey.isBlank();
	}

	public CachedFile getOrUploadPdf(UUID documentId, String displayName, byte[] pdfBytes) {
		return getOrUploadFile(
				documentId,
				displayName,
				"application/pdf",
				pdfBytes.length,
				() -> new ByteArrayInputStream(pdfBytes));
	}

	public CachedFile getOrUploadFile(
			UUID documentId,
			String displayName,
			String mimeType,
			long contentLength,
			InputStreamSupplier streamSupplier) {
		if (!isConfigured()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		Instant now = clock.instant();
		CachedFile existing = documentId == null ? null : cache.get(documentId);
		if (existing != null && existing.isUsable(now)) {
			return existing;
		}
		String normalizedMime = (mimeType == null || mimeType.isBlank()) ? "application/octet-stream" : mimeType;
		CachedFile uploaded = uploadResumable(displayName, normalizedMime, contentLength, streamSupplier);
		if (documentId != null) {
			cache.put(documentId, uploaded);
		}
		return uploaded;
	}

	public CachedFile getOrUploadSlicedPdf(String cacheKey, String displayName, byte[] pdfBytes) {
		if (!isConfigured()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		Instant now = clock.instant();
		CachedFile existing = cacheKey == null ? null : sliceCache.get(cacheKey);
		if (existing != null && existing.isUsable(now)) {
			return existing;
		}
		CachedFile uploaded = uploadResumable(
				displayName,
				"application/pdf",
				pdfBytes.length,
				() -> new ByteArrayInputStream(pdfBytes));
		if (cacheKey != null) {
			sliceCache.put(cacheKey, uploaded);
		}
		return uploaded;
	}

	public void evict(UUID documentId) {
		if (documentId != null) {
			cache.remove(documentId);
			String prefix = documentId + ":";
			sliceCache.keySet().removeIf(key -> key.startsWith(prefix));
		}
	}

	private CachedFile uploadResumable(
			String displayName,
			String mimeType,
			long contentLength,
			InputStreamSupplier streamSupplier) {
		try {
			String safeName = displayName == null || displayName.isBlank() ? "document" : displayName.trim();
			String metadataJson = objectMapper.writeValueAsString(
					java.util.Map.of("file", java.util.Map.of("display_name", safeName)));

			HttpRequest.Builder startBuilder = HttpRequest.newBuilder(URI.create(uploadStartUrl))
					.timeout(Duration.ofSeconds(30))
					.header("x-goog-api-key", apiKey)
					.header("X-Goog-Upload-Protocol", "resumable")
					.header("X-Goog-Upload-Command", "start")
					.header("X-Goog-Upload-Header-Content-Type", mimeType)
					.header("Content-Type", "application/json");
			if (contentLength > 0) {
				startBuilder.header("X-Goog-Upload-Header-Content-Length", String.valueOf(contentLength));
			}
			HttpRequest startRequest = startBuilder
					.POST(HttpRequest.BodyPublishers.ofString(metadataJson))
					.build();

			HttpResponse<String> startResponse = httpClient.send(startRequest, HttpResponse.BodyHandlers.ofString());
			if (startResponse.statusCode() < 200 || startResponse.statusCode() >= 300) {
				logger.warn("Gemini File API start HTTP {}: {}", startResponse.statusCode(), startResponse.body());
				throw new GeminiException(HttpStatus.BAD_GATEWAY,
						"Không thể khởi tạo tải tệp lên Gemini (HTTP " + startResponse.statusCode() + ").");
			}

			String uploadUrl = startResponse.headers().firstValue("x-goog-upload-url")
					.orElseThrow(() -> new GeminiException(HttpStatus.BAD_GATEWAY,
							"Gemini File API không trả về đường dẫn tải lên."));

			HttpRequest uploadRequest = HttpRequest.newBuilder(URI.create(uploadUrl))
					.timeout(Duration.ofMinutes(3))
					.header("X-Goog-Upload-Offset", "0")
					.header("X-Goog-Upload-Command", "upload, finalize")
					.header("Content-Type", mimeType)
					.POST(HttpRequest.BodyPublishers.ofInputStream(() -> {
						try {
							return streamSupplier.open();
						} catch (IOException exception) {
							throw new java.io.UncheckedIOException(exception);
						}
					}))
					.build();

			HttpResponse<String> uploadResponse = httpClient.send(uploadRequest, HttpResponse.BodyHandlers.ofString());
			if (uploadResponse.statusCode() < 200 || uploadResponse.statusCode() >= 300) {
				logger.warn("Gemini File API upload HTTP {}: {}", uploadResponse.statusCode(), uploadResponse.body());
				throw new GeminiException(HttpStatus.BAD_GATEWAY,
						"Không thể tải tệp lên Gemini (HTTP " + uploadResponse.statusCode() + ").");
			}

			JsonNode fileNode = objectMapper.readTree(uploadResponse.body()).path("file");
			String uri = fileNode.path("uri").asText("");
			String name = fileNode.path("name").asText("");
			String state = fileNode.path("state").asText("ACTIVE");
			String returnedMime = fileNode.path("mimeType").asText(mimeType);
			String expirationRaw = fileNode.path("expirationTime").asText("");

			if (uri.isBlank()) {
				throw new GeminiException(HttpStatus.BAD_GATEWAY, "Gemini File API không trả về URI tệp.");
			}

			if ("PROCESSING".equalsIgnoreCase(state) && !name.isBlank()) {
				state = waitForActive(name);
			}
			if ("PROCESSING".equalsIgnoreCase(state)) {
				throw new GeminiException(HttpStatus.GATEWAY_TIMEOUT,
						"Gemini mất quá nhiều thời gian xử lý tệp này.");
			}
			if ("FAILED".equalsIgnoreCase(state)) {
				throw new GeminiException(HttpStatus.BAD_GATEWAY, "Gemini không thể xử lý tệp này.");
			}

			Instant expiresAt = parseExpiration(expirationRaw);
			return new CachedFile(uri, returnedMime, name, expiresAt);
		} catch (GeminiException exception) {
			throw exception;
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Quá trình tải tệp lên AI bị gián đoạn.");
		} catch (Exception exception) {
			logger.warn("Gemini File API error: {}", exception.getMessage());
			throw new GeminiException(HttpStatus.BAD_GATEWAY, "Không thể tải tệp lên dịch vụ AI.");
		}
	}

	private String waitForActive(String fileName) throws Exception {
		String pollUrl = baseUrl + "/" + fileName;
		String state = "PROCESSING";
		for (int attempt = 0; attempt < MAX_POLL_ATTEMPTS && "PROCESSING".equalsIgnoreCase(state); attempt++) {
			Thread.sleep(1000);
			HttpRequest request = HttpRequest.newBuilder(URI.create(pollUrl))
					.timeout(Duration.ofSeconds(15))
					.header("x-goog-api-key", apiKey)
					.GET()
					.build();
			HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() >= 200 && response.statusCode() < 300) {
				state = objectMapper.readTree(response.body()).path("state").asText("ACTIVE");
			} else {
				logger.warn("Gemini File API poll HTTP {}: {}", response.statusCode(), response.body());
				break;
			}
		}
		return state;
	}

	private Instant parseExpiration(String raw) {
		if (raw != null && !raw.isBlank()) {
			try {
				return Instant.parse(raw);
			} catch (Exception ignored) {
				// Fall back to default TTL.
			}
		}
		return clock.instant().plus(DEFAULT_TTL);
	}
}
