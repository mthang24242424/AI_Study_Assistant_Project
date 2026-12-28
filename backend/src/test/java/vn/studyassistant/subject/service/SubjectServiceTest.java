package vn.studyassistant.subject.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.subject.entity.Subject;
import vn.studyassistant.subject.repository.SubjectRepository;
import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.document.repository.StudyDocumentRepository;
import vn.studyassistant.document.service.FileStorageService;

@ExtendWith(MockitoExtension.class)
class SubjectServiceTest {

	@Mock
	private SubjectRepository subjectRepository;

	@Mock
	private StudyDocumentRepository documentRepository;

	@Mock
	private FileStorageService fileStorageService;

	@InjectMocks
	private SubjectService subjectService;

	@Test
	void anotherUsersSubjectIsNotFoundAndNeverMutated() {
		UUID currentUserId = UUID.randomUUID();
		UUID otherUsersSubjectId = UUID.randomUUID();
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(otherUsersSubjectId, currentUserId))
				.thenReturn(Optional.empty());

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class,
				() -> subjectService.delete(currentUserId, otherUsersSubjectId));

		assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
		verify(subjectRepository, never()).softDeleteActiveQuizzes(otherUsersSubjectId, null);
		verify(documentRepository, never()).findAllBySubjectIdAndUserId(otherUsersSubjectId, currentUserId);
	}

	@Test
	void deletingOwnedSubjectSoftDeletesOnlyActiveQuizzesAndSubject() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID subjectId = UUID.randomUUID();
		Subject subject = org.mockito.Mockito.mock(Subject.class);
		StudyDocument document = org.mockito.Mockito.mock(StudyDocument.class);
		when(document.getFilePath()).thenReturn("123e4567-e89b-12d3-a456-426614174000.txt");
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId))
				.thenReturn(Optional.of(subject));
		when(documentRepository.findAllBySubjectIdAndUserId(subjectId, userId)).thenReturn(List.of(document));

		subjectService.delete(userId, subjectId);

		verify(documentRepository).deleteAll(List.of(document));
		verify(documentRepository).flush();
		verify(fileStorageService).delete("123e4567-e89b-12d3-a456-426614174000.txt");
		verify(subjectRepository).softDeleteActiveQuizzes(org.mockito.ArgumentMatchers.eq(subjectId), org.mockito.ArgumentMatchers.any());
		verify(subject).softDelete(org.mockito.ArgumentMatchers.any());
		verify(subjectRepository).flush();
	}
}
