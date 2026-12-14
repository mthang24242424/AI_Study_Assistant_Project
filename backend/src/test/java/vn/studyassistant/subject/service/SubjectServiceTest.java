package vn.studyassistant.subject.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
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

@ExtendWith(MockitoExtension.class)
class SubjectServiceTest {

	@Mock
	private SubjectRepository subjectRepository;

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
	}

	@Test
	void deletingOwnedSubjectSoftDeletesOnlyActiveQuizzesAndSubject() {
		UUID userId = UUID.randomUUID();
		UUID subjectId = UUID.randomUUID();
		Subject subject = org.mockito.Mockito.mock(Subject.class);
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId))
				.thenReturn(Optional.of(subject));

		subjectService.delete(userId, subjectId);

		verify(subjectRepository).softDeleteActiveQuizzes(org.mockito.ArgumentMatchers.eq(subjectId), org.mockito.ArgumentMatchers.any());
		verify(subject).softDelete(org.mockito.ArgumentMatchers.any());
		verify(subjectRepository).flush();
	}
}
