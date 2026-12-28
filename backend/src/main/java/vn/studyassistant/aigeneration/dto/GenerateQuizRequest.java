package vn.studyassistant.aigeneration.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record GenerateQuizRequest(
		@NotNull UUID subjectId,
		String sourceText,
		@Min(1) @Max(50) int numberOfQuestions,
		@NotNull Difficulty difficulty,
		UUID documentId,
		String focus) {
	public GenerateQuizRequest(UUID subjectId, String sourceText, int numberOfQuestions, Difficulty difficulty) {
		this(subjectId, sourceText, numberOfQuestions, difficulty, null, null);
	}

	public enum Difficulty { EASY, MEDIUM, HARD }
}
