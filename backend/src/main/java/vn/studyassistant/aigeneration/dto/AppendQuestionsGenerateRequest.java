package vn.studyassistant.aigeneration.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record AppendQuestionsGenerateRequest(
		String sourceText,
		@Min(1) @Max(60) int numberOfQuestions,
		@NotNull GenerateQuizRequest.Difficulty difficulty,
		UUID documentId,
		String focus) {
}
