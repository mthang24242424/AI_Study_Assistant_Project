package vn.studyassistant.aigeneration.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Component
public class GeminiClient {
	private static final Logger logger = LoggerFactory.getLogger(GeminiClient.class);
	private final RestClient client;
	private final ObjectMapper objectMapper;
	private final String apiKey;
	private final URI endpoint;
	private final List<ModelEndpoint> endpoints;
	private final int maxOutputTokens;

	public GeminiClient(
			ObjectMapper objectMapper,
			String apiKey,
			String model,
			String baseUrl,
			Duration timeout) {
		this(objectMapper, apiKey, model, baseUrl, timeout, 0, "");
	}

	public GeminiClient(
			ObjectMapper objectMapper,
			String apiKey,
			String model,
			String baseUrl,
			Duration timeout,
			int maxOutputTokens) {
		this(objectMapper, apiKey, model, baseUrl, timeout, maxOutputTokens, "");
	}

	@Autowired
	public GeminiClient(
			ObjectMapper objectMapper,
			@Value("${app.gemini.api-key:}") String apiKey,
			@Value("${app.gemini.model:gemini-3.5-flash-lite}") String model,
			@Value("${app.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
			@Value("${app.gemini.timeout:PT90S}") Duration timeout,
			@Value("${app.gemini.max-output-tokens:0}") int maxOutputTokens,
			@Value("${app.gemini.fallback-models:}") String fallbackModels) {
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
		requestFactory.setReadTimeout(timeout);
		this.client = RestClient.builder().requestFactory(requestFactory).build();
		this.objectMapper = objectMapper;
		this.apiKey = apiKey;
		this.endpoint = URI.create(baseUrl + "/models/" + model + ":generateContent");
		this.endpoints = buildEndpoints(baseUrl, model, fallbackModels);
		this.maxOutputTokens = Math.max(0, maxOutputTokens);
	}

	private List<ModelEndpoint> buildEndpoints(String baseUrl, String primaryModel, String fallbackModels) {
		Set<String> names = new LinkedHashSet<>();
		if (primaryModel != null && !primaryModel.isBlank()) {
			names.add(primaryModel.strip());
		}
		if (fallbackModels != null && !fallbackModels.isBlank()) {
			for (String candidate : fallbackModels.split(",")) {
				String trimmed = candidate.strip();
				if (!trimmed.isEmpty()) {
					names.add(trimmed);
				}
			}
		}
		List<ModelEndpoint> list = new ArrayList<>(names.size());
		for (String name : names) {
			list.add(new ModelEndpoint(name, URI.create(baseUrl + "/models/" + name + ":generateContent")));
		}
		return List.copyOf(list);
	}

	private record ModelEndpoint(String model, URI uri) {
	}

	public boolean isConfigured() {
		return !apiKey.isBlank();
	}

	public String extractTextFromImages(List<byte[]> jpegPages) {
		if (apiKey.isBlank() || jpegPages == null || jpegPages.isEmpty()) {
			return "";
		}
		List<Map<String, Object>> parts = new ArrayList<>();
		parts.add(Map.of("text", "Trích xuất toàn bộ nội dung văn bản từ các trang tài liệu sau theo đúng thứ tự:"));
		for (byte[] pageBytes : jpegPages) {
			parts.add(Map.of(
					"inlineData",
					Map.of(
							"mimeType", "image/jpeg",
							"data", Base64.getEncoder().encodeToString(pageBytes))));
		}
		Map<String, Object> body = Map.of(
				"systemInstruction", Map.of("parts", List.of(Map.of("text",
						"Bạn là công cụ OCR chính xác. Hãy đọc toàn bộ chữ (bao gồm tiếng Việt có dấu, tiêu đề, mục lục, bảng biểu) từ các trang ảnh tài liệu và trả về văn bản thuần. Không thêm bình luận hay markdown thừa."))),
				"contents", List.of(Map.of("role", "user", "parts", parts)));
		int maxAttempts = 2;
		for (int attempt = 1; attempt <= maxAttempts; attempt++) {
			try {
				String response = client.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
						.header("x-goog-api-key", apiKey).body(body).retrieve().body(String.class);
				JsonNode root = objectMapper.readTree(response);
				JsonNode candidate = root.path("candidates").path(0);
				String finishReason = candidate.path("finishReason").asText("");
				if (!finishReason.isBlank() && !"STOP".equalsIgnoreCase(finishReason)) {
					logger.warn("Gemini generate finished with finishReason={}", finishReason);
				}
				JsonNode text = candidate.path("content").path("parts").path(0).path("text");
				return text.isTextual() ? text.asText().strip() : "";
			} catch (RestClientResponseException exception) {
				int code = exception.getStatusCode().value();
				logger.warn("Gemini OCR HTTP {}: {}", code, exception.getResponseBodyAsString());
				if (code == 503 && attempt < maxAttempts) {
					try { Thread.sleep(1500); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
					continue;
				}
				if (code == 429) {
					throw new GeminiException(HttpStatus.TOO_MANY_REQUESTS,
							"Gemini đang giới hạn lượt gọi khi OCR PDF ảnh, vui lòng thử lại sau ít phút.");
				}
				if (code == 400 || code == 401 || code == 403) {
					throw new GeminiException(HttpStatus.BAD_GATEWAY,
							"GEMINI_API_KEY không hợp lệ hoặc chưa có quyền (HTTP " + code + ").");
				}
				if (code >= 500) {
					throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE,
							"Máy chủ Gemini đang quá tải tạm thời (HTTP " + code + "). Vui lòng thử lại sau vài giây.");
				}
				throw new GeminiException(HttpStatus.BAD_GATEWAY,
						"Gemini không thể OCR PDF ảnh (HTTP " + code + ").");
			} catch (ResourceAccessException exception) {
				logger.warn("Gemini OCR timeout/network error: {}", exception.getMessage());
				throw new GeminiException(HttpStatus.GATEWAY_TIMEOUT,
						"OCR PDF ảnh quá thời gian chờ. Hãy thử file ít trang hơn.");
			} catch (Exception exception) {
				logger.warn("Gemini OCR unexpected error: {}", exception.getMessage());
				throw new GeminiException(HttpStatus.BAD_GATEWAY, "Không thể OCR tài liệu PDF dạng ảnh qua Gemini");
			}
		}
		return "";
	}

	public record ChatTurn(
			String role,
			String text,
			String imageBase64,
			String imageMimeType,
			String fileUri,
			String fileMimeType) {
		public ChatTurn(String role, String text) {
			this(role, text, null, null, null, null);
		}

		public ChatTurn(String role, String text, String imageBase64, String imageMimeType) {
			this(role, text, imageBase64, imageMimeType, null, null);
		}
	}

	public String generateChat(String systemInstruction, List<ChatTurn> turns) {
		if (apiKey.isBlank()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		List<Map<String, Object>> contents = new ArrayList<>();
		for (ChatTurn turn : turns) {
			String geminiRole = "assistant".equalsIgnoreCase(turn.role()) || "model".equalsIgnoreCase(turn.role())
					? "model"
					: "user";
			List<Map<String, Object>> parts = new ArrayList<>();
			if (turn.fileUri() != null && !turn.fileUri().isBlank()) {
				String fileMime = turn.fileMimeType() == null || turn.fileMimeType().isBlank()
						? "application/pdf"
						: turn.fileMimeType();
				parts.add(Map.of(
						"fileData",
						Map.of("mimeType", fileMime, "fileUri", turn.fileUri())));
			}
			if (turn.imageBase64() != null && !turn.imageBase64().isBlank()) {
				String mimeType = turn.imageMimeType() == null || turn.imageMimeType().isBlank()
						? "image/jpeg"
						: turn.imageMimeType();
				parts.add(Map.of(
						"inlineData",
						Map.of("mimeType", mimeType, "data", turn.imageBase64())));
			}
			parts.add(Map.of("text", turn.text()));
			contents.add(Map.of(
					"role", geminiRole,
					"parts", parts));
		}
		Map<String, Object> body = Map.of(
				"systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
				"contents", contents);
		return executeGenerate(body);
	}

	public String generateFromFile(
			String systemInstruction,
			String userContent,
			String fileUri,
			String fileMimeType) {
		if (apiKey.isBlank()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		List<Map<String, Object>> parts = List.of(
				Map.of("fileData", Map.of("mimeType", fileMimeType, "fileUri", fileUri)),
				Map.of("text", userContent));
		Map<String, Object> body = Map.of(
				"systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
				"contents", List.of(Map.of("role", "user", "parts", parts)),
				"generationConfig", jsonGenerationConfig());
		return executeGenerate(body);
	}

	public String generate(PromptBuilder.Prompt prompt) {
		if (apiKey.isBlank()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		Map<String, Object> body = Map.of(
				"systemInstruction", Map.of("parts", List.of(Map.of("text", prompt.systemInstruction()))),
				"contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt.userContent())))),
				"generationConfig", jsonGenerationConfig());
		return executeGenerate(body);
	}

	private Map<String, Object> jsonGenerationConfig() {
		Map<String, Object> config = new LinkedHashMap<>();
		config.put("responseMimeType", "application/json");
		if (maxOutputTokens > 0) {
			config.put("maxOutputTokens", maxOutputTokens);
		}
		return config;
	}

	private String executeGenerate(Map<String, Object> body) {
		for (int endpointIndex = 0; endpointIndex < endpoints.size(); endpointIndex++) {
			ModelEndpoint target = endpoints.get(endpointIndex);
			boolean hasNextFallback = endpointIndex + 1 < endpoints.size();
			int maxAttempts = 3;
			for (int attempt = 1; attempt <= maxAttempts; attempt++) {
				try {
					String response = client.post().uri(target.uri()).contentType(MediaType.APPLICATION_JSON)
							.header("x-goog-api-key", apiKey).body(body).retrieve().body(String.class);
					JsonNode root = objectMapper.readTree(response);
					JsonNode candidate = root.path("candidates").path(0);
					String finishReason = candidate.path("finishReason").asText("");
					if (!finishReason.isBlank() && !"STOP".equalsIgnoreCase(finishReason)) {
						logger.warn("Gemini generate finished with finishReason={} (model={})", finishReason, target.model());
					}
					JsonNode text = candidate.path("content").path("parts").path(0).path("text");
					if (!text.isTextual() || text.asText().isBlank()) {
						logger.warn("Gemini generate returned empty/non-text candidate (model={}): {}", target.model(), response);
						throw new GeminiException(HttpStatus.BAD_GATEWAY, "Dịch vụ AI trả về kết quả không hợp lệ");
					}
					return text.asText();
				} catch (RestClientResponseException exception) {
					int code = exception.getStatusCode().value();
					String responseBody = exception.getResponseBodyAsString();
					logger.warn("Gemini generate HTTP {} (model={}, attempt {}/{}): {}",
							code, target.model(), attempt, maxAttempts, responseBody);
					boolean isTransient5xx = code == 500 || code == 502 || code == 503 || code == 504;
					if (isTransient5xx && attempt < maxAttempts) {
						long delayMs = attempt == 1 ? 1500L : 3000L;
						try {
							Thread.sleep(delayMs);
						} catch (InterruptedException interrupted) {
							Thread.currentThread().interrupt();
							throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE,
									"Quá trình gọi Gemini bị gián đoạn. Vui lòng thử lại.");
						}
						continue;
					}
					if ((isTransient5xx || code == 429) && hasNextFallback) {
						ModelEndpoint next = endpoints.get(endpointIndex + 1);
						logger.warn("Model {} failed with HTTP {}; switching to fallback model {}",
								target.model(), code, next.model());
						break;
					}
					if (code == 429) {
						String retryAfter = exception.getResponseHeaders() == null ? null
								: exception.getResponseHeaders().getFirst(org.springframework.http.HttpHeaders.RETRY_AFTER);
						long seconds = 30;
						try { if (retryAfter != null) seconds = Math.max(1, Long.parseLong(retryAfter)); } catch (NumberFormatException ignored) { }
						throw new GeminiException(HttpStatus.TOO_MANY_REQUESTS,
								"Dịch vụ AI đang giới hạn lượt gọi (HTTP 429), vui lòng thử lại sau",
								java.time.Instant.now().plusSeconds(seconds));
					}
					if (code == 401 || code == 403) {
						throw new GeminiException(HttpStatus.BAD_GATEWAY,
								"GEMINI_API_KEY không hợp lệ hoặc không có quyền truy cập model (HTTP " + code + ").");
					}
					if (code == 404) {
						throw new GeminiException(HttpStatus.BAD_GATEWAY,
								"Không tìm thấy model hoặc tệp trên Gemini (HTTP 404). Hãy kiểm tra GEMINI_MODEL.");
					}
					if (code == 400) {
						String detail = extractGeminiErrorMessage(responseBody);
						String message = detail.isBlank()
								? "Yêu cầu gửi tới Gemini không hợp lệ (HTTP 400)."
								: "Yêu cầu gửi tới Gemini không hợp lệ (HTTP 400): " + detail;
						throw new GeminiException(HttpStatus.BAD_GATEWAY, message);
					}
					if (exception.getStatusCode().is5xxServerError()) {
						throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE,
								"Máy chủ Gemini đang quá tải tạm thời (HTTP " + code + "). Vui lòng thử lại sau vài giây.");
					}
					throw new GeminiException(HttpStatus.BAD_GATEWAY,
							"Dịch vụ AI tạm thời không khả dụng (HTTP " + code + ").");
				} catch (ResourceAccessException exception) {
					logger.warn("Gemini generate timeout/network error (model={}): {}", target.model(), exception.getMessage());
					if (hasNextFallback) {
						ModelEndpoint next = endpoints.get(endpointIndex + 1);
						logger.warn("Model {} timed out; switching to fallback model {}", target.model(), next.model());
						break;
					}
					if (hasCause(exception, java.net.SocketTimeoutException.class) || hasCause(exception, HttpTimeoutException.class)) {
						throw new GeminiException(HttpStatus.GATEWAY_TIMEOUT, "Dịch vụ AI phản hồi quá thời gian");
					}
					throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể kết nối dịch vụ AI");
				} catch (GeminiException exception) {
					throw exception;
				} catch (Exception exception) {
					logger.warn("Gemini generate unexpected error (model={}): {}", target.model(), exception.getMessage());
					throw new GeminiException(HttpStatus.BAD_GATEWAY, "Dịch vụ AI trả về kết quả không hợp lệ");
				}
			}
		}
		throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI tạm thời không khả dụng");
	}

	private String extractGeminiErrorMessage(String responseBody) {
		if (responseBody == null || responseBody.isBlank()) {
			return "";
		}
		try {
			String msg = objectMapper.readTree(responseBody).path("error").path("message").asText("").strip();
			if (msg.length() > 160) {
				return msg.substring(0, 160) + "…";
			}
			return msg;
		} catch (Exception ignored) {
			return "";
		}
	}

	private boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
		for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
			if (type.isInstance(cause)) return true;
		}
		return false;
	}
}
