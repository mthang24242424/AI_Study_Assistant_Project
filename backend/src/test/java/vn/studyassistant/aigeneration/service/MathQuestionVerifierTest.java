package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.dto.GeneratedQuestion;

class MathQuestionVerifierTest {
	private final ObjectMapper objectMapper = new ObjectMapper();

	@Test
	void skipsCodeExecutionForPureTheoryQuestions() {
		GeminiClient client = mock(GeminiClient.class);
		when(client.isConfigured()).thenReturn(true);
		MathQuestionVerifier verifier = new MathQuestionVerifier(client, objectMapper, true);

		GeneratedQuestion theory = new GeneratedQuestion(
				"Kỹ năng lắng nghe có vai trò gì trong làm việc nhóm?",
				Map.of("A", "Tạo sự tôn trọng", "B", "Gây mâu thuẫn", "C", "Giảm hiệu quả", "D", "Tăng áp lực"),
				"A",
				"Giúp các thành viên hiểu nhau hơn.",
				null);

		var result = verifier.verifyAndFilter(List.of(theory));
		assertThat(result).hasSize(1);
		verify(client, never()).generateWithCodeExecution(anyString(), anyString());
	}

	@Test
	void filtersOutInvalidMathQuestionReportedByVerifier() {
		GeminiClient client = mock(GeminiClient.class);
		when(client.isConfigured()).thenReturn(true);
		when(client.generateWithCodeExecution(anyString(), anyString())).thenReturn("""
				Đã chạy Python kiểm tra cả 2 câu:
				{"results":[{"index":0,"status":"VALID"},{"index":1,"status":"INVALID","reason":"Đáp án đúng phải là 5"}]}
				""");
		MathQuestionVerifier verifier = new MathQuestionVerifier(client, objectMapper, true);

		GeneratedQuestion validMath = new GeneratedQuestion(
				"Tính $\\int_0^1 2x\\,dx$",
				Map.of("A", "$1$", "B", "$2$", "C", "$3$", "D", "$4$"),
				"A",
				"Nguyên hàm là $x^2$, thế cận ra $1$.",
				null);
		GeneratedQuestion wrongMath = new GeneratedQuestion(
				"Tìm $a+b+c$ biết $a=1, b=5, c=-1$",
				Map.of("A", "$2$", "B", "$3$", "C", "$4$", "D", "$6$"),
				"A",
				"Tính ra $2$.",
				null);

		var result = verifier.verifyAndFilter(List.of(validMath, wrongMath));
		assertThat(result).containsExactly(validMath);
	}

	@Test
	void failsOpenWhenCodeExecutionErrors() {
		GeminiClient client = mock(GeminiClient.class);
		when(client.isConfigured()).thenReturn(true);
		when(client.generateWithCodeExecution(anyString(), anyString()))
				.thenThrow(new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Overloaded"));
		MathQuestionVerifier verifier = new MathQuestionVerifier(client, objectMapper, true);

		GeneratedQuestion math = new GeneratedQuestion(
				"Tính $\\int_0^1 2x\\,dx$",
				Map.of("A", "$1$", "B", "$2$", "C", "$3$", "D", "$4$"),
				"A",
				"Ra $1$.",
				null);

		var result = verifier.verifyAndFilter(List.of(math));
		assertThat(result).containsExactly(math);
	}

	@Test
	void splitsSevenMathQuestionsIntoChunksOfThree() {
		GeminiClient client = mock(GeminiClient.class);
		when(client.isConfigured()).thenReturn(true);
		when(client.generateWithCodeExecution(anyString(), anyString()))
				.thenReturn("{\"results\":[]}");
		MathQuestionVerifier verifier = new MathQuestionVerifier(client, objectMapper, true);

		List<GeneratedQuestion> questions = new java.util.ArrayList<>();
		for (int i = 0; i < 7; i++) {
			questions.add(new GeneratedQuestion(
					"Tính $\\int_0^" + (i + 1) + " 2x\\,dx$",
					Map.of("A", "$1$", "B", "$2$", "C", "$3$", "D", "$4$"),
					"A",
					"Lời giải " + i,
					null));
		}

		var result = verifier.verifyAndFilter(questions);
		assertThat(result).hasSize(7);
		verify(client, times(3)).generateWithCodeExecution(anyString(), anyString());
	}

	@Test
	void autoFixesMisKeyedQuestionInPlaceWhenVerifierReturnsFixedStatus() {
		GeminiClient client = mock(GeminiClient.class);
		when(client.isConfigured()).thenReturn(true);
		when(client.generateWithCodeExecution(anyString(), anyString())).thenReturn("""
				{"results":[{"index":0,"status":"FIXED","correct_answer":"C","reason":"Đáp án đúng là 5"}]}
				""");
		MathQuestionVerifier verifier = new MathQuestionVerifier(client, objectMapper, true);

		GeneratedQuestion misKeyed = new GeneratedQuestion(
				"Tính $a+b+c$ biết $a=1, b=5, c=-1$",
				Map.of("A", "$2$", "B", "$3$", "C", "$5$", "D", "$6$"),
				"A",
				"a+b+c = 5.",
				null);

		var result = verifier.verifyAndFilter(List.of(misKeyed));
		assertThat(result).hasSize(1);
		assertThat(result.getFirst().correctAnswer()).isEqualTo("C");
	}
}
