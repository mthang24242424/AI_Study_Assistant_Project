package vn.studyassistant.aigeneration.dto;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record SubjectDetectionResponse(
		@JsonProperty("matched_subject_id") UUID matchedSubjectId,
		@JsonProperty("suggested_subject_name") String suggestedSubjectName,
		@JsonProperty("field") String field,
		@JsonProperty("confidence") String confidence,
		@JsonProperty("source") String source,
		@JsonProperty("reason") String reason) {
}
