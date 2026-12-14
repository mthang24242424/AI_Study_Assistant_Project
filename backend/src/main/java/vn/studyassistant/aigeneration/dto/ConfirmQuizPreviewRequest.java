package vn.studyassistant.aigeneration.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ConfirmQuizPreviewRequest(
		@NotNull UUID previewId,
		@NotBlank @Size(max = 200) String title,
		@NotNull GenerateQuizRequest.Difficulty difficulty,
		@NotEmpty @Valid List<GeneratedQuestion> questions) {
}
