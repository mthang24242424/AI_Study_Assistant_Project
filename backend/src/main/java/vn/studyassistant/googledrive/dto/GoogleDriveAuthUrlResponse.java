package vn.studyassistant.googledrive.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record GoogleDriveAuthUrlResponse(
		@JsonProperty("auth_url") String authUrl) {
}
