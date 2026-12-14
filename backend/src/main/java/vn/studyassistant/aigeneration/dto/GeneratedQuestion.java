package vn.studyassistant.aigeneration.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

public record GeneratedQuestion(
		@JsonProperty("question_text") String questionText,
		Map<String, String> options,
		@JsonProperty("correct_answer") String correctAnswer,
		String explanation,
		@JsonProperty("source_reference") String sourceReference) {
}
