package vn.studyassistant.attempt.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

public record SaveAnswersRequest(@NotNull List<@Valid AnswerSelection> answers) { }
