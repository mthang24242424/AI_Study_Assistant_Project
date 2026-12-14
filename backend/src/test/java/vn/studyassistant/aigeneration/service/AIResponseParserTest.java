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
}
