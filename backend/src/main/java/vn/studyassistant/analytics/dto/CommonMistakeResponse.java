package vn.studyassistant.analytics.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record CommonMistakeResponse(
		@JsonProperty("question_id") UUID questionId,
		@JsonProperty("question_text") String questionText,
		String topic,
		@JsonProperty("answer_count") long answerCount,
		@JsonProperty("wrong_count") long wrongCount,
		@JsonProperty("wrong_rate") BigDecimal wrongRate) { }
