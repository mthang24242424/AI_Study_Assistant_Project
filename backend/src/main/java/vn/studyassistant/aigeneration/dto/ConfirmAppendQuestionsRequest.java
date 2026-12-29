package vn.studyassistant.aigeneration.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

public record ConfirmAppendQuestionsRequest(
		@NotNull UUID previewId,
		@NotEmpty List<@Valid GeneratedQuestion> questions) {
}
