package vn.studyassistant.aigeneration.service;

import java.util.List;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;

@Component
public class AIResponseParser {
	private final ObjectMapper objectMapper;

	public AIResponseParser(ObjectMapper objectMapper) { this.objectMapper = objectMapper; }

	public List<GeneratedQuestion> parse(String response) {
		try {
			String json = response.strip();
			if (json.startsWith("```")) {
				json = json.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
			}
			JsonNode root = objectMapper.readTree(json);
			JsonNode questions = root == null ? null : root.get("questions");
			if (questions == null || !questions.isArray()) throw new AIResponseValidationException("Trường questions phải là mảng");
			return objectMapper.readerForListOf(GeneratedQuestion.class).readValue(questions);
		} catch (AIResponseValidationException exception) {
			throw exception;
		} catch (Exception exception) {
			throw new AIResponseValidationException("JSON do AI trả về không hợp lệ", exception);
		}
	}
}
