package vn.studyassistant.aigeneration.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
	private static final List<String> ORDERED_KEYS = List.of("A", "B", "C", "D");
	private static final Pattern COLLIDING_LATEX_PREFIX_PATTERN = Pattern.compile(
			"^\\\\(?:beta|begin|binom|bar|boxed|frac|forall|neq|ne(?![a-zA-Z])|nu(?![a-zA-Z])|nabla|notin|rightarrow|rightleftharpoons|right|rho|times|theta|tau|to(?![a-zA-Z])|tan|text|tilde|triangle|top|tfrac)(?![a-zA-Z])");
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
		json = sanitizeJsonStringEscapes(json);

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
			JsonNode questions = root == null ? null : (root.isArray() ? root : root.get("questions"));
			if (questions == null || !questions.isArray()) {
				throw new AIResponseValidationException("Trường questions phải là mảng");
			}
			List<GeneratedQuestion> parsed = new ArrayList<>(questions.size());
			for (int i = 0; i < questions.size(); i++) {
				GeneratedQuestion item = parseQuestionNode(questions.get(i), i);
				if (item != null) {
					parsed.add(item);
				}
			}
			return parsed;
		} catch (AIResponseValidationException exception) {
			throw exception;
		} catch (Exception exception) {
			throw new AIResponseValidationException("JSON do AI trả về không hợp lệ", exception);
		}
	}

	private GeneratedQuestion parseQuestionNode(JsonNode node, int index) {
		if (node == null || !node.isObject()) {
			return null;
		}
		JsonNode figureNode = normalizeFigureNode(node.get("figure"));
		String questionText = textOrNull(node, "question_text");
		String explanation = textOrNull(node, "explanation");
		String sourceReference = textOrNull(node, "source_reference");

		JsonNode correctOptionTextNode = node.get("correct_option_text");
		JsonNode distractorsNode = node.get("distractors");
		if (correctOptionTextNode != null && correctOptionTextNode.isTextual()
				&& distractorsNode != null && distractorsNode.isArray() && distractorsNode.size() >= 3) {
			String correctText = correctOptionTextNode.asText("").strip();
			List<String> distractors = new ArrayList<>(3);
			for (int i = 0; i < distractorsNode.size() && distractors.size() < 3; i++) {
				String d = distractorsNode.get(i).isTextual() ? distractorsNode.get(i).asText("").strip() : "";
				if (!d.isBlank()) {
					distractors.add(d);
				}
			}
			if (correctText.isBlank() || distractors.size() < 3) {
				return null;
			}
			int seed = Math.abs((questionText == null ? index : questionText.hashCode() + index));
			int targetIdx = seed % 4;
			Map<String, String> options = new LinkedHashMap<>();
			int distractorPos = 0;
			for (int i = 0; i < 4; i++) {
				String key = ORDERED_KEYS.get(i);
				options.put(key, i == targetIdx ? correctText : distractors.get(distractorPos++));
			}
			return new GeneratedQuestion(
					questionText,
					options,
					ORDERED_KEYS.get(targetIdx),
					explanation,
					sourceReference,
					figureNode);
		}

		// Legacy schema fallback (options + correct_answer)
		Map<String, String> options = null;
		JsonNode optionsNode = node.get("options");
		if (optionsNode != null && optionsNode.isObject()) {
			options = new LinkedHashMap<>();
			for (var entry : optionsNode.properties()) {
				options.put(entry.getKey(), entry.getValue().isTextual() ? entry.getValue().asText() : null);
			}
		}
		String correctAnswer = textOrNull(node, "correct_answer");
		return new GeneratedQuestion(questionText, options, correctAnswer, explanation, sourceReference, figureNode);
	}

	private JsonNode normalizeFigureNode(JsonNode node) {
		if (node == null || node.isNull() || !node.isObject() || node.isEmpty()) {
			return null;
		}
		JsonNode typeNode = node.get("type");
		if (typeNode == null || !typeNode.isTextual() || typeNode.asText().isBlank()) {
			return null;
		}
		return node;
	}

	private String textOrNull(JsonNode node, String field) {
		JsonNode value = node.get(field);
		return value != null && value.isTextual() ? value.asText() : null;
	}

	private List<GeneratedQuestion> recoverCompleteQuestions(String json) {
		int arrayStart = -1;
		int keyIndex = json.indexOf("\"questions\"");
		if (keyIndex >= 0) {
			arrayStart = json.indexOf('[', keyIndex + "\"questions\"".length());
		} else {
			int trimmedFirst = 0;
			while (trimmedFirst < json.length() && Character.isWhitespace(json.charAt(trimmedFirst))) {
				trimmedFirst++;
			}
			if (trimmedFirst < json.length() && json.charAt(trimmedFirst) == '[') {
				arrayStart = trimmedFirst;
			}
		}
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
							JsonNode itemNode = objectMapper.readTree(objectJson);
							GeneratedQuestion item = parseQuestionNode(itemNode, recovered.size());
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

	static String sanitizeJsonStringEscapes(String json) {
		if (json == null || json.isEmpty()) {
			return json;
		}
		int len = json.length();
		StringBuilder sb = new StringBuilder(len + 32);
		boolean inString = false;
		for (int i = 0; i < len; i++) {
			char ch = json.charAt(i);
			if (!inString) {
				sb.append(ch);
				if (ch == '"') {
					inString = true;
				}
				continue;
			}
			if (ch == '"') {
				sb.append(ch);
				inString = false;
			} else if (ch == '\n') {
				sb.append("\\n");
			} else if (ch == '\r') {
				sb.append("\\r");
			} else if (ch == '\t') {
				sb.append("\\t");
			} else if (ch < 0x20) {
				// Strip disallowed raw control characters inside JSON strings.
			} else if (ch == '\\') {
				if (i + 1 >= len) {
					sb.append("\\\\");
					continue;
				}
				char next = json.charAt(i + 1);
				if (next == '\\' || next == '"' || next == '/') {
					sb.append('\\').append(next);
					i++;
				} else if (next == 'u' && i + 5 < len && isHexQuad(json, i + 2)) {
					sb.append(json, i, i + 6);
					i += 5;
				} else if (next == 'b' || next == 'f' || next == 'n' || next == 'r' || next == 't') {
					int windowEnd = Math.min(len, i + 24);
					if (COLLIDING_LATEX_PREFIX_PATTERN.matcher(json.substring(i, windowEnd)).find()) {
						sb.append("\\\\").append(next);
					} else {
						sb.append('\\').append(next);
					}
					i++;
				} else {
					// Invalid JSON escape (e.g. \sqrt, \sin, \cos, \int, \mathbb, \{, \}) -> escape backslash.
					sb.append("\\\\").append(next);
					i++;
				}
			} else {
				sb.append(ch);
			}
		}
		return sb.toString();
	}

	private static boolean isHexQuad(String text, int start) {
		for (int idx = start; idx < start + 4; idx++) {
			char c = text.charAt(idx);
			boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
			if (!hex) {
				return false;
			}
		}
		return true;
	}
}
