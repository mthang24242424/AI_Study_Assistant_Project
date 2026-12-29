package vn.studyassistant.aigeneration.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;

@Component
public class AIResponseValidator {
	private static final Logger logger = LoggerFactory.getLogger(AIResponseValidator.class);
	private static final Set<String> OPTION_KEYS = Set.of("A", "B", "C", "D");
	private static final Pattern FRAC_PATTERN = Pattern.compile("\\\\frac\\{([^{}]+)\\}\\{([^{}]+)\\}");
	private static final Pattern INLINE_MATH_PATTERN = Pattern.compile(
			"\\$([A-Za-z0-9α-ωΑ-ΩΔμ±≤≥≠≈∞→←⇌×·°^_{}()\\[\\]+*/=.,\\-\\s\\\\]{1,80}?)\\$");
	private static final Pattern SUB_BRACED = Pattern.compile("_\\{([0-9+\\-ni]+)\\}");
	private static final Pattern SUB_SINGLE = Pattern.compile("_([0-9+\\-ni])");
	private static final Pattern SUP_BRACED = Pattern.compile("\\^\\{([0-9+\\-n]+)\\}");
	private static final Pattern SUP_SINGLE = Pattern.compile("\\^([0-9+\\-n])");
	private static final Pattern CONTROL_CHARS = Pattern.compile("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]");
	private static final Pattern TOKEN_SPLIT_PATTERN = Pattern.compile("[^\\p{L}\\p{N}]+");
	private static final Pattern NON_SHUFFLABLE_OPTION_PATTERN = Pattern.compile(
			"(?iuU)\\b(cả\\s+[abcd]|tất\\s+cả|a\\s*(,|và|&)\\s*b|b\\s*(,|và|&)\\s*c|a\\s*(,|và|&)\\s*c|các\\s+(đáp\\s+án|phương\\s+án|nhận\\s+định|phát\\s+biểu)\\s+trên|đều\\s+(đúng|sai)|cả\\s+hai|cả\\s+ba|không\\s+có\\s+(đáp\\s+án|phương\\s+án)\\s+nào)\\b");
	private static final Pattern EXPLANATION_REFERENCES_LETTERS_PATTERN = Pattern.compile(
			"(?iuU)\\b(ý|đáp\\s+án|phương\\s+án|lựa\\s+chọn)\\s+[abcd]\\b|\\b[abcd]\\s+(đúng|sai|chính\\s+xác|không\\s+chính\\s+xác)\\b");
	private static final List<String> ORDERED_KEYS = List.of("A", "B", "C", "D");
	private static final Pattern ROMAN_STATEMENT_PATTERN = Pattern.compile("(?<!\\n)(?<=[:.;!?])\\s+((?:I|II|III|IV)\\.\\s+)");
	private static final Pattern NUMERIC_ONLY_OPTION_PATTERN = Pattern.compile("^\\s*[\\d.,+\\-–—/%°\\s]+\\s*$");
	private static final double NEAR_DUPLICATE_JACCARD_THRESHOLD = 0.58;
	private static final int MIN_TOKENS_FOR_SIMILARITY = 5;
	private static final Set<String> STOPWORDS = Set.of(
			"khi", "nói", "về", "của", "các", "sau", "đây", "nào", "trong", "được",
			"là", "làm", "cho", "với", "một", "những", "phát", "biểu", "đúng", "sai",
			"không", "có", "và", "hay", "hoặc", "theo", "gì", "như", "thế", "câu",
			"hãy", "chọn", "nhận", "định", "khẳng", "ở", "từ", "đến", "để", "vào",
			"ra", "bằng", "do", "bị", "bởi", "tại", "trên", "dưới", "nên", "mà",
			"rằng", "thì", "nhất", "chính", "chủ", "yếu", "quan", "trọng");

