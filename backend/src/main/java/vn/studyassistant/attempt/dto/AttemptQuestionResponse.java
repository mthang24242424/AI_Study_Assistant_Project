package vn.studyassistant.attempt.dto;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

public record AttemptQuestionResponse(
		@JsonProperty("attempt_answer_id") UUID attemptAnswerId,
		@JsonProperty("question_id") UUID questionId,
		@JsonProperty("question_text") String questionText,
		Map<String, String> options,
		@JsonProperty("selected_option") String selectedOption,
		@JsonProperty("correct_answer") @JsonInclude(JsonInclude.Include.NON_NULL) String correctAnswer,
		@JsonInclude(JsonInclude.Include.NON_NULL) String explanation,
		@JsonProperty("order_index") int orderIndex,
		@JsonInclude(JsonInclude.Include.NON_NULL) JsonNode figure) {

	public AttemptQuestionResponse(
			UUID attemptAnswerId,
			UUID questionId,
			String questionText,
			Map<String, String> options,
			String selectedOption,
			String correctAnswer,
			String explanation,
			int orderIndex) {
		this(attemptAnswerId, questionId, questionText, options, selectedOption, correctAnswer, explanation, orderIndex, null);
	}
}
