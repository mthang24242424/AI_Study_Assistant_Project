package vn.studyassistant.attempt.dto;

import java.util.List;

public record AttemptHistoryPageResponse(List<AttemptHistoryItem> content, int page, int size,
		long totalElements, int totalPages) { }
