package vn.studyassistant.document.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

public record DocumentAskRequest(
		@JsonProperty("selected_text") String selectedText,
		String question,
		@JsonProperty("page_number") Integer pageNumber,
		@JsonProperty("page_image_base64") String pageImageBase64,
		@JsonProperty("attached_image_base64") String attachedImageBase64,
		@JsonProperty("attached_image_mime_type") String attachedImageMimeType,
		List<ChatMessage> history) {

	public DocumentAskRequest(
			String selectedText,
			String question,
			Integer pageNumber,
			String pageImageBase64,
			List<ChatMessage> history) {
		this(selectedText, question, pageNumber, pageImageBase64, null, null, history);
	}

	public record ChatMessage(String role, String content) {
	}
}
