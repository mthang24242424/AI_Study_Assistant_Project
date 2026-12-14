package vn.studyassistant.attempt.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record StartAttemptRequest(@JsonProperty("shuffle_questions") boolean shuffleQuestions) { }
