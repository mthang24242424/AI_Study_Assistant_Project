package vn.studyassistant.subject.dto;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record SubjectResponse(
		UUID id,
		String name,
		String description,
		@JsonProperty("document_count") long documentCount,
		@JsonProperty("quiz_count") long quizCount,
		@JsonProperty("created_at") Instant createdAt,
		@JsonProperty("updated_at") Instant updatedAt) {
}
