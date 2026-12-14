package vn.studyassistant.quiz.dto;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record QuizQuestionResponse(
		UUID id,
		@JsonProperty("question_text") String questionText,
		Map<String, String> options,
		@JsonProperty("correct_answer") String correctAnswer,
		String explanation,
		@JsonProperty("source_reference") String sourceReference,
		@JsonProperty("order_index") int orderIndex) {
}
