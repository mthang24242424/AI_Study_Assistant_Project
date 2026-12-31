package vn.studyassistant.document.dto;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotNull;

public record UpdateDocumentSubjectRequest(
		@NotNull @JsonProperty("subject_id") UUID subjectId) {
}
