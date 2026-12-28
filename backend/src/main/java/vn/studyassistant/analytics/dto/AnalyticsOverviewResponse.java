package vn.studyassistant.analytics.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonProperty;

public record AnalyticsOverviewResponse(
		@JsonProperty("subject_count") long subjectCount,
		@JsonProperty("quiz_count") long quizCount,
		@JsonProperty("completed_attempt_count") long completedAttemptCount,
		@JsonProperty("average_score") BigDecimal averageScore,
		@JsonProperty("normal_attempt_count") long normalAttemptCount,
		@JsonProperty("normal_average_score") BigDecimal normalAverageScore,
		@JsonProperty("review_attempt_count") long reviewAttemptCount,
		@JsonProperty("review_average_score") BigDecimal reviewAverageScore) { }
