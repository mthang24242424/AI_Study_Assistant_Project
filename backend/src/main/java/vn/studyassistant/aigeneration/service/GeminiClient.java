package vn.studyassistant.aigeneration.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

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
	private final RestClient client;
	private final ObjectMapper objectMapper;
	private final String apiKey;
	private final URI endpoint;

	public GeminiClient(
			RestClient.Builder builder,
			ObjectMapper objectMapper,
			@Value("${app.gemini.api-key:}") String apiKey,
			@Value("${app.gemini.model:gemini-2.5-flash}") String model,
			@Value("${app.gemini.base-url:https://generativelanguage.googleapis.com/v1beta}") String baseUrl,
			@Value("${app.gemini.timeout:PT45S}") Duration timeout) {
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
		requestFactory.setReadTimeout(timeout);
		this.client = builder.requestFactory(requestFactory).build();
		this.objectMapper = objectMapper;
		this.apiKey = apiKey;
		this.endpoint = URI.create(baseUrl + "/models/" + model + ":generateContent");
	}

	public String generate(PromptBuilder.Prompt prompt) {
		if (apiKey.isBlank()) {
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ AI chưa được cấu hình");
		}
		Map<String, Object> body = Map.of(
				"systemInstruction", Map.of("parts", List.of(Map.of("text", prompt.systemInstruction()))),
				"contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", prompt.userContent())))),
				"generationConfig", Map.of("responseMimeType", "application/json"));
		try {
			String response = client.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
					.header("x-goog-api-key", apiKey).body(body).retrieve().body(String.class);
			JsonNode root = objectMapper.readTree(response);
			JsonNode text = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
			if (!text.isTextual() || text.asText().isBlank()) {
				throw new GeminiException(HttpStatus.BAD_GATEWAY, "Dịch vụ AI trả về kết quả không hợp lệ");
			}
			return text.asText();
		} catch (RestClientResponseException exception) {
			HttpStatus status = exception.getStatusCode().value() == 429 ? HttpStatus.TOO_MANY_REQUESTS
					: exception.getStatusCode().is5xxServerError() ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.BAD_GATEWAY;
			java.time.Instant retryAt = null;
			if (status == HttpStatus.TOO_MANY_REQUESTS) {
				String retryAfter = exception.getResponseHeaders() == null ? null
						: exception.getResponseHeaders().getFirst(org.springframework.http.HttpHeaders.RETRY_AFTER);
				long seconds = 30;
				try { if (retryAfter != null) seconds = Math.max(1, Long.parseLong(retryAfter)); } catch (NumberFormatException ignored) { }
				retryAt = java.time.Instant.now().plusSeconds(seconds);
			}
			throw new GeminiException(status, status == HttpStatus.TOO_MANY_REQUESTS
					? "Dịch vụ AI đang giới hạn yêu cầu, vui lòng thử lại sau" : "Dịch vụ AI tạm thời không khả dụng", retryAt);
		} catch (ResourceAccessException exception) {
			if (hasCause(exception, java.net.SocketTimeoutException.class) || hasCause(exception, HttpTimeoutException.class)) {
				throw new GeminiException(HttpStatus.GATEWAY_TIMEOUT, "Dịch vụ AI phản hồi quá thời gian");
			}
			throw new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Không thể kết nối dịch vụ AI");
		} catch (GeminiException exception) {
			throw exception;
		} catch (Exception exception) {
			throw new GeminiException(HttpStatus.BAD_GATEWAY, "Dịch vụ AI trả về kết quả không hợp lệ");
		}
	}

	private boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
		for (Throwable cause = throwable; cause != null; cause = cause.getCause()) {
			if (type.isInstance(cause)) return true;
		}
		return false;
	}
}
