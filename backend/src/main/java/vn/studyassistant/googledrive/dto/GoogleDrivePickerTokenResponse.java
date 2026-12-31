package vn.studyassistant.googledrive.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonProperty;

public record GoogleDrivePickerTokenResponse(
		@JsonProperty("access_token") String accessToken,
		@JsonProperty("expires_at") Instant expiresAt) {
}
