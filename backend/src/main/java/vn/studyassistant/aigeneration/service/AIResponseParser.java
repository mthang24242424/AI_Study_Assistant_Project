package vn.studyassistant.aigeneration.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;

@Component
public class AIResponseParser {
	private static final Logger logger = LoggerFactory.getLogger(AIResponseParser.class);
	private static final Pattern COLLIDING_LATEX_PATTERN = Pattern.compile(
			"(?<!\\\\)\\\\(?=(?:beta|frac|times|theta|tau|to(?![a-zA-Z])|rightarrow|rightleftharpoons|rho|nu(?![a-zA-Z])|neq|ne(?![a-zA-Z])))");
	private final ObjectMapper objectMapper;

	public AIResponseParser(ObjectMapper objectMapper) { this.objectMapper = objectMapper; }

	public record ParseResult(List<GeneratedQuestion> questions, boolean recovered) {
	}

	public List<GeneratedQuestion> parse(String response) {
		return parseWithStatus(response).questions();
	}

	public ParseResult parseWithStatus(String response) {
		if (response == null || response.isBlank()) {
			throw new AIResponseValidationException("JSON do AI trả về rỗng");
		}
		String json = response.strip();
		if (json.startsWith("```")) {
			json = json.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "").strip();
		}
		json = escapeCollidingLatexCommands(json);
		json = escapeRawControlCharsInStrings(json);

		AIResponseValidationException primaryError;
		try {
			return new ParseResult(parseStrict(json), false);
		} catch (AIResponseValidationException exception) {
			primaryError = exception;
		}

		int firstBrace = json.indexOf('{');
		int lastBrace = json.lastIndexOf('}');
		if (firstBrace >= 0 && lastBrace > firstBrace && (firstBrace > 0 || lastBrace < json.length() - 1)) {
			try {
				return new ParseResult(parseStrict(json.substring(firstBrace, lastBrace + 1)), false);
			} catch (AIResponseValidationException ignored) {
				// Fall through to truncated-array recovery.
			}
		}

		List<GeneratedQuestion> recovered = recoverCompleteQuestions(json);
		if (!recovered.isEmpty()) {
			String tail = json.length() > 140 ? json.substring(json.length() - 140) : json;
			String causeMessage = primaryError.getCause() != null ? primaryError.getCause().getMessage() : primaryError.getMessage();
			logger.warn("Recovered {} complete questions from truncated/partial AI JSON (error={}, cause={}, tail={})",
					recovered.size(), primaryError.getMessage(),
					causeMessage == null ? "" : causeMessage.replaceAll("\\s+", " "),
					tail.replaceAll("\\s+", " "));
			return new ParseResult(recovered, true);
		}
		throw primaryError;
	}

	private List<GeneratedQuestion> parseStrict(String json) {
		try {
			JsonNode root = objectMapper.readTree(json);
			JsonNode questions = root == null ? null : root.get("questions");
			if (questions == null || !questions.isArray()) {
				throw new AIResponseValidationException("Trường questions phải là mảng");
			}
			return objectMapper.readerForListOf(GeneratedQuestion.class).readValue(questions);
		} catch (AIResponseValidationException exception) {
			throw exception;
		} catch (Exception exception) {
			throw new AIResponseValidationException("JSON do AI trả về không hợp lệ", exception);
		}
	}

	private List<GeneratedQuestion> recoverCompleteQuestions(String json) {
		int keyIndex = json.indexOf("\"questions\"");
		if (keyIndex < 0) {
			return List.of();
		}
		int arrayStart = json.indexOf('[', keyIndex + "\"questions\"".length());
		if (arrayStart < 0) {
			return List.of();
		}
		List<GeneratedQuestion> recovered = new ArrayList<>();
		boolean inString = false;
		boolean escaped = false;
		int depth = 0;
		int objectStart = -1;
		for (int i = arrayStart + 1; i < json.length(); i++) {
			char ch = json.charAt(i);
			if (inString) {
				if (escaped) {
					escaped = false;
				} else if (ch == '\\') {
					escaped = true;
				} else if (ch == '"') {
					inString = false;
				}
				continue;
			}
			if (ch == '"') {
				inString = true;
			} else if (ch == '{') {
				if (depth == 0) {
					objectStart = i;
				}
				depth++;
			} else if (ch == '}') {
				if (depth > 0) {
					depth--;
					if (depth == 0 && objectStart >= 0) {
						String objectJson = json.substring(objectStart, i + 1);
						objectStart = -1;
						try {
							GeneratedQuestion item = objectMapper.readValue(objectJson, GeneratedQuestion.class);
							if (item != null) {
								recovered.add(item);
							}
						} catch (Exception ignored) {
							// Skip incomplete or malformed object fragment.
						}
					}
				}
			} else if (ch == ']' && depth == 0) {
				break;
			}
		}
		return recovered;
	}

	static String escapeCollidingLatexCommands(String json) {
		return COLLIDING_LATEX_PATTERN.matcher(json).replaceAll("\\\\\\\\");
	}

	static String escapeRawControlCharsInStrings(String json) {
		if (json == null || json.isEmpty()) {
			return json;
		}
		StringBuilder sb = new StringBuilder(json.length() + 16);
		boolean inString = false;
		boolean escaped = false;
		for (int i = 0; i < json.length(); i++) {
			char ch = json.charAt(i);
			if (inString) {
				if (escaped) {
					sb.append(ch);
					escaped = false;
				} else if (ch == '\\') {
					sb.append(ch);
					escaped = true;
				} else if (ch == '"') {
					sb.append(ch);
					inString = false;
				} else if (ch == '\n') {
					sb.append("\\n");
				} else if (ch == '\r') {
					sb.append("\\r");
				} else if (ch == '\t') {
					sb.append("\\t");
				} else {
					sb.append(ch);
				}
			} else {
				sb.append(ch);
				if (ch == '"') {
					inString = true;
				}
			}
		}
		return sb.toString();
	}
}
