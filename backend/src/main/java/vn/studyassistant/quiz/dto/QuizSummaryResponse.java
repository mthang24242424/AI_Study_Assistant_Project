package vn.studyassistant.quiz.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record QuizSummaryResponse(
		UUID id,
		UUID subjectId,
		String subjectName,
		String title,
		String difficulty,
		int questionCount,
		Instant createdAt,
		long attemptCount,
		BigDecimal averageScore) {
}
