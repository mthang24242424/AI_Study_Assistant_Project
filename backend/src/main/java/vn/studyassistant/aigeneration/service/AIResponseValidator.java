package vn.studyassistant.aigeneration.service;

import java.text.Normalizer;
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

	public List<GeneratedQuestion> validate(List<GeneratedQuestion> questions, int requestedCount) {
		if (questions == null || questions.isEmpty() || questions.size() > requestedCount) {
			throw new AIResponseValidationException("Số câu hỏi trả về không hợp lệ");
		}
		Set<String> seen = new HashSet<>();
		for (int i = 0; i < questions.size(); i++) {
			GeneratedQuestion question = questions.get(i);
			if (question == null) {
				throw invalidQuestion(i, "question_text không được để trống");
			}
			if (blank(question.questionText())) throw invalidQuestion(i, "question_text không được để trống");
			Map<String, String> options = question.options();
			if (options == null) {
				throw invalidQuestion(i, "options phải có đúng bốn khóa A, B, C, D");
			}
			if (!options.keySet().equals(OPTION_KEYS)) throw invalidQuestion(i, "options phải có đúng bốn khóa A, B, C, D");
			for (String key : OPTION_KEYS) if (blank(options.get(key))) throw invalidQuestion(i, "Lựa chọn " + key + " không được để trống");
			if (question.correctAnswer() == null || !OPTION_KEYS.contains(question.correctAnswer())) throw invalidQuestion(i, "correct_answer phải là A, B, C hoặc D");
			if (blank(question.explanation())) throw invalidQuestion(i, "explanation không được để trống");
			String normalized = Normalizer.normalize(question.questionText(), Normalizer.Form.NFKC)
					.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
			if (!seen.add(normalized)) throw invalidQuestion(i, "Phát hiện câu hỏi trùng lặp");
		}
		return List.copyOf(questions);
	}

	private boolean blank(String value) { return value == null || value.isBlank(); }
	private AIResponseValidationException invalidQuestion(int index, String message) {
		return new AIResponseValidationException("Câu hỏi " + (index + 1) + ": " + message);
	}
}
