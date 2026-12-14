package vn.studyassistant.aigeneration.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record QuizResponse(UUID id, UUID subjectId, String title, String difficulty, int questionCount,
		List<GeneratedQuestion> questions, Instant createdAt) {
}
