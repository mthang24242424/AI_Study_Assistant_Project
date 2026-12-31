package vn.studyassistant.aigeneration.dto;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

public record GeneratedQuestion(
		@JsonProperty("question_text") String questionText,
		Map<String, String> options,
		@JsonProperty("correct_answer") String correctAnswer,
		String explanation,
		@JsonProperty("source_reference") String sourceReference,
		@JsonInclude(JsonInclude.Include.NON_NULL) JsonNode figure) {

	public GeneratedQuestion(
			String questionText,
			Map<String, String> options,
			String correctAnswer,
			String explanation,
			String sourceReference) {
		this(questionText, options, correctAnswer, explanation, sourceReference, null);
	}
}
