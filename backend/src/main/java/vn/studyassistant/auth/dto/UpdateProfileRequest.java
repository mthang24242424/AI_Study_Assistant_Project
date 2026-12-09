package vn.studyassistant.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
		@NotBlank
		@Size(max = 100)
		@JsonProperty("full_name") String fullName) {
}
