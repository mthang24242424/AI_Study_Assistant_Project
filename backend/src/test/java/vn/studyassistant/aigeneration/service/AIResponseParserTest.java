package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class AIResponseParserTest {
	private final AIResponseParser parser = new AIResponseParser(new ObjectMapper());

	@Test
	void parsesAppendixSchemaAndJsonCodeFence() {
		var parsed = parser.parse("```json\n{\"questions\":[{\"question_text\":\"Q\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"correct_answer\":\"A\",\"explanation\":\"why\"}]}\n```");
		assertThat(parsed).hasSize(1);
		assertThat(parsed.getFirst().questionText()).isEqualTo("Q");
	}

	@Test
	void rejectsMalformedJsonAndMissingQuestionsArray() {
		assertThatThrownBy(() -> parser.parse("{broken")).isInstanceOf(AIResponseValidationException.class);
		assertThatThrownBy(() -> parser.parse("{}" )).isInstanceOf(AIResponseValidationException.class);
	}

	@Test
	void recoversCompleteQuestionsFromTruncatedJsonArray() {
		String truncated = "{\"questions\":["
				+ "{\"question_text\":\"Q1\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"correct_answer\":\"A\",\"explanation\":\"e1\"},"
				+ "{\"question_text\":\"Q2\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"correct_answer\":\"B\",\"explanation\":\"e2\"},"
				+ "{\"question_text\":\"Q3 cut off\",\"options\":{\"A\":\"a\",\"B\":\"unfini";
		var parsed = parser.parse(truncated);
		assertThat(parsed).hasSize(2);
		assertThat(parsed.stream().map(q -> q.questionText()).toList()).containsExactly("Q1", "Q2");
	}

	@Test
	void preservesUnescapedLatexBetaInsteadOfJsonBackspaceEscape() {
		String raw = "{\"questions\":[{\"question_text\":\"Liên kết\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"correct_answer\":\"A\",\"explanation\":\"Liên kết $\\beta$-1,4-glycosidic\"}]}";
		var parsed = parser.parse(raw);
		assertThat(parsed).hasSize(1);
		assertThat(parsed.getFirst().explanation()).isEqualTo("Liên kết $\\beta$-1,4-glycosidic");
		assertThat(parsed.getFirst().explanation()).doesNotContain("\u0008");
	}

	@Test
	void parsesRawNewlinesInsideJsonStringsWithoutRecoveryFallback() {
		String rawWithNewlines = "{\"questions\":[{\"question_text\":\"Xét các phát biểu sau:\nI. Ý một.\nII. Ý hai.\t(ghi chú)\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"explanation\":\"Vì I và II\nđều đúng.\",\"correct_answer\":\"A\"}]}";
		AIResponseParser.ParseResult result = parser.parseWithStatus(rawWithNewlines);

		assertThat(result.recovered()).isFalse();
		assertThat(result.questions()).hasSize(1);
		assertThat(result.questions().getFirst().questionText()).contains("\nI. Ý một.\nII. Ý hai.\t(ghi chú)");
		assertThat(result.questions().getFirst().explanation()).isEqualTo("Vì I và II\nđều đúng.");
	}

	@Test
	void parsesMathLatexEscapesInsideJsonStrings() {
		String raw = "{\"questions\":[{\"question_text\":\"Tính $\\int_0^1 \\sin x\\,dx$ với $\\forall x \\in \\mathbb{R}$ và $y = \\left(\\sqrt{2} + \\cos x + \\tan x\\right)$, $x \\in \\{1,2\\}$\\nDòng 2 é=\\u00e9\","
				+ "\"options\":{\"A\":\"$\\sqrt{2}$\",\"B\":\"$\\frac{1}{2}$\",\"C\":\"$\\pi$\",\"D\":\"0\"},"
				+ "\"explanation\":\"Dùng công thức $\\text{d}(\\cos x) = -\\sin x\\,dx$\",\"correct_answer\":\"A\"}]}";
		AIResponseParser.ParseResult result = parser.parseWithStatus(raw);

		assertThat(result.recovered()).isFalse();
		assertThat(result.questions()).hasSize(1);
		assertThat(result.questions().getFirst().questionText())
				.contains("\\sqrt{2}", "\\sin x", "\\cos x", "\\tan x", "\\mathbb{R}", "\\{1,2\\}", "\nDòng 2 é=é");
		assertThat(result.questions().getFirst().options().get("A")).isEqualTo("$\\sqrt{2}$");
		assertThat(result.questions().getFirst().explanation()).contains("\\text{d}(\\cos x)");
	}

	@Test
	void parsesTopLevelJsonArrayOfQuestions() {
		String raw = "[{\"question_text\":\"Q1\",\"options\":{\"A\":\"a\",\"B\":\"b\",\"C\":\"c\",\"D\":\"d\"},\"explanation\":\"e1\",\"correct_answer\":\"A\"}]";
		var parsed = parser.parse(raw);

		assertThat(parsed).hasSize(1);
		assertThat(parsed.getFirst().questionText()).isEqualTo("Q1");
	}

	@Test
	void parsesSolveFirstSchemaAndBuildsOptionsWithFigure() {
		String raw = """
				{
				  "questions": [
				    {
				      "question_text": "Cho hàm số có đồ thị như hình vẽ. Số điểm cực trị là?",
				      "figure": {
				        "type": "function_graph",
				        "expression": "x^3 - 3*x",
				        "x_min": -3,
				        "x_max": 3,
				        "y_min": -4,
				        "y_max": 4
				      },
				      "working_solution": "y' = 3x^2 - 3 = 0 <=> x = +-1 nên có 2 điểm cực trị.",
				      "correct_option_text": "$2$",
				      "distractors": ["$0$", "$1$", "$3$"],
				      "explanation": "Đạo hàm đổi dấu tại $x = -1$ và $x = 1$ nên hàm số có 2 điểm cực trị.",
				      "source_reference": "Chương I"
				    }
				  ]
				}
				""";
		var parsed = parser.parse(raw);

		assertThat(parsed).hasSize(1);
		var q = parsed.getFirst();
		assertThat(q.options()).containsKeys("A", "B", "C", "D");
		assertThat(q.options().get(q.correctAnswer())).isEqualTo("$2$");
		assertThat(q.options().values()).containsExactlyInAnyOrder("$0$", "$1$", "$2$", "$3$");
		assertThat(q.figure()).isNotNull();
		assertThat(q.figure().path("type").asText()).isEqualTo("function_graph");
		assertThat(q.figure().path("expression").asText()).isEqualTo("x^3 - 3*x");
	}
}
