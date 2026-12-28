package vn.studyassistant.document.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DocumentAskRequest(
		@JsonProperty("selected_text") String selectedText,
		String question,
		@JsonProperty("page_number") Integer pageNumber,
		@JsonProperty("page_image_base64") String pageImageBase64,
		List<ChatMessage> history) {

	public record ChatMessage(String role, String content) {
	}
}
