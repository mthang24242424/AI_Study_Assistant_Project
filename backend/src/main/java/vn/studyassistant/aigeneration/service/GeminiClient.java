package vn.studyassistant.aigeneration.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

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
	private static final Duration HTTP_ERROR_COOLDOWN = Duration.ofSeconds(90);
	private static final Duration TIMEOUT_COOLDOWN = Duration.ofSeconds(180);
	private final RestClient client;
	private final RestClient failFastClient;
	private final RestClient verifierClient;
	private final ObjectMapper objectMapper;
	private final String apiKey;
	private final URI endpoint;
	private final List<ModelEndpoint> endpoints;
	private final List<ModelEndpoint> verifierEndpoints;
	private final int maxOutputTokens;
	private final String thinkingLevel;
	private final ConcurrentHashMap<String, Instant> modelCooldownUntil = new ConcurrentHashMap<>();

	public GeminiClient(
			ObjectMapper objectMapper,
			String apiKey,
			String model,
			String baseUrl,
			Duration timeout) {
		this(objectMapper, apiKey, model, baseUrl, timeout, 0, "", "LOW");
	}

	public GeminiClient(
			ObjectMapper objectMapper,
			String apiKey,
			String model,
			String baseUrl,
			Duration timeout,
			int maxOutputTokens) {
		this(objectMapper, apiKey, model, baseUrl, timeout, maxOutputTokens, "", "LOW");
	}

	public GeminiClient(
			ObjectMapper objectMapper,
			String apiKey,
			String model,
			String baseUrl,
			Duration timeout,
			int maxOutputTokens,
			String fallbackModels) {
		this(objectMapper, apiKey, model, baseUrl, timeout, maxOutputTokens, fallbackModels, "LOW", "");
	}

	public GeminiClient(
			ObjectMapper objectMapper,
			String apiKey,
			String model,
			String baseUrl,
			Duration timeout,
			int maxOutputTokens,
			String fallbackModels,
			String thinkingLevel) {
		this(objectMapper, apiKey, model, baseUrl, timeout, maxOutputTokens, fallbackModels, thinkingLevel, "");
	}

	@Autowired
	public GeminiClient(
			ObjectMapper objectMapper,
			@Value("${app.gemini.api-key:}") String apiKey,
			@Value("${app.gemini.model:gemini-3.5-flash-lite}") String model,
			@Value("${app.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
			@Value("${app.gemini.timeout:PT180S}") Duration timeout,
			@Value("${app.gemini.max-output-tokens:0}") int maxOutputTokens,
			@Value("${app.gemini.fallback-models:}") String fallbackModels,
			@Value("${app.gemini.thinking-level:LOW}") String thinkingLevel,
			@Value("${app.gemini.verifier-model:}") String verifierModel) {
		Duration effectiveTimeout = (timeout == null || timeout.toSeconds() < 15)
				? Duration.ofSeconds(150)
				: timeout;
		Duration failFastTimeout = Duration.ofSeconds(Math.min(effectiveTimeout.toSeconds(), 75));
		Duration verifierTimeout = Duration.ofSeconds(Math.min(effectiveTimeout.toSeconds(), 50));
		HttpClient httpClient = HttpClient.newBuilder()
				.version(HttpClient.Version.HTTP_1_1)
				.connectTimeout(Duration.ofSeconds(15))
				.build();
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
		requestFactory.setReadTimeout(effectiveTimeout);
		JdkClientHttpRequestFactory failFastFactory = new JdkClientHttpRequestFactory(httpClient);
		failFastFactory.setReadTimeout(failFastTimeout);
		JdkClientHttpRequestFactory verifierFactory = new JdkClientHttpRequestFactory(httpClient);
		verifierFactory.setReadTimeout(verifierTimeout);
		this.client = RestClient.builder().requestFactory(requestFactory).build();
		this.failFastClient = RestClient.builder().requestFactory(failFastFactory).build();
		this.verifierClient = RestClient.builder().requestFactory(verifierFactory).build();
		this.objectMapper = objectMapper;
		this.apiKey = apiKey;
		this.endpoint = URI.create(baseUrl + "/models/" + model + ":generateContent");
		this.endpoints = buildEndpoints(baseUrl, model, fallbackModels);
		this.verifierEndpoints = buildVerifierEndpoints(baseUrl, verifierModel, this.endpoints);
		this.maxOutputTokens = Math.max(0, maxOutputTokens);
		this.thinkingLevel = normalizeThinkingLevel(thinkingLevel);
	}

	private static String normalizeThinkingLevel(String raw) {
		if (raw == null || raw.isBlank()) {
			return "";
		}
		String normalized = raw.strip().toUpperCase();
		if ("NONE".equals(normalized) || "DEFAULT".equals(normalized)) {
			return "";
		}
		return normalized;
	}

	private Map<String, Object> buildThinkingConfig() {
		if (thinkingLevel.isBlank()) {
			return null;
		}
		return Map.of("thinkingLevel", thinkingLevel);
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

	private List<ModelEndpoint> buildVerifierEndpoints(
			String baseUrl, String verifierModel, List<ModelEndpoint> baseEndpoints) {
		if (verifierModel == null || verifierModel.isBlank()) {
			return baseEndpoints;
		}
		String primary = verifierModel.strip();
		List<ModelEndpoint> result = new ArrayList<>(baseEndpoints.size() + 1);
		Set<String> added = new LinkedHashSet<>();
		result.add(new ModelEndpoint(primary, URI.create(baseUrl + "/models/" + primary + ":generateContent")));
		added.add(primary);
		for (ModelEndpoint endpoint : baseEndpoints) {
			if (added.add(endpoint.model())) {
				result.add(endpoint);
			}
		}
		return List.copyOf(result);
	}

	void markModelCooldown(String model, Instant until) {
		markModelCooldown("gen", model, until);
	}

	void markModelCooldown(String scope, String model, Instant until) {
		if (scope != null && model != null && until != null) {
			modelCooldownUntil.put(scope + ":" + model, until);
		}
	}

	List<ModelEndpoint> orderedEndpointsForAttempt(Instant now) {
		return orderedEndpointsForAttempt("gen", now);
	}

	List<ModelEndpoint> orderedEndpointsForAttempt(String scope, Instant now) {
		List<ModelEndpoint> source = "codeexec".equals(scope) ? verifierEndpoints : endpoints;
		List<ModelEndpoint> healthy = new ArrayList<>(source.size());
		List<ModelEndpoint> cooledDown = new ArrayList<>();
		for (ModelEndpoint candidate : source) {
			Instant until = modelCooldownUntil.get(scope + ":" + candidate.model());
			if (until != null && until.isAfter(now)) {
				cooledDown.add(candidate);
			} else {
				healthy.add(candidate);
			}
		}
		healthy.addAll(cooledDown);
		return healthy;
	}

	record ModelEndpoint(String model, URI uri) {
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
				return extractCandidateText(candidate).strip();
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

	public record FilePart(String fileUri, String mimeType) {
	}

	public String generateFromFile(
			String systemInstruction,
			String userContent,
			String fileUri,
			String fileMimeType) {
		return generateFromFiles(systemInstruction, userContent, List.of(new FilePart(fileUri, fileMimeType)));
	}

	public String generateFromFiles(
			String systemInstruction,
			String userContent,
			List<FilePart> files) {
		if (apiKey.isBlank()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		List<Map<String, Object>> parts = new ArrayList<>();
		if (files != null) {
			for (FilePart file : files) {
				if (file != null && file.fileUri() != null && !file.fileUri().isBlank()) {
					String mime = (file.mimeType() == null || file.mimeType().isBlank())
							? "application/pdf"
							: file.mimeType();
					parts.add(Map.of("fileData", Map.of("mimeType", mime, "fileUri", file.fileUri())));
				}
			}
		}
		parts.add(Map.of("text", userContent));
		return executeWithConfigFallback(
				(useSchema, useThinking) -> Map.of(
						"systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))),
						"contents", List.of(Map.of("role", "user", "parts", parts)),
						"generationConfig", jsonGenerationConfig(
								useSchema ? QuizResponseSchema.solveFirstSchema() : null,
								useThinking)),
				true,
				!thinkingLevel.isBlank());
	}

	public String generateWithCodeExecution(String systemInstruction, String userContent) {
		if (apiKey.isBlank()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		return executeWithConfigFallback(
				(useSchema, useThinking) -> {
					Map<String, Object> body = new LinkedHashMap<>();
					body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", systemInstruction))));
					body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userContent)))));
					body.put("tools", List.of(Map.of("codeExecution", Map.of())));
					Map<String, Object> thinkingConfig = useThinking ? buildThinkingConfig() : null;
					if (thinkingConfig != null) {
						body.put("generationConfig", Map.of("thinkingConfig", thinkingConfig));
					}
					return body;
				},
				false,
				!thinkingLevel.isBlank(),
				true);
	}

	public String generateFromInlineImage(
			String systemInstruction,
			String userContent,
			String imageBase64,
			String imageMimeType) {
		if (apiKey.isBlank()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		String mime = (imageMimeType == null || imageMimeType.isBlank()) ? "image/jpeg" : imageMimeType;
		List<Map<String, Object>> parts = List.of(
				Map.of("inlineData", Map.of("mimeType", mime, "data", imageBase64)),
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
		return executeWithConfigFallback(
				(useSchema, useThinking) -> Map.of(
						"systemInstruction", Map.of("parts", List.of(Map.of("text", prompt.systemInstruction()))),
						"contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt.userContent())))),
						"generationConfig", jsonGenerationConfig(
								useSchema ? prompt.responseSchema() : null,
								useThinking)),
				prompt.responseSchema() != null,
				!thinkingLevel.isBlank());
	}

	private String executeWithConfigFallback(
			BiFunction<Boolean, Boolean, Map<String, Object>> bodyFactory,
			boolean trySchema,
			boolean tryThinking) {
		return executeWithConfigFallback(bodyFactory, trySchema, tryThinking, false);
	}

	private String executeWithConfigFallback(
			BiFunction<Boolean, Boolean, Map<String, Object>> bodyFactory,
			boolean trySchema,
			boolean tryThinking,
			boolean useVerifierTimeout) {
		try {
			return executeGenerate(bodyFactory.apply(trySchema, tryThinking), useVerifierTimeout);
		} catch (GeminiException exception) {
			if (tryThinking && isThinkingRejected(exception)) {
				logger.warn("Gemini rejected thinkingConfig ({}); retrying without thinkingConfig",
						exception.getMessage());
				return executeWithConfigFallback(bodyFactory, trySchema, false, useVerifierTimeout);
			}
			if (trySchema && isSchemaRejected(exception)) {
				logger.warn("Gemini rejected responseSchema ({}); retrying without responseSchema",
						exception.getMessage());
				return executeWithConfigFallback(bodyFactory, false, tryThinking, useVerifierTimeout);
			}
			throw exception;
		}
	}

	private boolean isThinkingRejected(GeminiException exception) {
		String msg = exception.getMessage();
		if (msg == null || !msg.contains("HTTP 400")) {
			return false;
		}
		return msg.toLowerCase().contains("thinking");
	}

	private boolean isSchemaRejected(GeminiException exception) {
		String msg = exception.getMessage();
		if (msg == null || !msg.contains("HTTP 400")) {
			return false;
		}
		String lower = msg.toLowerCase();
		return lower.contains("schema") || lower.contains("propertyordering") || lower.contains("minitems") || lower.contains("maxitems");
	}

	private Map<String, Object> jsonGenerationConfig() {
		return jsonGenerationConfig(null, false);
	}

	Map<String, Object> jsonGenerationConfig(Map<String, Object> responseSchema, boolean includeThinking) {
		Map<String, Object> config = new LinkedHashMap<>();
		config.put("responseMimeType", "application/json");
		if (responseSchema != null && !responseSchema.isEmpty()) {
			config.put("responseSchema", responseSchema);
		}
		if (includeThinking) {
			Map<String, Object> thinkingConfig = buildThinkingConfig();
			if (thinkingConfig != null) {
				config.put("thinkingConfig", thinkingConfig);
			}
		}
		if (maxOutputTokens > 0) {
			config.put("maxOutputTokens", maxOutputTokens);
		}
		return config;
	}

	private String executeGenerate(Map<String, Object> body) {
		return executeGenerate(body, false);
	}

	private String executeGenerate(Map<String, Object> body, boolean useVerifierTimeout) {
		String scope = useVerifierTimeout ? "codeexec" : "gen";
		List<ModelEndpoint> ordered = orderedEndpointsForAttempt(scope, Instant.now());
		for (int endpointIndex = 0; endpointIndex < ordered.size(); endpointIndex++) {
			ModelEndpoint target = ordered.get(endpointIndex);
			boolean hasNextFallback = endpointIndex + 1 < ordered.size();
			RestClient activeClient = useVerifierTimeout
					? verifierClient
					: (hasNextFallback ? failFastClient : client);
			int maxAttempts = hasNextFallback ? 2 : 3;
			boolean retriedSocketReset = false;
			for (int attempt = 1; attempt <= maxAttempts; ) {
				long startedNanos = System.nanoTime();
				try {
					String response = activeClient.post().uri(target.uri()).contentType(MediaType.APPLICATION_JSON)
							.header("x-goog-api-key", apiKey).body(body).retrieve().body(String.class);
					long elapsedMs = Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
					JsonNode root = objectMapper.readTree(response);
					JsonNode candidate = root.path("candidates").path(0);
					JsonNode usage = root.path("usageMetadata");
					int promptTokens = usage.path("promptTokenCount").asInt(-1);
					int thoughtsTokens = usage.path("thoughtsTokenCount").asInt(-1);
					int outputTokens = usage.path("candidatesTokenCount").asInt(-1);
					logger.info("Gemini generate OK (model={}, elapsedMs={}, promptTokens={}, thoughtsTokens={}, outputTokens={})",
							target.model(), elapsedMs, promptTokens, thoughtsTokens, outputTokens);
					String finishReason = candidate.path("finishReason").asText("");
					if (!finishReason.isBlank() && !"STOP".equalsIgnoreCase(finishReason)) {
						logger.warn("Gemini generate finished with finishReason={} (model={})", finishReason, target.model());
					}
					String extractedText = extractCandidateText(candidate);
					if (extractedText.isBlank()) {
						logger.warn("Gemini generate returned empty/non-text candidate (model={}): {}", target.model(), response);
						throw new GeminiException(HttpStatus.BAD_GATEWAY, "Dịch vụ AI trả về kết quả không hợp lệ");
					}
					modelCooldownUntil.remove(scope + ":" + target.model());
					return extractedText;
				} catch (RestClientResponseException exception) {
					int code = exception.getStatusCode().value();
					String responseBody = exception.getResponseBodyAsString();
					logger.warn("Gemini generate HTTP {} (model={}, attempt {}/{}): {}",
							code, target.model(), attempt, maxAttempts, responseBody);
					boolean isTransient5xx = code == 500 || code == 502 || code == 503 || code == 504;
					if (isTransient5xx && attempt < maxAttempts) {
						long delayMs = attempt == 1 ? 2000L : 4000L;
						try {
							Thread.sleep(delayMs);
						} catch (InterruptedException interrupted) {
							Thread.currentThread().interrupt();
							throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE,
									"Quá trình gọi Gemini bị gián đoạn. Vui lòng thử lại.");
						}
						attempt++;
						continue;
					}
					if ((isTransient5xx || code == 429) && hasNextFallback) {
						markModelCooldown(scope, target.model(), Instant.now().plus(HTTP_ERROR_COOLDOWN));
						ModelEndpoint next = ordered.get(endpointIndex + 1);
						logger.warn("Model {} failed with HTTP {} (scope={}); cooling down for {}s and switching to fallback model {}",
								target.model(), code, scope, HTTP_ERROR_COOLDOWN.toSeconds(), next.model());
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
					long elapsedMs = Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
					long elapsedSec = elapsedMs / 1000L;
					boolean isTimeout = hasCause(exception, java.net.SocketTimeoutException.class)
							|| hasCause(exception, HttpTimeoutException.class)
							|| elapsedSec >= 5;
					String rootCause = formatRootCause(exception);
					logger.warn("Gemini generate timeout/network error after {}s (model={}, root={}): {}",
							elapsedSec, target.model(), rootCause, exception.getMessage());
					if (!isTimeout && !retriedSocketReset) {
						retriedSocketReset = true;
						logger.warn("Retrying model {} once after transient socket error ({})", target.model(), rootCause);
						try {
							Thread.sleep(400L);
						} catch (InterruptedException interrupted) {
							Thread.currentThread().interrupt();
							throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE,
									"Quá trình gọi Gemini bị gián đoạn. Vui lòng thử lại.");
						}
						continue;
					}
					if (hasNextFallback) {
						ModelEndpoint next = ordered.get(endpointIndex + 1);
						if (isTimeout) {
							markModelCooldown(scope, target.model(), Instant.now().plus(TIMEOUT_COOLDOWN));
							logger.warn("Model {} timed out (scope={}); cooling down for {}s and switching to fallback model {}",
									target.model(), scope, TIMEOUT_COOLDOWN.toSeconds(), next.model());
						} else {
							logger.warn("Model {} failed with network error ({}); switching to fallback model {} without cooldown",
									target.model(), rootCause, next.model());
						}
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

	static String extractCandidateText(JsonNode candidate) {
		JsonNode parts = candidate.path("content").path("parts");
		if (!parts.isArray() || parts.isEmpty()) {
			return "";
		}
		StringBuilder primary = new StringBuilder();
		StringBuilder thoughtFallback = new StringBuilder();
		for (JsonNode part : parts) {
			JsonNode textNode = part.path("text");
			if (!textNode.isTextual()) {
				continue;
			}
			String chunk = textNode.asText();
			if (part.path("thought").asBoolean(false)) {
				thoughtFallback.append(chunk);
			} else {
				primary.append(chunk);
			}
		}
		return !primary.toString().isBlank() ? primary.toString() : thoughtFallback.toString();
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

	static String formatRootCause(Throwable throwable) {
		if (throwable == null) {
			return "unknown";
		}
		Throwable deepest = throwable;
		while (deepest.getCause() != null && deepest.getCause() != deepest) {
			deepest = deepest.getCause();
		}
		String type = deepest.getClass().getSimpleName();
		String message = deepest.getMessage();
		return (message == null || message.isBlank()) ? type : type + ": " + message;
	}

	private boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
		for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
			if (type.isInstance(cause)) return true;
		}
		return false;
	}
}
