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
}
