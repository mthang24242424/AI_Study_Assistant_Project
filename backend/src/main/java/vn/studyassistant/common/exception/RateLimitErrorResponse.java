package vn.studyassistant.common.exception;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RateLimitErrorResponse(
		Instant timestamp,
		int status,
		String code,
		String message,
		@JsonProperty("retry_at") Instant retryAt) {
}
