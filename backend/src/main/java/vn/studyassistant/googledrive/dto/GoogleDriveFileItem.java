package vn.studyassistant.googledrive.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record GoogleDriveFileItem(
		String id,
		String name,
		@JsonProperty("mime_type") String mimeType,
		@JsonProperty("file_type") String fileType,
		long size,
		@JsonProperty("web_view_link") String webViewLink,
		@JsonProperty("modified_time") String modifiedTime) {
}
