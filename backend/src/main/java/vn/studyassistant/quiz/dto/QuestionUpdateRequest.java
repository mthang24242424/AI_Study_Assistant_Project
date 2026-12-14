package vn.studyassistant.quiz.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record QuestionUpdateRequest(
		@JsonProperty("question_text") @NotBlank @Size(max = 10000) String questionText,
		@NotNull Map<String, String> options,
		@JsonProperty("correct_answer") @NotBlank String correctAnswer,
		@NotBlank @Size(max = 10000) String explanation,
		@JsonProperty("source_reference") @Size(max = 2000) String sourceReference) {
}
