package vn.studyassistant.aigeneration.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record GenerateQuizRequest(
		@NotBlank String sourceText,
		@Min(1) @Max(50) int numberOfQuestions,
		@NotNull Difficulty difficulty) {
	public enum Difficulty { EASY, MEDIUM, HARD }
}