	private static final Map<String, String> LATEX_SYMBOLS = Map.ofEntries(
			Map.entry("\\alpha", "α"),
			Map.entry("\\beta", "β"),
			Map.entry("\\gamma", "γ"),
			Map.entry("\\delta", "δ"),
			Map.entry("\\Delta", "Δ"),
			Map.entry("\\mu", "μ"),
			Map.entry("\\pi", "π"),
			Map.entry("\\omega", "ω"),
			Map.entry("\\Omega", "Ω"),
			Map.entry("\\lambda", "λ"),
			Map.entry("\\theta", "θ"),
			Map.entry("\\sigma", "σ"),
			Map.entry("\\rightleftharpoons", "⇌"),
			Map.entry("\\leftrightarrow", "⇌"),
			Map.entry("\\rightarrow", "→"),
			Map.entry("\\leftarrow", "←"),
			Map.entry("\\times", "×"),
			Map.entry("\\cdot", "·"),
			Map.entry("\\pm", "±"),
			Map.entry("\\leq", "≤"),
			Map.entry("\\geq", "≥"),
			Map.entry("\\neq", "≠"),
			Map.entry("\\approx", "≈"),
			Map.entry("\\infty", "∞"),
			Map.entry("\\degree", "°"),
			Map.entry("^\\circ", "°"),
			Map.entry("\\to", "→"),
			Map.entry("\\le", "≤"),
			Map.entry("\\ge", "≥"),
			Map.entry("\\ne", "≠"));

