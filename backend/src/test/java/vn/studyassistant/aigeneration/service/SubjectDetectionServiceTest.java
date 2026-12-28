package vn.studyassistant.aigeneration.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.document.service.DocumentExtractionService;
import vn.studyassistant.subject.repository.SubjectRepository;

class SubjectDetectionServiceTest {

	@Test
	void usesDedicatedCooldownAndFallsBackToKeywordsWithoutBlockingQuizGeneration() {
		DocumentExtractionService extractionService = mock(DocumentExtractionService.class);
		SubjectRepository subjectRepository = mock(SubjectRepository.class);
		GeminiClient geminiClient = mock(GeminiClient.class);
		UUID userId = UUID.randomUUID();
		when(subjectRepository.findActiveSubjectsWithCounts(userId, null)).thenReturn(List.of());
		when(geminiClient.isConfigured()).thenReturn(true);
		when(geminiClient.generate(any())).thenReturn("""
				{"matched_subject_id":null,"suggested_subject_name":"Cơ sở dữ liệu","field":"Công nghệ thông tin","confidence":"HIGH","reason":"Nội dung nói về SQL và chuẩn hóa."}
				""");
		Clock fixedClock = Clock.fixed(Instant.parse("2026-12-25T04:00:00Z"), ZoneOffset.UTC);
		SubjectDetectionService service = new SubjectDetectionService(
				extractionService, subjectRepository, geminiClient, new ObjectMapper(), fixedClock);

		var first = service.detect(userId, null, "SQL, khóa chính, khóa ngoại, chuẩn hóa 3NF và transaction ACID.", "db.txt");
		var second = service.detect(userId, null, "SQL, khóa chính, khóa ngoại, chuẩn hóa 3NF và transaction ACID.", "db.txt");

		assertThat(first.source()).isEqualTo("AI");
		assertThat(first.suggestedSubjectName()).isEqualTo("Cơ sở dữ liệu");
		assertThat(second.source()).isEqualTo("KEYWORD");
		assertThat(second.suggestedSubjectName()).isEqualTo("Cơ sở dữ liệu");
		verify(geminiClient, times(1)).generate(any());
	}

	@Test
	void fallsBackToKeywordsWhenGeminiFails() {
		DocumentExtractionService extractionService = mock(DocumentExtractionService.class);
		SubjectRepository subjectRepository = mock(SubjectRepository.class);
		GeminiClient geminiClient = mock(GeminiClient.class);
		UUID userId = UUID.randomUUID();
		when(subjectRepository.findActiveSubjectsWithCounts(userId, null)).thenReturn(List.of());
		when(geminiClient.isConfigured()).thenReturn(true);
		when(geminiClient.generate(any())).thenThrow(new GeminiException(HttpStatus.SERVICE_UNAVAILABLE, "Busy"));
		SubjectDetectionService service = new SubjectDetectionService(
				extractionService, subjectRepository, geminiClient, new ObjectMapper(),
				Clock.fixed(Instant.parse("2026-12-25T04:00:00Z"), ZoneOffset.UTC));

		var result = service.detect(userId, null, "Mô hình OSI, giao thức TCP/IP, UDP và DNS.", "network.txt");

		assertThat(result.source()).isEqualTo("KEYWORD");
		assertThat(result.suggestedSubjectName()).isEqualTo("Mạng máy tính");
	}
}
