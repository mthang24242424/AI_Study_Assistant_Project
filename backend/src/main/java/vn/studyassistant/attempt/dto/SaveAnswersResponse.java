package vn.studyassistant.attempt.dto;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record SaveAnswersResponse(@JsonProperty("attempt_id") UUID attemptId, boolean saved,
		@JsonProperty("saved_at") Instant savedAt) { }
