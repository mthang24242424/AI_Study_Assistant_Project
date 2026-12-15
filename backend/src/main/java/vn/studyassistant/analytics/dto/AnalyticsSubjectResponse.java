package vn.studyassistant.analytics.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record AnalyticsSubjectResponse(
		@JsonProperty("subject_id") UUID subjectId,
		@JsonProperty("subject_name") String subjectName,
		@JsonProperty("attempt_count") long attemptCount,
		@JsonProperty("average_score") BigDecimal averageScore,
		@JsonProperty("correct_rate") BigDecimal correctRate,
		@JsonProperty("by_attempt_type") List<AttemptTypeStats> byAttemptType) {
	public record AttemptTypeStats(
			@JsonProperty("attempt_type") String attemptType,
			@JsonProperty("attempt_count") long attemptCount,
			@JsonProperty("average_score") BigDecimal averageScore,
			@JsonProperty("correct_rate") BigDecimal correctRate) { }
}
