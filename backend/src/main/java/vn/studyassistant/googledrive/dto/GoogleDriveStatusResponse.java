package vn.studyassistant.googledrive.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record GoogleDriveStatusResponse(
		boolean configured,
		boolean connected,
		@JsonProperty("google_email") String googleEmail,
		@JsonProperty("picker_enabled") boolean pickerEnabled,
		@JsonProperty("client_id") String clientId,
		@JsonProperty("api_key") String apiKey,
		@JsonProperty("app_id") String appId,
		@JsonProperty("folder_id") String folderId) {
}
