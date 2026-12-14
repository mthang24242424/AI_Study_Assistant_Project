package vn.studyassistant.attempt.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record AttemptResponse(
		@JsonProperty("attempt_id") UUID attemptId,
		String status,
		@JsonProperty("started_at") Instant startedAt,
		@JsonProperty("deadline_at") Instant deadlineAt,
		@JsonProperty("completed_at") Instant completedAt,
		BigDecimal score,
		@JsonProperty("correct_count") Integer correctCount,
		@JsonProperty("total_questions") int totalQuestions,
		@JsonProperty("duration_seconds") Integer durationSeconds,
		List<AttemptQuestionResponse> questions) { }
