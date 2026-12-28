package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;

class AIResponseValidatorTest {
	private final AIResponseValidator validator = new AIResponseValidator();

	@Test
	void acceptsCompleteQuestionAndOptionalReference() {
		assertThat(validator.validate(List.of(question("Q1")), 5)).hasSize(1);
	}

	@Test
	void rejectsMissingOptionAndEmptyExplanation() {
		GeneratedQuestion invalid = new GeneratedQuestion("Q1", Map.of("A", "a", "B", "b", "C", "c"), "A", " ", null);
		assertThatThrownBy(() -> validator.validate(List.of(invalid), 5)).isInstanceOf(AIResponseValidationException.class);
	}

	@Test
	void rejectsAnswerOutsideTheSupportedOptionKeys() {
		GeneratedQuestion invalid = new GeneratedQuestion("Q1", Map.of("A", "a", "B", "b", "C", "c", "D", "d"), "E", "Giải thích", null);
		assertThatThrownBy(() -> validator.validate(List.of(invalid), 1))
				.isInstanceOf(AIResponseValidationException.class)
				.hasMessageContaining("correct_answer phải là A, B, C hoặc D");
	}

	@Test
	void rejectsDuplicateQuestionsIgnoringCaseAndWhitespace() {
		assertThatThrownBy(() -> validator.validate(List.of(question("Which?"), question(" which? ")), 5))
				.isInstanceOf(AIResponseValidationException.class).hasMessageContaining("trùng lặp");
	}

	@Test
	void rejectsEmptyArrayAndMoreQuestionsThanRequested() {
		assertThatThrownBy(() -> validator.validate(List.of(), 5)).isInstanceOf(AIResponseValidationException.class);
		assertThatThrownBy(() -> validator.validate(List.of(question("Q1"), question("Q2")), 1))
				.isInstanceOf(AIResponseValidationException.class);
	}

	@Test
	void deduplicatesAgainstExistingAndWithinBatch() {
		var seen = java.util.Set.of(AIResponseValidator.normalizeQuestionText("Already asked?"));
		List<GeneratedQuestion> result = validator.validateAndDeduplicate(
				List.of(question(" already asked? "), question("New 1?"), question("new 1?"), question("New 2?")),
				5, seen);
		assertThat(result.stream().map(q -> q.questionText()).toList()).containsExactly("New 1?", "New 2?");
	}

	@Test
	void throwsWhenAllQuestionsAreDuplicates() {
		var seen = java.util.Set.of(AIResponseValidator.normalizeQuestionText("Only?"));
		assertThatThrownBy(() -> validator.validateAndDeduplicate(List.of(question("only?")), 5, seen))
				.isInstanceOf(AIResponseValidationException.class)
				.hasMessageContaining("trùng lặp");
	}

	private GeneratedQuestion question(String text) {
		return new GeneratedQuestion(text, Map.of("A", "a", "B", "b", "C", "c", "D", "d"), "A", "Giải thích", null);
	}
}
