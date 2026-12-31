package vn.studyassistant.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.aigeneration.dto.SubjectDetectionResponse;
import vn.studyassistant.aigeneration.service.SubjectDetectionService;
import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.document.repository.StudyDocumentRepository;
import vn.studyassistant.googledrive.dto.GoogleDriveImportRequest;
import vn.studyassistant.googledrive.service.GoogleDriveApiClient;
import vn.studyassistant.googledrive.service.GoogleDriveService;
import vn.studyassistant.subject.entity.Subject;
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

	@Mock
	private PlatformTransactionManager transactionManager;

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
		verify(extractionService, never()).validateAndExtractToTempFile(file);
		verify(fileStorageService, never()).store(any(InputStream.class), anyString());
	}

	@Test
	void extractsAndStoresFileBetweenShortDatabaseTransactions() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID subjectId = UUID.randomUUID();
		byte[] bytes = "Study notes".getBytes(StandardCharsets.UTF_8);
		MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", bytes);
		Subject subject = new Subject(userId, "Môn học", null);
		Path tempFile = Files.createTempFile("doc-svc-test-", ".txt");
		Files.write(tempFile, bytes);

		when(transactionManager.getTransaction(any(TransactionDefinition.class)))
				.thenReturn(mock(TransactionStatus.class));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId))
				.thenReturn(Optional.of(subject));
		when(extractionService.validateAndExtractToTempFile(file)).thenReturn(
				new DocumentExtractionService.TempExtractedDocument(
						"notes.txt", "TXT", "text/plain", bytes.length, "Study notes", tempFile));
		when(fileStorageService.store(any(InputStream.class), org.mockito.ArgumentMatchers.eq("txt")))
				.thenReturn("123e4567-e89b-12d3-a456-426614174000.txt");
		when(documentRepository.saveAndFlush(any(StudyDocument.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));

		var response = documentService.upload(userId, subjectId, file, null);

		assertEquals("LOCAL", response.storageProvider());
		org.mockito.InOrder order = org.mockito.Mockito.inOrder(
				transactionManager, subjectRepository, extractionService, fileStorageService, documentRepository);
		order.verify(transactionManager).getTransaction(any(TransactionDefinition.class));
		order.verify(subjectRepository).findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId);
		order.verify(transactionManager).commit(any(TransactionStatus.class));
		order.verify(extractionService).validateAndExtractToTempFile(file);
		order.verify(fileStorageService).store(any(InputStream.class), org.mockito.ArgumentMatchers.eq("txt"));
		order.verify(transactionManager).getTransaction(any(TransactionDefinition.class));
		order.verify(subjectRepository).findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId);
		order.verify(documentRepository).saveAndFlush(any(StudyDocument.class));
		order.verify(transactionManager).commit(any(TransactionStatus.class));
	}

	@Test
	void uploadsToGoogleDriveWhenRequested() throws Exception {
		GoogleDriveService driveService = mock(GoogleDriveService.class);
		DocumentService serviceWithDrive = new DocumentService(
				documentRepository, subjectRepository, extractionService, fileStorageService, transactionManager,
				driveService, null);

		UUID userId = UUID.randomUUID();
		UUID subjectId = UUID.randomUUID();
		byte[] bytes = "Drive study notes".getBytes(StandardCharsets.UTF_8);
		MockMultipartFile file = new MockMultipartFile("file", "drive.txt", "text/plain", bytes);
		Path tempFile = Files.createTempFile("doc-drive-test-", ".txt");
		Files.write(tempFile, bytes);

		when(transactionManager.getTransaction(any(TransactionDefinition.class)))
				.thenReturn(mock(TransactionStatus.class));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn học", null)));
		when(extractionService.validateAndExtractToTempFile(file)).thenReturn(
				new DocumentExtractionService.TempExtractedDocument(
						"drive.txt", "TXT", "text/plain", bytes.length, "Drive study notes", tempFile));
		when(driveService.uploadFileToDrive(any(), anyString(), anyString(), any(Path.class), anyLong()))
				.thenReturn(new GoogleDriveApiClient.DriveFileMetadata(
						"drive-id-123", "drive.txt", "text/plain", bytes.length, "https://drive.google.com/file/d/drive-id-123/view", false));
		when(documentRepository.saveAndFlush(any(StudyDocument.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));

		var response = serviceWithDrive.upload(userId, subjectId, file, null, "GOOGLE_DRIVE");

		assertEquals("GOOGLE_DRIVE", response.storageProvider());
		assertEquals("drive-id-123", response.driveFileId());
		verify(fileStorageService, never()).store(any(InputStream.class), anyString());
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
		verify(documentRepository, never()).delete(any(StudyDocument.class));
		verify(fileStorageService, never()).delete(anyString());
	}

	@Test
	void deletingOwnedLocalDocumentRemovesItsMetadataAndInternalFile() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID documentId = UUID.randomUUID();
		StudyDocument document = mock(StudyDocument.class);
		when(document.getStorageProvider()).thenReturn("LOCAL");
		when(document.getFilePath()).thenReturn("123e4567-e89b-12d3-a456-426614174000.txt");
		when(documentRepository.findByIdAndUserId(documentId, userId)).thenReturn(Optional.of(document));

		documentService.delete(userId, documentId);

		org.mockito.InOrder order = org.mockito.Mockito.inOrder(documentRepository, fileStorageService);
		order.verify(documentRepository).delete(document);
		order.verify(documentRepository).flush();
		order.verify(fileStorageService).delete("123e4567-e89b-12d3-a456-426614174000.txt");
	}

	@Test
	void deletingGoogleDriveDocumentKeepsDriveFileUntouched() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID documentId = UUID.randomUUID();
		StudyDocument document = mock(StudyDocument.class);
		when(document.getStorageProvider()).thenReturn("GOOGLE_DRIVE");
		when(document.getFilePath()).thenReturn("drive:abc123");
		when(documentRepository.findByIdAndUserId(documentId, userId)).thenReturn(Optional.of(document));

		documentService.delete(userId, documentId);

		verify(documentRepository).delete(document);
		verify(documentRepository).flush();
		verify(fileStorageService, never()).delete(anyString());
	}

	@Test
	void importingSameDriveFileIntoSameSubjectUpdatesExistingDocumentInsteadOfDuplicating() throws Exception {
		GoogleDriveService driveService = mock(GoogleDriveService.class);
		DocumentService serviceWithDrive = new DocumentService(
				documentRepository, subjectRepository, extractionService, fileStorageService, transactionManager,
				driveService, null);

		UUID userId = UUID.randomUUID();
		UUID subjectId = UUID.randomUUID();
		byte[] bytes = "Updated PDF content".getBytes(StandardCharsets.UTF_8);
		Path tempFile = Files.createTempFile("doc-drive-dedup-", ".pdf");
		Files.write(tempFile, bytes);

		StudyDocument existing = new StudyDocument(
				subjectId,
				userId,
				"Old Title",
				"BTVN_SS6.pdf",
				"PDF",
				"drive-export-pdf:drive-dup-1",
				100L,
				"Old content",
				"GOOGLE_DRIVE",
				"drive-dup-1",
				"https://drive.google.com/file/d/drive-dup-1/view");

		when(transactionManager.getTransaction(any(TransactionDefinition.class)))
				.thenReturn(mock(TransactionStatus.class));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId))
				.thenReturn(Optional.of(new Subject(userId, "Môn học", null)));
		when(driveService.getFileMetadata(userId, "drive-dup-1")).thenReturn(
				new GoogleDriveApiClient.DriveFileMetadata(
						"drive-dup-1",
						"BTVN_SS6",
						"application/vnd.google-apps.document",
						0L,
						"https://drive.google.com/file/d/drive-dup-1/view",
						false));
		when(driveService.openExportPdfStream(userId, "drive-dup-1")).thenReturn(
				new GoogleDriveApiClient.DriveDownloadStream(
						new ByteArrayInputStream(bytes), bytes.length, "application/pdf"));
		when(extractionService.validateAndExtractStream(
				any(InputStream.class), anyString(), anyString(), anyLong()))
				.thenReturn(new DocumentExtractionService.TempExtractedDocument(
						"BTVN_SS6.pdf", "PDF", "application/pdf", bytes.length, "Updated PDF content", tempFile));
		when(documentRepository.findFirstBySubjectIdAndUserIdAndDriveFileIdOrderByUpdatedAtDesc(
				subjectId, userId, "drive-dup-1"))
				.thenReturn(Optional.of(existing));
		when(documentRepository.saveAndFlush(any(StudyDocument.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));

		var request = new GoogleDriveImportRequest(List.of(
				new GoogleDriveImportRequest.ImportItem("drive-dup-1", "New Title")));
		var results = serviceWithDrive.importFromGoogleDrive(userId, subjectId, request);

		assertEquals(1, results.size());
		assertEquals("New Title", existing.getTitle());
		assertEquals("BTVN_SS6.pdf", existing.getFileName());
		assertEquals(bytes.length, existing.getFileSize());
		assertEquals("Updated PDF content", existing.getExtractedContent());
		verify(documentRepository).saveAndFlush(existing);
	}

	@Test
	void importFromGoogleDriveAutoSubjectCreatesDetectedSubjectWhenNoMatch() throws Exception {
		GoogleDriveService driveService = mock(GoogleDriveService.class);
		SubjectDetectionService detectionService = mock(SubjectDetectionService.class);
		DocumentService serviceWithAuto = new DocumentService(
				documentRepository, subjectRepository, extractionService, fileStorageService, transactionManager,
				driveService, null, detectionService);

		UUID userId = UUID.randomUUID();
		UUID detectedSubjectId = UUID.randomUUID();
		byte[] bytes = "Kỹ năng giao tiếp trong làm việc nhóm".getBytes(StandardCharsets.UTF_8);
		Path tempFile = Files.createTempFile("doc-drive-auto-", ".pdf");
		Files.write(tempFile, bytes);

		Subject createdSubject = mock(Subject.class);
		when(createdSubject.getId()).thenReturn(detectedSubjectId);

		when(transactionManager.getTransaction(any(TransactionDefinition.class)))
				.thenReturn(mock(TransactionStatus.class));
		when(driveService.getFileMetadata(userId, "drive-auto-1")).thenReturn(
				new GoogleDriveApiClient.DriveFileMetadata(
						"drive-auto-1",
						"BTVN_SS6",
						"application/vnd.google-apps.document",
						0L,
						"https://drive.google.com/file/d/drive-auto-1/view",
						false));
		when(driveService.openExportPdfStream(userId, "drive-auto-1")).thenReturn(
				new GoogleDriveApiClient.DriveDownloadStream(
						new ByteArrayInputStream(bytes), bytes.length, "application/pdf"));
		when(extractionService.validateAndExtractStream(
				any(InputStream.class), anyString(), anyString(), anyLong()))
				.thenReturn(new DocumentExtractionService.TempExtractedDocument(
						"BTVN_SS6.pdf", "PDF", "application/pdf", bytes.length, "Kỹ năng giao tiếp trong làm việc nhóm", tempFile));
		when(detectionService.detectFromExtracted(
				userId, "BTVN_SS6.pdf", "PDF", "Kỹ năng giao tiếp trong làm việc nhóm", tempFile))
				.thenReturn(new SubjectDetectionResponse(
						null, "Kỹ năng giao tiếp", "Kỹ năng mềm", "HIGH", "AI", "Nội dung về giao tiếp nhóm"));
		when(subjectRepository.findFirstByUserIdAndNameIgnoreCaseAndDeletedAtIsNull(userId, "Kỹ năng giao tiếp"))
				.thenReturn(Optional.empty());
		when(subjectRepository.saveAndFlush(any(Subject.class))).thenReturn(createdSubject);
		when(documentRepository.findFirstBySubjectIdAndUserIdAndDriveFileIdOrderByUpdatedAtDesc(
				detectedSubjectId, userId, "drive-auto-1"))
				.thenReturn(Optional.empty());
		when(documentRepository.saveAndFlush(any(StudyDocument.class)))
				.thenAnswer(invocation -> invocation.getArgument(0));

		var request = new GoogleDriveImportRequest(List.of(
				new GoogleDriveImportRequest.ImportItem("drive-auto-1", "BTVN_SS6")));
		var results = serviceWithAuto.importFromGoogleDriveAutoSubject(userId, request);

		assertEquals(1, results.size());
		assertEquals(detectedSubjectId, results.get(0).subjectId());
		verify(detectionService).detectFromExtracted(
				userId, "BTVN_SS6.pdf", "PDF", "Kỹ năng giao tiếp trong làm việc nhóm", tempFile);
		verify(subjectRepository).saveAndFlush(any(Subject.class));
	}

	@Test
	void updateSubjectMovesOwnedDocumentToAnotherOwnedActiveSubject() {
		UUID userId = UUID.randomUUID();
		UUID documentId = UUID.randomUUID();
		UUID oldSubjectId = UUID.randomUUID();
		UUID newSubjectId = UUID.randomUUID();

		StudyDocument doc = new StudyDocument(
				oldSubjectId, userId, "BTVN_SS6", "BTVN_SS6.pdf", "PDF",
				"drive-export-pdf:abc", 2048L, "Nội dung", "GOOGLE_DRIVE", "abc", null);
		when(documentRepository.findByIdAndUserId(documentId, userId)).thenReturn(Optional.of(doc));
		when(subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(newSubjectId, userId))
				.thenReturn(Optional.of(new Subject(userId, "Kỹ năng giao tiếp", null)));
		when(documentRepository.saveAndFlush(doc)).thenReturn(doc);

		var response = documentService.updateSubject(userId, documentId, newSubjectId);

		assertEquals(newSubjectId, doc.getSubjectId());
		assertEquals(newSubjectId, response.subjectId());
		verify(documentRepository).saveAndFlush(doc);
	}
}
