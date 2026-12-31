package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.ConnectException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class GeminiClientTest {
	private final ObjectMapper objectMapper = new ObjectMapper();

	@Test
	void extractCandidateTextSkipsThoughtPartsAndConcatenatesAnswerParts() throws Exception {
		JsonNode candidate = objectMapper.readTree("""
				{
				  "content": {
				    "parts": [
				      {"text": "Let me think through the math steps...", "thought": true},
				      {"text": "{\\"questions\\":"},
				      {"text": "[]}"}
				    ]
				  }
				}
				""");

		assertThat(GeminiClient.extractCandidateText(candidate)).isEqualTo("{\"questions\":[]}");
	}

	@Test
	void extractCandidateTextFallsBackToThoughtOnlyIfNoPrimaryTextExists() throws Exception {
		JsonNode candidate = objectMapper.readTree("""
				{
				  "content": {
				    "parts": [
				      {"text": "only thought text", "thought": true}
				    ]
				  }
				}
				""");

		assertThat(GeminiClient.extractCandidateText(candidate)).isEqualTo("only thought text");
	}

	@Test
	void jsonGenerationConfigIncludesThinkingLevelWhenConfiguredAndOmitsWhenDisabled() {
		GeminiClient defaultClient = new GeminiClient(
				objectMapper, "key", "gemini-3.8-flash", "https://example.com", Duration.ofSeconds(180));
		Map<String, Object> configWithThinking = defaultClient.jsonGenerationConfig(null, true);
		assertThat(configWithThinking).containsKey("thinkingConfig");
		assertThat(configWithThinking.get("thinkingConfig")).isEqualTo(Map.of("thinkingLevel", "LOW"));

		GeminiClient noneClient = new GeminiClient(
				objectMapper, "key", "gemini-3.8-flash", "https://example.com", Duration.ofSeconds(180), 0, "", "NONE");
		assertThat(noneClient.jsonGenerationConfig(null, true)).doesNotContainKey("thinkingConfig");

		GeminiClient blankClient = new GeminiClient(
				objectMapper, "key", "gemini-3.8-flash", "https://example.com", Duration.ofSeconds(180), 0, "", "  ");
		assertThat(blankClient.jsonGenerationConfig(null, true)).doesNotContainKey("thinkingConfig");
	}

	@Test
	void orderedEndpointsForAttemptDeprioritizesCooledDownModelsUntilExpiry() {
		GeminiClient client = new GeminiClient(
				objectMapper,
				"key",
				"gemini-3.8-flash",
				"https://example.com",
				Duration.ofSeconds(180),
				0,
				"gemini-3.6-flash,gemini-3.5-flash-lite");
		Instant now = Instant.parse("2026-12-30T01:40:00Z");

		client.markModelCooldown("gemini-3.8-flash", now.plusSeconds(180));

		assertThat(client.orderedEndpointsForAttempt(now))
				.extracting(endpoint -> endpoint.model())
				.containsExactly("gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.8-flash");
		assertThat(client.orderedEndpointsForAttempt(now.plusSeconds(181)))
				.extracting(endpoint -> endpoint.model())
				.containsExactly("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite");
	}

	@Test
	void formatRootCauseHandlesNullMessagesAndNestedCauses() {
		assertThat(GeminiClient.formatRootCause(new IOException((String) null)))
				.isEqualTo("IOException");
		assertThat(GeminiClient.formatRootCause(new RuntimeException("outer", new ConnectException("Connection reset"))))
				.isEqualTo("ConnectException: Connection reset");
	}

	@Test
	void isolatesCodeExecutionCooldownFromGenerationCooldown() {
		GeminiClient client = new GeminiClient(
				objectMapper,
				"key",
				"gemini-3.5-flash-lite",
				"https://example.com",
				Duration.ofSeconds(150),
				0,
				"gemini-3.6-flash,gemini-3.8-flash");
		Instant now = Instant.parse("2026-12-30T02:40:00Z");

		client.markModelCooldown("codeexec", "gemini-3.5-flash-lite", now.plusSeconds(180));

		assertThat(client.orderedEndpointsForAttempt("codeexec", now))
				.extracting(endpoint -> endpoint.model())
				.containsExactly("gemini-3.6-flash", "gemini-3.8-flash", "gemini-3.5-flash-lite");
		assertThat(client.orderedEndpointsForAttempt("gen", now))
				.extracting(endpoint -> endpoint.model())
				.containsExactly("gemini-3.5-flash-lite", "gemini-3.6-flash", "gemini-3.8-flash");
	}

	@Test
	void routesCodeExecutionToDedicatedVerifierModelFirst() {
		GeminiClient client = new GeminiClient(
				objectMapper,
				"key",
				"gemini-3.8-flash",
				"https://example.com",
				Duration.ofSeconds(150),
				0,
				"gemini-3.6-flash,gemini-3.5-flash-lite",
				"LOW",
				"gemini-3.5-flash-lite");
		Instant now = Instant.parse("2026-12-30T03:30:00Z");

		assertThat(client.orderedEndpointsForAttempt("gen", now))
				.extracting(endpoint -> endpoint.model())
				.containsExactly("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite");
		assertThat(client.orderedEndpointsForAttempt("codeexec", now))
				.extracting(endpoint -> endpoint.model())
				.containsExactly("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.6-flash");
	}
}
