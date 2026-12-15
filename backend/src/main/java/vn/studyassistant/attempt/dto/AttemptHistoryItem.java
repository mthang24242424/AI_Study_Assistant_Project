package vn.studyassistant.attempt.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record AttemptHistoryItem(
		@JsonProperty("attempt_id") UUID attemptId,
		@JsonProperty("quiz_id") UUID quizId,
		@JsonProperty("quiz_title") String quizTitle,
		@JsonProperty("subject_id") UUID subjectId,
		@JsonProperty("subject_name") String subjectName,
		String status,
		@JsonProperty("attempt_type") String attemptType,
		@JsonProperty("started_at") Instant startedAt,
		@JsonProperty("completed_at") Instant completedAt,
		BigDecimal score,
		@JsonProperty("correct_count") Integer correctCount,
		@JsonProperty("total_questions") int totalQuestions,
		@JsonProperty("duration_seconds") Integer durationSeconds) { }
