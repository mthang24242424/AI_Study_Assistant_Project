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
		@JsonProperty("created_at") Instant createdAt,
		@JsonProperty("updated_at") Instant updatedAt) {
}
