package vn.studyassistant.quiz.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record QuizUpdateRequest(
		@NotBlank @Size(max = 200) String title,
		@jakarta.validation.constraints.NotNull Difficulty difficulty) {
	public enum Difficulty {
		EASY, MEDIUM, HARD
	}
}
