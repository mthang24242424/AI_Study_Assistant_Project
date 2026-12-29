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

	@Test
	void normalizesAnswerAndSkipsSingleMalformedQuestionInBatch() {
		GeneratedQuestion malformed = new GeneratedQuestion("Bad", Map.of("A", "a", "B", "b", "C", "c"), "A", "Giải thích", null);
		GeneratedQuestion slightlyOff = new GeneratedQuestion("Good?", Map.of("a", "1", "b.", "2", "c", "3", "d", "4"), "b.", "Vì B", null);
		List<GeneratedQuestion> result = validator.validateAndDeduplicate(List.of(malformed, slightlyOff), 5, java.util.Set.of());
		assertThat(result).hasSize(1);
		assertThat(result.getFirst().correctAnswer()).isEqualTo("B");
		assertThat(result.getFirst().options()).containsKeys("A", "B", "C", "D");
	}

	@Test
	void sanitizesInlineLatexAndCorruptedBetaIntoPlainUnicode() {
		assertThat(AIResponseValidator.sanitizeDisplayText("Liên kết $\\beta$-1,4-glycosidic"))
				.isEqualTo("Liên kết β-1,4-glycosidic");
		assertThat(AIResponseValidator.sanitizeDisplayText("Liên kết $\u0008eta$-1,4-glycosidic"))
				.isEqualTo("Liên kết β-1,4-glycosidic");
		assertThat(AIResponseValidator.sanitizeDisplayText("$Gram^+$ và $Gram^-$"))
				.isEqualTo("Gram⁺ và Gram⁻");
		assertThat(AIResponseValidator.sanitizeDisplayText("$O_2$, $CO_2$, $H_2O$"))
				.isEqualTo("O₂, CO₂, H₂O");
		assertThat(AIResponseValidator.sanitizeDisplayText("Pha $G_1$ và ($2n$)"))
				.isEqualTo("Pha G₁ và (2n)");
		assertThat(AIResponseValidator.sanitizeDisplayText("giá $5 và $10"))
				.isEqualTo("giá $5 và $10");
	}

	@Test
	void filtersNearDuplicateRephrasedQuestionsAcrossBatches() {
		String q10 = "Trong chu kì tế bào ở sinh vật nhân thực, sự kiện quan trọng nào diễn ra chủ yếu ở pha S của kì trung gian?";
		String q34 = "Sự kiện cốt lõi nào diễn ra ở pha S của kì trung gian trong chu kì tế bào ở sinh vật nhân thực?";
		String q18 = "Bệnh HIV/AIDS ở người do loại virus nào gây ra và virus này tấn công chủ yếu vào loại tế bào nào của hệ miễn dịch?";
		String q40 = "Bệnh AIDS ở người do loại virus nào gây ra và loại virus này đặc biệt tấn công phá huỷ dòng tế bào nào của hệ miễn dịch?";
		String qDistinct = "Trong quá trình nguyên phân, các nhiễm sắc thể co xoắn cực đại ở kì nào?";

		var seen = java.util.Set.of(
				AIResponseValidator.normalizeQuestionText(q10),
				AIResponseValidator.normalizeQuestionText(q18));
		List<GeneratedQuestion> result = validator.validateAndDeduplicate(
				List.of(question(q34), question(q40), question(qDistinct)), 5, seen);

		assertThat(result.stream().map(q -> q.questionText()).toList()).containsExactly(qDistinct);
	}

	@Test
	void formatsInlineRomanStatementsOntoSeparateLines() {
		String raw = "Xét các phát biểu sau: I. Ý thứ nhất. II. Ý thứ hai. III. Ý thứ ba. IV. Ý thứ tư. Số phát biểu đúng là:";
		String formatted = AIResponseValidator.formatRomanStatements(raw);

		assertThat(formatted).contains("\nI. Ý thứ nhất.", "\nII. Ý thứ hai.", "\nIII. Ý thứ ba.", "\nIV. Ý thứ tư.", "\nSố phát biểu đúng là:");

		String rawNhandinh = "Xét các nhận định: I. Ý 1. II. Ý 2. III. Ý 3. IV. Ý 4. Số nhận định chính xác là:";
		assertThat(AIResponseValidator.formatRomanStatements(rawNhandinh))
				.contains("\nIV. Ý 4.", "\nSố nhận định chính xác là:");
	}

	@Test
	void rebalancesSkewedAnswersWhileKeepingTextMappingsAndSkippingMetaOrNumericOptions() {
		List<GeneratedQuestion> skewed = new java.util.ArrayList<>();
		for (int i = 0; i < 8; i++) {
			skewed.add(new GeneratedQuestion(
					"Câu văn " + i,
					Map.of("A", "Sai A", "B", "Đúng " + i, "C", "Sai C", "D", "Sai D"),
					"B", "Vì đúng " + i, null));
		}
		GeneratedQuestion numeric = new GeneratedQuestion(
				"Số phát biểu đúng?",
				Map.of("A", "1", "B", "2", "C", "3", "D", "4"),
				"B", "Vì 2", null);
		GeneratedQuestion meta = new GeneratedQuestion(
				"Câu meta?",
				Map.of("A", "Ý 1", "B", "Ý 2", "C", "Cả A và B đều đúng", "D", "Ý 4"),
				"C", "Vì cả hai", null);
		GeneratedQuestion letterExplanation = new GeneratedQuestion(
				"Câu giải thích theo chữ?",
				Map.of("A", "Sai 1", "B", "Đúng B", "C", "Sai 3", "D", "Sai 4"),
				"B", "Ý A sai, ý B chính xác vì...", null);
		skewed.add(numeric);
		skewed.add(meta);
		skewed.add(letterExplanation);

		List<GeneratedQuestion> balanced = AIResponseValidator.rebalanceAnswerDistribution(skewed);

		assertThat(balanced).hasSize(11);
		for (int i = 0; i < 8; i++) {
			GeneratedQuestion q = balanced.get(i);
			assertThat(q.options().get(q.correctAnswer())).isEqualTo("Đúng " + i);
		}
		long[] counts = new long[4];
		List<String> keys = List.of("A", "B", "C", "D");
		for (GeneratedQuestion q : balanced) {
			counts[keys.indexOf(q.correctAnswer())]++;
		}
		assertThat(counts[0]).isBetween(2L, 3L);
		assertThat(counts[1]).isBetween(2L, 4L);
		assertThat(counts[2]).isBetween(2L, 3L);
		assertThat(counts[3]).isBetween(2L, 3L);
		assertThat(balanced.get(8).options()).containsEntry("A", "1").containsEntry("B", "2").containsEntry("C", "3").containsEntry("D", "4");
		assertThat(balanced.get(9).correctAnswer()).isEqualTo("C");
		assertThat(balanced.get(9).options().get("C")).isEqualTo("Cả A và B đều đúng");
		assertThat(balanced.get(10).correctAnswer()).isEqualTo("B");
		assertThat(balanced.get(10).options().get("B")).isEqualTo("Đúng B");
	}

	@Test
	void doesNotShuffleQuestionWithVietnameseLetterReferenceAtStartOfExplanation() {
		GeneratedQuestion startsWithY = new GeneratedQuestion(
				"Câu mở đầu bằng Ý?",
				Map.of("A", "Sai A", "B", "Đúng B", "C", "Sai C", "D", "Sai D"),
				"B", "Ý A sai vì thiếu điều kiện", null);
		GeneratedQuestion startsWithDapAn = new GeneratedQuestion(
				"Câu mở đầu bằng Đáp án?",
				Map.of("A", "Sai A", "B", "Đúng B", "C", "Sai C", "D", "Sai D"),
				"B", "Đáp án B đúng do bản chất phản ứng", null);
		List<GeneratedQuestion> input = new java.util.ArrayList<>();
		input.add(startsWithY);
		input.add(startsWithDapAn);
		for (int i = 0; i < 6; i++) {
			input.add(new GeneratedQuestion(
					"Câu thường " + i,
					Map.of("A", "Sai A", "B", "Đúng " + i, "C", "Sai C", "D", "Sai D"),
					"B", "Giải thích chuyên môn " + i, null));
		}

		List<GeneratedQuestion> balanced = AIResponseValidator.rebalanceAnswerDistribution(input);
		assertThat(balanced.get(0).correctAnswer()).isEqualTo("B");
		assertThat(balanced.get(0).options().get("B")).isEqualTo("Đúng B");
		assertThat(balanced.get(1).correctAnswer()).isEqualTo("B");
		assertThat(balanced.get(1).options().get("B")).isEqualTo("Đúng B");
	}

	private GeneratedQuestion question(String text) {
		return new GeneratedQuestion(text, Map.of("A", "a", "B", "b", "C", "c", "D", "d"), "A", "Giải thích", null);
	}
}
