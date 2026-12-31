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
	void sanitizesMathLatexSymbolsIntoReadableUnicode() {
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\sqrt{2}$"))
				.isEqualTo("√2");
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\sin x$"))
				.isEqualTo("sin x");
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\forall x \\in \\mathbb{R}$"))
				.isEqualTo("∀ x ∈ ℝ");
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\dfrac{1}{2}$"))
				.isEqualTo("1/2");
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\mathbb{R} \\setminus \\{-1\\}$"))
				.isEqualTo("ℝ \\ {-1}");
		assertThat(AIResponseValidator.sanitizeDisplayText("$S_\\max$"))
				.isEqualTo("S_max");
		assertThat(AIResponseValidator.sanitizeDisplayText("$S_\\min$"))
				.isEqualTo("S_min");
		assertThat(AIResponseValidator.sanitizeDisplayText("$1 + 2 + \\cdots + n$"))
				.isEqualTo("1 + 2 + ... + n");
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
	void keepsDistinctMathIntegralQuestionsWithDifferentNumbers() {
		String q1 = "Cho hàm số f(x) liên tục trên R thỏa mãn f(4 - x) = f(x) và tích phân từ 0 đến 4 của f(x)dx = 5. Tính tích phân từ 0 đến 4 của x.f(x)dx.";
		String q2 = "Cho hàm số f(x) có đạo hàm liên tục trên đoạn [0; 1] thỏa mãn f(1) = 3 và tích phân từ 0 đến 1 của x.f'(x)dx = 5. Tính giá trị của tích phân từ 0 đến 1 của f(x)dx.";
		String q3 = "Cho hàm số f(x) liên tục trên đoạn [0; 2] thỏa mãn f(2 - x) = f(x) và tích phân từ 0 đến 2 của f(x)dx = 6. Tính tích phân từ 0 đến 2 của x.f(x)dx.";
		String q2DuplicateSameNumbers = "Cho hàm số f(x) có đạo hàm liên tục trên [0; 1], biết f(1) = 3 và tích phân từ 0 đến 1 của x.f'(x)dx = 5. Giá trị tích phân từ 0 đến 1 của f(x)dx là:";

		List<GeneratedQuestion> result = validator.validateAndDeduplicate(
				List.of(question(q1), question(q2), question(q3), question(q2DuplicateSameNumbers)),
				10,
				java.util.Set.of());

		assertThat(result.stream().map(q -> q.questionText()).toList()).containsExactly(q1, q2, q3);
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

	@Test
	void preservesLatexInValidatedQuestions() {
		GeneratedQuestion mathQ = new GeneratedQuestion(
				"Tính $\\int_0^1 x\\,dx$",
				Map.of("A", "$\\frac{1}{2}$", "B", "$1$", "C", "$2$", "D", "$0$"),
				"A",
				"Vì $\\int_0^1 x\\,dx = \\frac{1}{2}$.",
				null);
		var result = validator.validateAndDeduplicate(List.of(mathQ), 5, java.util.Set.of());
		assertThat(result).hasSize(1);
		assertThat(result.getFirst().questionText()).isEqualTo("Tính $\\int_0^1 x\\,dx$");
		assertThat(result.getFirst().options().get("A")).isEqualTo("$\\frac{1}{2}$");
	}

	@Test
	void rejectsOrphanVisualReferenceWithoutFigureAndAcceptsWithValidFigure() throws Exception {
		var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
		GeneratedQuestion orphan = new GeneratedQuestion(
				"Cho hàm số có đồ thị như hình vẽ. Tìm cực đại?",
				Map.of("A", "1", "B", "2", "C", "3", "D", "4"),
				"A",
				"Nhìn vào điểm cao nhất trên đồ thị.",
				null);
		assertThatThrownBy(() -> validator.validateAndDeduplicate(List.of(orphan), 5, java.util.Set.of()))
				.isInstanceOf(AIResponseValidationException.class);

		var validFigure = mapper.readTree("{\"type\":\"function_graph\",\"expression\":\"x^3-3*x\",\"x_min\":-3,\"x_max\":3,\"y_min\":-4,\"y_max\":4}");
		GeneratedQuestion withFigure = new GeneratedQuestion(
				"Cho hàm số có đồ thị như hình vẽ. Tìm cực đại?",
				Map.of("A", "1", "B", "2", "C", "3", "D", "4"),
				"B",
				"Đạt cực đại tại $x=-1$ với $y=2$.",
				null,
				validFigure);
		var result = validator.validateAndDeduplicate(List.of(withFigure), 5, java.util.Set.of());
		assertThat(result).hasSize(1);
		assertThat(result.getFirst().figure()).isNotNull();
	}

	@Test
	void rejectsExplanationWithScratchpadLeak() {
		GeneratedQuestion leaked = new GeneratedQuestion(
				"Tính giá trị biểu thức?",
				Map.of("A", "1", "B", "2", "C", "3", "D", "4"),
				"A",
				"Ra 9/20 sai, tính lại được 1.",
				null);
		assertThatThrownBy(() -> validator.validateAndDeduplicate(List.of(leaked), 5, java.util.Set.of()))
				.isInstanceOf(AIResponseValidationException.class);
	}

	@Test
	void sanitizesComplexMathLatexAndVectorsCleanlyForPdfDisplay() {
		assertThat(AIResponseValidator.sanitizeDisplayText("$M_1(x_1; y_1)$")).isEqualTo("M₁(x₁; y₁)");
		assertThat(AIResponseValidator.sanitizeDisplayText("$Δ: y = ax + b$")).isEqualTo("Δ: y = ax + b");
		assertThat(AIResponseValidator.sanitizeDisplayText("$m > 2$")).isEqualTo("m > 2");
		assertThat(AIResponseValidator.sanitizeDisplayText("$m &gt; 2$")).isEqualTo("m > 2");
		assertThat(AIResponseValidator.sanitizeDisplayText("$ABCD.A'B'C'D'$")).isEqualTo("ABCD.A'B'C'D'");
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\frac{x^2 + 2x - 1}{x - 1}$")).isEqualTo("(x² + 2x - 1)/(x - 1)");
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\frac{2\\sqrt{35}}{3}$")).isEqualTo("2√35/3");
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\frac{\\sqrt{6}}{9}$")).isEqualTo("√6/9");
		assertThat(AIResponseValidator.sanitizeDisplayText("$\\overrightarrow{AB}$ và $\\overrightarrow{A'C}$"))
				.isEqualTo("→AB và →A'C");
	}

	@Test
	void rejectsMidSentenceDraftLeakInQuestionText() {
		GeneratedQuestion leaked = new GeneratedQuestion(
				"Tính tổng khoảng cách từ điểm M(2; 2) đến các trục tọa độ là bao nhiêu, nhưng xét đường thẳng (d) cắt Ox và Oy tại E, F.",
				Map.of("A", "3", "B", "5/2", "C", "3/2", "D", "2"),
				"C",
				"S = 3/2.",
				null);
		assertThatThrownBy(() -> validator.validateAndDeduplicate(List.of(leaked), 5, java.util.Set.of()))
				.isInstanceOf(AIResponseValidationException.class);
	}

	@Test
	void validatesExtraExpressionsAndShadeRangeOnFunctionGraph() throws Exception {
		var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
		var validMulti = mapper.readTree("""
				{"type":"function_graph","expression":"x^2 - 4*x + 3","extra_expressions":[{"expression":"x - 1","label":"y = x - 1","dashed":false}],"shade_x_range":[1,4],"x_min":-1,"x_max":5,"y_min":-2,"y_max":5}
				""");
		assertThat(AIResponseValidator.isValidFigure(validMulti)).isTrue();

		var emptyExtra = mapper.readTree("""
				{"type":"function_graph","expression":"x^2","extra_expressions":[{"expression":"   "}]}
				""");
		assertThat(AIResponseValidator.isValidFigure(emptyExtra)).isFalse();

		var badShade = mapper.readTree("""
				{"type":"function_graph","expression":"x^2","shade_x_range":[4,1]}
				""");
		assertThat(AIResponseValidator.isValidFigure(badShade)).isFalse();
	}

	private GeneratedQuestion question(String text) {
		return new GeneratedQuestion(text, Map.of("A", "a", "B", "b", "C", "c", "D", "d"), "A", "Giải thích", null);
	}
}
