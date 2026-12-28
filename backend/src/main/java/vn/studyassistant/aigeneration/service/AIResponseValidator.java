package vn.studyassistant.aigeneration.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;

@Component
public class AIResponseValidator {
	private static final Set<String> OPTION_KEYS = Set.of("A", "B", "C", "D");

	public static String normalizeQuestionText(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFKC)
				.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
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
		List<GeneratedQuestion> unique = new ArrayList<>();
		for (int i = 0; i < questions.size(); i++) {
			GeneratedQuestion question = questions.get(i);
			validateQuestionFields(question, i);
			String normalized = normalizeQuestionText(question.questionText());
			if ((seenNormalized != null && seenNormalized.contains(normalized)) || !batchSeen.add(normalized)) {
				continue;
			}
			unique.add(question);
			if (unique.size() >= maxCount) {
				break;
			}
		}
		if (unique.isEmpty()) {
			throw new AIResponseValidationException("Không có câu hỏi hợp lệ hoặc tất cả đều trùng lặp");
		}
		return List.copyOf(unique);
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
