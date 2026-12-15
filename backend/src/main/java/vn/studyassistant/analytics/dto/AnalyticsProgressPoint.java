package vn.studyassistant.analytics.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record AnalyticsProgressPoint(
		@JsonProperty("attempt_id") UUID attemptId,
		@JsonProperty("subject_id") UUID subjectId,
		@JsonProperty("subject_name") String subjectName,
		@JsonProperty("attempt_type") String attemptType,
		Instant date,
		BigDecimal score) { }
