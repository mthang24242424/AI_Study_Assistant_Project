package vn.studyassistant.common.exception;

import java.time.Instant;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ApiErrorResponse(
		Instant timestamp,
		int status,
		String code,
		String message,
		@JsonProperty("field_errors") Map<String, String> fieldErrors) {
}
