package vn.studyassistant.document.dto;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DocumentResponse(
		UUID id,
		@JsonProperty("subject_id") UUID subjectId,
		String title,
		@JsonProperty("file_name") String fileName,
		@JsonProperty("file_type") String fileType,
		@JsonProperty("file_size") long fileSize,
		@JsonProperty("storage_provider") String storageProvider,
		@JsonProperty("drive_file_id") String driveFileId,
		@JsonProperty("drive_web_view_link") String driveWebViewLink,
		@JsonProperty("created_at") Instant createdAt,
		@JsonProperty("updated_at") Instant updatedAt) {

	public DocumentResponse(
			UUID id,
			UUID subjectId,
			String title,
			String fileName,
			String fileType,
			long fileSize,
			Instant createdAt,
			Instant updatedAt) {
		this(id, subjectId, title, fileName, fileType, fileSize, "LOCAL", null, null, createdAt, updatedAt);
	}
}
