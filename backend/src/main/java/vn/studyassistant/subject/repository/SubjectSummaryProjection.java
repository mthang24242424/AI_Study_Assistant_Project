package vn.studyassistant.subject.repository;

import java.time.Instant;
import java.util.UUID;

public interface SubjectSummaryProjection {
	UUID getId();
	String getName();
	String getDescription();
	Long getDocumentCount();
	Long getQuizCount();
	Instant getCreatedAt();
	Instant getUpdatedAt();
}
