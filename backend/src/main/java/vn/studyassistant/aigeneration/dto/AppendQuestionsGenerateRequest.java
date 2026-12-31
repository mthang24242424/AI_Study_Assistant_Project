package vn.studyassistant.aigeneration.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AppendQuestionsGenerateRequest(
		String sourceText,
		@Min(1) @Max(60) int numberOfQuestions,
		@NotNull GenerateQuizRequest.Difficulty difficulty,
		UUID documentId,
		@Size(max = 20) List<UUID> documentIds,
		String focus) {

	public AppendQuestionsGenerateRequest(
			String sourceText,
			int numberOfQuestions,
			GenerateQuizRequest.Difficulty difficulty,
			UUID documentId,
			String focus) {
		this(sourceText, numberOfQuestions, difficulty, documentId, null, focus);
	}
}
