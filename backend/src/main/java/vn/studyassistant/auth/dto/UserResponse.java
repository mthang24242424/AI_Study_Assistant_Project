package vn.studyassistant.auth.dto;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record UserResponse(
		UUID id,
		String email,
		@JsonProperty("full_name") String fullName,
		@JsonProperty("created_at") Instant createdAt,
		@JsonProperty("updated_at") Instant updatedAt) {
}
