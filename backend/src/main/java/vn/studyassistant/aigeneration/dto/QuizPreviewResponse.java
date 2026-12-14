package vn.studyassistant.aigeneration.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record QuizPreviewResponse(UUID previewId, Instant expiresAt, List<GeneratedQuestion> questions) {
}
