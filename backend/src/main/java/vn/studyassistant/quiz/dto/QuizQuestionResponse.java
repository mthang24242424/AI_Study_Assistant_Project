package vn.studyassistant.quiz.dto;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

public record QuizQuestionResponse(
		UUID id,
		@JsonProperty("question_text") String questionText,
		Map<String, String> options,
		@JsonProperty("correct_answer") String correctAnswer,
		String explanation,
		@JsonProperty("source_reference") String sourceReference,
		@JsonProperty("order_index") int orderIndex,
		@JsonInclude(JsonInclude.Include.NON_NULL) JsonNode figure) {

	public QuizQuestionResponse(
			UUID id,
			String questionText,
			Map<String, String> options,
			String correctAnswer,
			String explanation,
			String sourceReference,
			int orderIndex) {
		this(id, questionText, options, correctAnswer, explanation, sourceReference, orderIndex, null);
	}
}
