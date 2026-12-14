package vn.studyassistant.attempt.dto;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

public record AnswerSelection(
		@JsonProperty("question_id") @NotNull UUID questionId,
		@JsonProperty("selected_option") @Pattern(regexp = "[ABCD]", message = "Đáp án phải là A, B, C hoặc D") String selectedOption) { }
