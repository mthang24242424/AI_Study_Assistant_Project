package vn.studyassistant.quiz.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record QuizDetailResponse(
		UUID id,
		UUID subjectId,
		String subjectName,
		String title,
		String difficulty,
		int questionCount,
		Instant createdAt,
		Instant updatedAt,
		long attemptCount,
		BigDecimal averageScore,
		List<QuizQuestionResponse> questions) {
}
