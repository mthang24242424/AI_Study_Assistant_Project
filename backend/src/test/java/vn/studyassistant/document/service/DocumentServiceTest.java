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
import vn.studyassistant.document.entity.StudyDocument;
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

	@Test
	void oneUserCannotDeleteAnotherUsersDocument() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID anotherUsersDocumentId = UUID.randomUUID();
		when(documentRepository.findByIdAndUserId(anotherUsersDocumentId, userId)).thenReturn(Optional.empty());

		ResponseStatusException exception = assertThrows(
				ResponseStatusException.class,
				() -> documentService.delete(userId, anotherUsersDocumentId));

		assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
		verify(documentRepository, never()).delete(org.mockito.ArgumentMatchers.any(StudyDocument.class));
		verify(fileStorageService, never()).delete(org.mockito.ArgumentMatchers.anyString());
	}

	@Test
	void deletingOwnedDocumentRemovesItsMetadataAndInternalFile() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID documentId = UUID.randomUUID();
		StudyDocument document = org.mockito.Mockito.mock(StudyDocument.class);
		when(document.getFilePath()).thenReturn("123e4567-e89b-12d3-a456-426614174000.txt");
		when(documentRepository.findByIdAndUserId(documentId, userId)).thenReturn(Optional.of(document));

		documentService.delete(userId, documentId);

		org.mockito.InOrder order = org.mockito.Mockito.inOrder(documentRepository, fileStorageService);
		order.verify(documentRepository).delete(document);
		order.verify(documentRepository).flush();
		order.verify(fileStorageService).delete("123e4567-e89b-12d3-a456-426614174000.txt");
	}
}
