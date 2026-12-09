package vn.studyassistant.auth.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
		@NotBlank
		@Size(max = 100)
		@JsonProperty("full_name") String fullName,
		@NotBlank
		@Email
		@Size(max = 255) String email,
		@NotBlank
		@Size(min = 8) String password) {
}