	public static String normalizeQuestionText(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFKC)
				.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
	}

	public static String sanitizeDisplayText(String raw) {
		if (raw == null) {
			return null;
		}
		String result = raw.replace("\u0008eta", "β");
		result = CONTROL_CHARS.matcher(result).replaceAll("");
		result = replaceLatexCommands(result);

		Matcher mathMatcher = INLINE_MATH_PATTERN.matcher(result);
		StringBuilder sb = new StringBuilder(result.length());
		while (mathMatcher.find()) {
			String inner = mathMatcher.group(1);
			if (inner.startsWith(" ") || inner.endsWith(" ")) {
				mathMatcher.appendReplacement(sb, Matcher.quoteReplacement(mathMatcher.group(0)));
				continue;
			}
			String converted = convertMathScripts(inner);
			mathMatcher.appendReplacement(sb, Matcher.quoteReplacement(converted));
		}
		mathMatcher.appendTail(sb);
		return sb.toString();
	}

	private static String replaceLatexCommands(String text) {
		String result = FRAC_PATTERN.matcher(text).replaceAll("$1/$2");
		result = result.replace("^\\circ", "°");
		for (Map.Entry<String, String> entry : LATEX_SYMBOLS.entrySet()) {
			String key = entry.getKey();
			if (key.startsWith("^")) {
				continue;
			}
			result = result.replaceAll(Pattern.quote(key) + "(?![a-zA-Z])", Matcher.quoteReplacement(entry.getValue()));
		}
		return result;
	}

	private static String convertMathScripts(String math) {
		String out = replaceScript(math, SUB_BRACED, false);
		out = replaceScript(out, SUB_SINGLE, false);
		out = replaceScript(out, SUP_BRACED, true);
		out = replaceScript(out, SUP_SINGLE, true);
		out = out.replace("{", "").replace("}", "");
		return out;
	}

	private static String replaceScript(String input, Pattern pattern, boolean superscript) {
		Matcher matcher = pattern.matcher(input);
		StringBuilder sb = new StringBuilder(input.length());
		while (matcher.find()) {
			String mapped = mapScriptChars(matcher.group(1), superscript);
			matcher.appendReplacement(sb, Matcher.quoteReplacement(mapped));
		}
		matcher.appendTail(sb);
		return sb.toString();
	}

	private static String mapScriptChars(String chars, boolean superscript) {
		StringBuilder sb = new StringBuilder(chars.length());
		for (int i = 0; i < chars.length(); i++) {
			char c = chars.charAt(i);
			sb.append(superscript ? toSuperscript(c) : toSubscript(c));
		}
		return sb.toString();
	}

	private static char toSubscript(char c) {
		return switch (c) {
			case '0' -> '₀';
			case '1' -> '₁';
			case '2' -> '₂';
			case '3' -> '₃';
			case '4' -> '₄';
			case '5' -> '₅';
			case '6' -> '₆';
			case '7' -> '₇';
			case '8' -> '₈';
			case '9' -> '₉';
			case '+' -> '₊';
			case '-' -> '₋';
			case 'n' -> 'ₙ';
			case 'i' -> 'ᵢ';
			default -> c;
		};
	}

	private static char toSuperscript(char c) {
		return switch (c) {
			case '0' -> '⁰';
			case '1' -> '¹';
			case '2' -> '²';
			case '3' -> '³';
			case '4' -> '⁴';
			case '5' -> '⁵';
			case '6' -> '⁶';
			case '7' -> '⁷';
			case '8' -> '⁸';
			case '9' -> '⁹';
			case '+' -> '⁺';
			case '-' -> '⁻';
			case 'n' -> 'ⁿ';
			default -> c;
		};
	}

	public List<GeneratedQuestion> validate(List<GeneratedQuestion> questions, int requestedCount) {
		if (questions == null || questions.isEmpty() || questions.size() > requestedCount) {
			throw new AIResponseValidationException("Số câu hỏi trả về không hợp lệ");
		}
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < questions.size(); i++) {
			GeneratedQuestion question = questions.get(i);
			validateQuestionFields(question, i);
			String normalized = normalizeQuestionText(question.questionText());
			if (!seen.add(normalized)) throw invalidQuestion(i, "Phát hiện câu hỏi trùng lặp");
		}
		return List.copyOf(questions);
	}

	public List<GeneratedQuestion> validateAndDeduplicate(
			List<GeneratedQuestion> questions,
			int maxCount,
			Set<String> seenNormalized) {
		if (questions == null || questions.isEmpty()) {
			throw new AIResponseValidationException("Số câu hỏi trả về không hợp lệ");
		}
		Set<String> batchSeen = new HashSet<>();
		List<Set<String>> acceptedTokenSets = new ArrayList<>();
		if (seenNormalized != null) {
			for (String existing : seenNormalized) {
				Set<String> tokens = extractContentTokens(existing);
				if (tokens.size() >= MIN_TOKENS_FOR_SIMILARITY) {
					acceptedTokenSets.add(tokens);
				}
			}
		}
		List<GeneratedQuestion> unique = new ArrayList<>();
		for (int i = 0; i < questions.size(); i++) {
			GeneratedQuestion sanitized = sanitizeQuestion(questions.get(i));
			try {
				validateQuestionFields(sanitized, i);
			} catch (AIResponseValidationException exception) {
				logger.warn("Skipping malformed generated question: {}", exception.getMessage());
				continue;
			}
			String normalized = normalizeQuestionText(sanitized.questionText());
			if ((seenNormalized != null && seenNormalized.contains(normalized)) || !batchSeen.add(normalized)) {
				continue;
			}
			Set<String> candidateTokens = extractContentTokens(normalized);
			if (isNearDuplicateOfAny(candidateTokens, acceptedTokenSets)) {
				logger.warn("Skipping near-duplicate generated question: {}", sanitized.questionText());
				continue;
			}
			if (candidateTokens.size() >= MIN_TOKENS_FOR_SIMILARITY) {
				acceptedTokenSets.add(candidateTokens);
			}
			unique.add(sanitized);
			if (unique.size() >= maxCount) {
				break;
			}
		}
		if (unique.isEmpty()) {
			throw new AIResponseValidationException("Không có câu hỏi hợp lệ hoặc tất cả đều trùng lặp");
		}
		return List.copyOf(unique);
	}

	static Set<String> extractContentTokens(String normalizedText) {
		Set<String> tokens = new HashSet<>();
		for (String part : TOKEN_SPLIT_PATTERN.split(normalizedText)) {
			if (part.length() >= 2 && !STOPWORDS.contains(part)) {
				tokens.add(part);
			}
		}
		return tokens;
	}

	static boolean isNearDuplicate(Set<String> tokensA, Set<String> tokensB) {
		if (Math.min(tokensA.size(), tokensB.size()) < MIN_TOKENS_FOR_SIMILARITY) {
			return false;
		}
		int intersection = 0;
		Set<String> smaller = tokensA.size() <= tokensB.size() ? tokensA : tokensB;
		Set<String> larger = tokensA.size() <= tokensB.size() ? tokensB : tokensA;
		for (String token : smaller) {
			if (larger.contains(token)) {
				intersection++;
			}
		}
		int union = tokensA.size() + tokensB.size() - intersection;
		return union > 0 && ((double) intersection / union) >= NEAR_DUPLICATE_JACCARD_THRESHOLD;
	}

	private boolean isNearDuplicateOfAny(Set<String> candidateTokens, List<Set<String>> existingTokenSets) {
		if (candidateTokens.size() < MIN_TOKENS_FOR_SIMILARITY) {
			return false;
		}
		for (Set<String> existing : existingTokenSets) {
			if (isNearDuplicate(candidateTokens, existing)) {
				return true;
			}
		}
		return false;
	}

	private GeneratedQuestion sanitizeQuestion(GeneratedQuestion question) {
		if (question == null) {
			return null;
		}
		Map<String, String> normalizedOptions = null;
		if (question.options() != null) {
			normalizedOptions = new LinkedHashMap<>();
			for (Map.Entry<String, String> entry : question.options().entrySet()) {
				if (entry.getKey() == null) {
					continue;
				}
				String key = entry.getKey().strip().toUpperCase(Locale.ROOT);
				if (key.endsWith(".") || key.endsWith(")")) {
					key = key.substring(0, key.length() - 1).strip();
				}
				if (OPTION_KEYS.contains(key)) {
					normalizedOptions.put(key, sanitizeDisplayText(entry.getValue()));
				}
			}
		}
		String answer = question.correctAnswer();
		if (answer != null) {
			answer = answer.strip().toUpperCase(Locale.ROOT);
			if (answer.endsWith(".") || answer.endsWith(")")) {
				answer = answer.substring(0, answer.length() - 1).strip();
			}
		}
		return new GeneratedQuestion(
				formatRomanStatements(sanitizeDisplayText(question.questionText())),
				normalizedOptions,
				answer,
				sanitizeDisplayText(question.explanation()),
				sanitizeDisplayText(question.sourceReference()));
	}

	static String formatRomanStatements(String text) {
		if (text == null || !text.contains("I.") || !text.contains("II.") || !text.contains("III.")) {
			return text;
		}
		String formatted = ROMAN_STATEMENT_PATTERN.matcher(text).replaceAll("\n$1");
		formatted = formatted.replaceFirst("(?<!\\n)\\s+(Số (?:phát biểu|nhận định|kết luận)\\s+(?:đúng|sai|chính xác|không chính xác)[^\\n]*)", "\n$1");
		return formatted;
	}

	static List<GeneratedQuestion> rebalanceAnswerDistribution(List<GeneratedQuestion> questions) {
		if (questions == null || questions.size() < 4) {
			return questions;
		}
		int[] counts = new int[4];
		for (GeneratedQuestion q : questions) {
			int idx = ORDERED_KEYS.indexOf(q.correctAnswer());
			if (idx >= 0) {
				counts[idx]++;
			}
		}
		Random random = new Random(questions.size() * 31L + counts[0] * 7L + counts[1] * 13L);
		List<GeneratedQuestion> result = new ArrayList<>(questions.size());
		for (GeneratedQuestion q : questions) {
			if (!canShuffleOptions(q)) {
				result.add(q);
				continue;
			}
			int currentIdx = ORDERED_KEYS.indexOf(q.correctAnswer());
			if (currentIdx < 0) {
				result.add(q);
				continue;
			}
			int minCount = counts[0];
			for (int c : counts) {
				minCount = Math.min(minCount, c);
			}
			if (counts[currentIdx] <= minCount + 1) {
				result.add(q);
				continue;
			}
			List<Integer> targetCandidates = new ArrayList<>();
			for (int i = 0; i < 4; i++) {
				if (counts[i] == minCount) {
					targetCandidates.add(i);
				}
			}
			int targetIdx = targetCandidates.get(random.nextInt(targetCandidates.size()));
			String correctText = q.options().get(ORDERED_KEYS.get(currentIdx));
			List<String> distractors = new ArrayList<>(3);
			for (String key : ORDERED_KEYS) {
				if (!key.equals(ORDERED_KEYS.get(currentIdx))) {
					distractors.add(q.options().get(key));
				}
			}
			Collections.shuffle(distractors, random);
			Map<String, String> reordered = new LinkedHashMap<>();
			int distractorPos = 0;
			for (int i = 0; i < 4; i++) {
				String key = ORDERED_KEYS.get(i);
				if (i == targetIdx) {
					reordered.put(key, correctText);
				} else {
					reordered.put(key, distractors.get(distractorPos++));
				}
			}
			counts[currentIdx]--;
			counts[targetIdx]++;
			result.add(new GeneratedQuestion(
					q.questionText(),
					reordered,
					ORDERED_KEYS.get(targetIdx),
					q.explanation(),
					q.sourceReference()));
		}
		return List.copyOf(result);
	}

	private static boolean canShuffleOptions(GeneratedQuestion q) {
		Map<String, String> options = q.options();
		if (options == null || !options.keySet().equals(OPTION_KEYS)) {
			return false;
		}
		if (q.explanation() != null && EXPLANATION_REFERENCES_LETTERS_PATTERN.matcher(q.explanation()).find()) {
			return false;
		}
		// Preserve ordering for numeric options (e.g. "1", "2", "3", "4" or sorted calculation results)
		boolean allNumeric = true;
		for (String key : ORDERED_KEYS) {
			String value = options.get(key);
			if (value == null) {
				return false;
			}
			if (NON_SHUFFLABLE_OPTION_PATTERN.matcher(value).find()) {
				return false;
			}
			if (!NUMERIC_ONLY_OPTION_PATTERN.matcher(value).matches()) {
				allNumeric = false;
			}
		}
		return !allNumeric;
	}

	private void validateQuestionFields(GeneratedQuestion question, int index) {
		if (question == null) {
			throw invalidQuestion(index, "question_text không được để trống");
		}
		if (blank(question.questionText())) throw invalidQuestion(index, "question_text không được để trống");
		Map<String, String> options = question.options();
		if (options == null) {
			throw invalidQuestion(index, "options phải có đúng bốn khóa A, B, C, D");
		}
		if (!options.keySet().equals(OPTION_KEYS)) throw invalidQuestion(index, "options phải có đúng bốn khóa A, B, C, D");
		for (String key : OPTION_KEYS) if (blank(options.get(key))) throw invalidQuestion(index, "Lựa chọn " + key + " không được để trống");
		if (question.correctAnswer() == null || !OPTION_KEYS.contains(question.correctAnswer())) throw invalidQuestion(index, "correct_answer phải là A, B, C hoặc D");
		if (blank(question.explanation())) throw invalidQuestion(index, "explanation không được để trống");
	}

	private boolean blank(String value) { return value == null || value.isBlank(); }
	private AIResponseValidationException invalidQuestion(int index, String message) {
		return new AIResponseValidationException("Câu hỏi " + (index + 1) + ": " + message);
	}
}
