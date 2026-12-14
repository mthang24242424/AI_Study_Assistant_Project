package vn.studyassistant.quiz.dto;

import java.util.List;

public record QuizPageResponse(
		List<QuizSummaryResponse> content,
		int page,
		int size,
		long totalElements,
		int totalPages) {
}
