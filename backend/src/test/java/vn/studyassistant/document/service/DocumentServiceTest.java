package vn.studyassistant.document.service;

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.document.repository.StudyDocumentRepository;
import vn.studyassistant.subject.repository.SubjectRepository;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

	@Mock
	private StudyDocumentRepository documentRepository;

	@Mock
	private SubjectRepository subjectRepository;

	@Mock
	private DocumentExtractionService extractionService;

	@Mock
	private FileStorageService fileStorageService;

	@InjectMocks
	private DocumentService documentService;

	@Test
	void uploadChecksSubjectOwnershipBeforeInspectingOrSavingAFile() {
		UUID userId = UUID.randomUUID();
		UUID anotherUsersSubjectId = UUID.randomUUID();
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(anotherUsersSubjectId, userId))
				.thenReturn(Optional.empty());
		MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", "text".getBytes());

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class,
				() -> documentService.upload(userId, anotherUsersSubjectId, file, null));

		assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
		verify(extractionService, never()).validateAndExtract(file);
		verify(fileStorageService, never()).store(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyString());
	}
}
