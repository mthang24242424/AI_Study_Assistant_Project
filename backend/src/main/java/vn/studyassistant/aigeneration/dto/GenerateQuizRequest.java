package vn.studyassistant.aigeneration.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record GenerateQuizRequest(
		@NotNull UUID subjectId,
		String sourceText,
		@Min(1) @Max(60) int numberOfQuestions,
		@NotNull Difficulty difficulty,
		UUID documentId,
		@Size(max = 20) List<UUID> documentIds,
		String focus) {
	public GenerateQuizRequest(UUID subjectId, String sourceText, int numberOfQuestions, Difficulty difficulty) {
		this(subjectId, sourceText, numberOfQuestions, difficulty, null, null, null);
	}

	public GenerateQuizRequest(
			UUID subjectId,
			String sourceText,
			int numberOfQuestions,
			Difficulty difficulty,
			UUID documentId,
			String focus) {
		this(subjectId, sourceText, numberOfQuestions, difficulty, documentId, null, focus);
	}

	public enum Difficulty { EASY, MEDIUM, HARD }
}
