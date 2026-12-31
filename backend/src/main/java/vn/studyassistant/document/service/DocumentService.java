package vn.studyassistant.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.aigeneration.dto.SubjectDetectionResponse;
import vn.studyassistant.aigeneration.service.SubjectDetectionService;
import vn.studyassistant.document.dto.DocumentResponse;
import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.document.repository.StudyDocumentRepository;
import vn.studyassistant.googledrive.dto.GoogleDriveImportRequest;
import vn.studyassistant.googledrive.service.GoogleDriveApiClient;
import vn.studyassistant.googledrive.service.GoogleDriveService;
import vn.studyassistant.subject.entity.Subject;
import vn.studyassistant.subject.repository.SubjectRepository;

@Service
public class DocumentService {

	private static final Logger logger = LoggerFactory.getLogger(DocumentService.class);

	private final StudyDocumentRepository documentRepository;
	private final SubjectRepository subjectRepository;
	private final DocumentExtractionService extractionService;
	private final FileStorageService fileStorageService;
	private final TransactionTemplate transactionTemplate;
	private final GoogleDriveService googleDriveService;
	private final DocumentContentResolver contentResolver;
	private final SubjectDetectionService subjectDetectionService;

	public DocumentService(
			StudyDocumentRepository documentRepository,
			SubjectRepository subjectRepository,
			DocumentExtractionService extractionService,
			FileStorageService fileStorageService,
			PlatformTransactionManager transactionManager) {
		this(documentRepository, subjectRepository, extractionService, fileStorageService, transactionManager, null, null, null);
	}

	public DocumentService(
			StudyDocumentRepository documentRepository,
			SubjectRepository subjectRepository,
			DocumentExtractionService extractionService,
			FileStorageService fileStorageService,
			PlatformTransactionManager transactionManager,
			GoogleDriveService googleDriveService,
			DocumentContentResolver contentResolver) {
		this(documentRepository, subjectRepository, extractionService, fileStorageService, transactionManager,
				googleDriveService, contentResolver, null);
	}

	@Autowired
	public DocumentService(
			StudyDocumentRepository documentRepository,
			SubjectRepository subjectRepository,
			DocumentExtractionService extractionService,
			FileStorageService fileStorageService,
			PlatformTransactionManager transactionManager,
			@Autowired(required = false) GoogleDriveService googleDriveService,
			@Autowired(required = false) DocumentContentResolver contentResolver,
			@Autowired(required = false) SubjectDetectionService subjectDetectionService) {
		this.documentRepository = documentRepository;
		this.subjectRepository = subjectRepository;
		this.extractionService = extractionService;
		this.fileStorageService = fileStorageService;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
		this.googleDriveService = googleDriveService;
		this.contentResolver = contentResolver;
		this.subjectDetectionService = subjectDetectionService;
	}

	@Transactional(readOnly = true)
	public List<DocumentResponse> list(UUID userId, UUID subjectId) {
		findOwnedActiveSubject(userId, subjectId);
		return documentRepository.findAllBySubjectIdAndUserIdOrderByCreatedAtDesc(subjectId, userId).stream()
				.map(this::toResponse)
				.toList();
	}

	public DocumentResponse upload(UUID userId, UUID subjectId, MultipartFile file, String requestedTitle) {
		return upload(userId, subjectId, file, requestedTitle, "LOCAL");
	}

	public DocumentResponse upload(
			UUID userId,
			UUID subjectId,
			MultipartFile file,
			String requestedTitle,
			String storageMode) {
		String provider = normalizeStorageProvider(storageMode);
		transactionTemplate.executeWithoutResult(status -> findOwnedActiveSubject(userId, subjectId));

		try (DocumentExtractionService.TempExtractedDocument extracted = extractionService.validateAndExtractToTempFile(file)) {
			String title = normalizeTitle(requestedTitle, extracted.originalFileName());
			if ("GOOGLE_DRIVE".equals(provider)) {
				return uploadToGoogleDrive(userId, subjectId, title, extracted);
			}
			return uploadToLocal(userId, subjectId, title, extracted);
		} catch (IOException exception) {
			throw new IllegalStateException("Không thể đọc tệp tạm để lưu trữ", exception);
		}
	}

	private DocumentResponse uploadToLocal(
			UUID userId,
			UUID subjectId,
			String title,
			DocumentExtractionService.TempExtractedDocument extracted) throws IOException {
		String internalName;
		try (InputStream stream = Files.newInputStream(extracted.tempPath())) {
			internalName = fileStorageService.store(stream, extracted.fileType().toLowerCase(Locale.ROOT));
		}
		try {
			return transactionTemplate.execute(status -> {
				findOwnedActiveSubject(userId, subjectId);
				StudyDocument document = new StudyDocument(
						subjectId,
						userId,
						title,
						extracted.originalFileName(),
						extracted.fileType(),
						internalName,
						extracted.fileSize(),
						extracted.text(),
						"LOCAL",
						null,
						null);
				return toResponse(documentRepository.saveAndFlush(document));
			});
		} catch (RuntimeException exception) {
			try {
				fileStorageService.delete(internalName);
			} catch (IOException | RuntimeException cleanupException) {
				exception.addSuppressed(cleanupException);
				logger.error("Failed to remove orphaned upload {} after metadata save failed", internalName, cleanupException);
			}
			throw exception;
		}
	}

	private DocumentResponse uploadToGoogleDrive(
			UUID userId,
			UUID subjectId,
			String title,
			DocumentExtractionService.TempExtractedDocument extracted) {
		if (googleDriveService == null) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Tích hợp Google Drive chưa khả dụng.");
		}
		GoogleDriveApiClient.DriveFileMetadata driveFile = googleDriveService.uploadFileToDrive(
				userId,
				extracted.originalFileName(),
				extracted.mimeType(),
				extracted.tempPath(),
				extracted.fileSize());
		try {
			return transactionTemplate.execute(status -> {
				findOwnedActiveSubject(userId, subjectId);
				StudyDocument document = new StudyDocument(
						subjectId,
						userId,
						title,
						extracted.originalFileName(),
						extracted.fileType(),
						"drive:" + driveFile.id(),
						extracted.fileSize(),
						extracted.text(),
						"GOOGLE_DRIVE",
						driveFile.id(),
						driveFile.webViewLink());
				return toResponse(documentRepository.saveAndFlush(document));
			});
		} catch (RuntimeException exception) {
			logger.error("Metadata save failed after uploading {} to Google Drive (file left intact on Drive)",
					driveFile.id(), exception);
			throw exception;
		}
	}

	public List<DocumentResponse> importFromGoogleDrive(
			UUID userId,
			UUID subjectId,
			GoogleDriveImportRequest request) {
		validateDriveImportRequest(request);
		transactionTemplate.executeWithoutResult(status -> findOwnedActiveSubject(userId, subjectId));

		List<DocumentResponse> imported = new ArrayList<>();
		for (GoogleDriveImportRequest.ImportItem item : request.items()) {
			imported.add(importSingleDriveFile(userId, subjectId, item));
		}
		return imported;
	}

	public List<DocumentResponse> importFromGoogleDriveAutoSubject(
			UUID userId,
			GoogleDriveImportRequest request) {
		validateDriveImportRequest(request);

		List<DocumentResponse> imported = new ArrayList<>();
		for (GoogleDriveImportRequest.ImportItem item : request.items()) {
			imported.add(importSingleDriveFile(userId, null, item));
		}
		return imported;
	}

	private void validateDriveImportRequest(GoogleDriveImportRequest request) {
		if (googleDriveService == null) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Tích hợp Google Drive chưa khả dụng.");
		}
		if (request == null || request.items() == null || request.items().isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Vui lòng chọn ít nhất một tệp từ Google Drive.");
		}
		if (request.items().size() > DocumentExtractionService.MAX_FILES_PER_BATCH) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Chỉ có thể nhập tối đa " + DocumentExtractionService.MAX_FILES_PER_BATCH + " tệp mỗi lần.");
		}
	}

	private DocumentResponse importSingleDriveFile(
			UUID userId,
			UUID explicitSubjectId,
			GoogleDriveImportRequest.ImportItem item) {
		GoogleDriveApiClient.DriveFileMetadata meta = googleDriveService.getFileMetadata(userId, item.driveFileId());
		if (meta.trashed()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"Tệp \"" + meta.name() + "\" đang nằm trong thùng rác Google Drive.");
		}
		boolean isWorkspaceExport = GoogleDriveApiClient.isExportableWorkspaceMime(meta.mimeType());
		String fileType = isWorkspaceExport
				? "PDF"
				: DocumentExtractionService.fileTypeFromMime(meta.mimeType());
		if (fileType == null) {
			throw new DocumentUploadException(
					HttpStatus.UNSUPPORTED_MEDIA_TYPE,
					"UNSUPPORTED_FILE_TYPE",
					"Tệp \"" + meta.name() + "\" không đúng định dạng. Chỉ hỗ trợ PDF, TXT, ảnh (PNG/JPG/WEBP), Google Docs và Google Slides.");
		}
		if (!isWorkspaceExport && meta.size() > DocumentExtractionService.MAX_FILE_SIZE) {
			throw new DocumentUploadException(
					HttpStatus.CONTENT_TOO_LARGE,
					"FILE_TOO_LARGE",
					"Tệp \"" + meta.name() + "\" vượt quá giới hạn 50 MB.");
		}

		String safeDisplayName = ensureFileExtension(meta.name(), fileType);
		String effectiveMime = isWorkspaceExport ? "application/pdf" : meta.mimeType();
		String internalPath = (isWorkspaceExport ? "drive-export-pdf:" : "drive:") + meta.id();
		try (GoogleDriveApiClient.DriveDownloadStream download = isWorkspaceExport
				? googleDriveService.openExportPdfStream(userId, meta.id())
				: googleDriveService.openFileStream(userId, meta.id());
				DocumentExtractionService.TempExtractedDocument extracted = extractionService.validateAndExtractStream(
						download.stream(),
						safeDisplayName,
						effectiveMime,
						isWorkspaceExport ? -1L : (meta.size() > 0 ? meta.size() : download.contentLength()))) {
			String title = normalizeTitle(item.title(), extracted.originalFileName());
			SubjectDetectionResponse detection = explicitSubjectId == null && subjectDetectionService != null
					? subjectDetectionService.detectFromExtracted(
							userId,
							extracted.originalFileName(),
							extracted.fileType(),
							extracted.text(),
							extracted.tempPath())
					: null;
			return transactionTemplate.execute(status -> {
				UUID resolvedSubjectId = explicitSubjectId != null
						? resolveExplicitSubject(userId, explicitSubjectId)
						: resolveAutoDetectedSubject(userId, detection);
				Optional<StudyDocument> existingOpt = documentRepository
						.findFirstBySubjectIdAndUserIdAndDriveFileIdOrderByUpdatedAtDesc(
								resolvedSubjectId, userId, meta.id());
				if (existingOpt.isPresent()) {
					StudyDocument existing = existingOpt.get();
					existing.refreshFromGoogleDrive(
							title,
							extracted.originalFileName(),
							extracted.fileType(),
							internalPath,
							extracted.fileSize(),
							extracted.text(),
							meta.webViewLink());
					return toResponse(documentRepository.saveAndFlush(existing));
				}
				StudyDocument document = new StudyDocument(
						resolvedSubjectId,
						userId,
						title,
						extracted.originalFileName(),
						extracted.fileType(),
						internalPath,
						extracted.fileSize(),
						extracted.text(),
						"GOOGLE_DRIVE",
						meta.id(),
						meta.webViewLink());
				return toResponse(documentRepository.saveAndFlush(document));
			});
		} catch (IOException exception) {
			throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
					"Không thể đọc tệp \"" + meta.name() + "\" từ Google Drive.");
		}
	}

	private UUID resolveExplicitSubject(UUID userId, UUID subjectId) {
		findOwnedActiveSubject(userId, subjectId);
		return subjectId;
	}

	private UUID resolveAutoDetectedSubject(UUID userId, SubjectDetectionResponse detection) {
		if (detection != null && detection.matchedSubjectId() != null
				&& subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(detection.matchedSubjectId(), userId).isPresent()) {
			return detection.matchedSubjectId();
		}
		String rawName = detection != null && detection.suggestedSubjectName() != null
				? detection.suggestedSubjectName().strip()
				: "";
		String suggestedName = rawName.isBlank()
				? "Tài liệu Google Drive"
				: (rawName.length() > 100 ? rawName.substring(0, 100) : rawName);
		Optional<Subject> existingByName = subjectRepository
				.findFirstByUserIdAndNameIgnoreCaseAndDeletedAtIsNull(userId, suggestedName);
		if (existingByName.isPresent()) {
			return existingByName.get().getId();
		}
		String description = detection != null && detection.field() != null && !detection.field().isBlank()
				? "Lĩnh vực: " + detection.field().strip()
				: null;
		Subject created = subjectRepository.saveAndFlush(new Subject(userId, suggestedName, description));
		return created.getId();
	}

	@Transactional
	public DocumentResponse updateSubject(UUID userId, UUID documentId, UUID targetSubjectId) {
		StudyDocument document = findOwnedDocument(userId, documentId);
		findOwnedActiveSubject(userId, targetSubjectId);
		document.moveToSubject(targetSubjectId);
		return toResponse(documentRepository.saveAndFlush(document));
	}

	@Transactional(readOnly = true)
	public DocumentResponse get(UUID userId, UUID documentId) {
		StudyDocument document = findOwnedDocument(userId, documentId);
		findOwnedActiveSubject(userId, document.getSubjectId());
		return toResponse(document);
	}

	@Transactional(readOnly = true)
	public String getContent(UUID userId, UUID documentId) {
		StudyDocument document = findOwnedDocument(userId, documentId);
		findOwnedActiveSubject(userId, document.getSubjectId());
		return document.getExtractedContent();
	}

	@Transactional(readOnly = true)
	public OpenedDocumentStream openFileStream(UUID userId, UUID documentId) {
		StudyDocument document = findOwnedDocument(userId, documentId);
		findOwnedActiveSubject(userId, document.getSubjectId());
		if (contentResolver != null) {
			DocumentContentResolver.OpenedContent opened = contentResolver.open(userId, document);
			return new OpenedDocumentStream(
					opened.fileName(), document.getFileType(), opened.mimeType(), opened.contentLength(), opened.stream());
		}
		try {
			long length = fileStorageService.size(document.getFilePath());
			InputStream stream = fileStorageService.openStream(document.getFilePath());
			return new OpenedDocumentStream(
					document.getFileName(),
					document.getFileType(),
					DocumentExtractionService.mimeTypeFor(document.getFileType()),
					length,
					stream);
		} catch (IOException exception) {
			logger.error("Unable to read stored document {}", documentId, exception);
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp gốc trên máy chủ");
		}
	}

	@Transactional(readOnly = true)
	public StoredDocumentFile getFile(UUID userId, UUID documentId) {
		StudyDocument document = findOwnedDocument(userId, documentId);
		findOwnedActiveSubject(userId, document.getSubjectId());
		try {
			byte[] bytes = fileStorageService.read(document.getFilePath());
			return new StoredDocumentFile(document.getFileName(), document.getFileType(), bytes);
		} catch (IOException exception) {
			logger.error("Unable to read stored document {}", documentId, exception);
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp gốc trên máy chủ");
		}
	}

	public record StoredDocumentFile(String fileName, String fileType, byte[] bytes) {
	}

	public record OpenedDocumentStream(
			String fileName,
			String fileType,
			String mimeType,
			long contentLength,
			InputStream stream) {
	}

	@Transactional
	public void delete(UUID userId, UUID documentId) {
		StudyDocument document = findOwnedDocument(userId, documentId);
		boolean isDrive = "GOOGLE_DRIVE".equalsIgnoreCase(document.getStorageProvider());
		String internalPath = document.getFilePath();
		// Flush the metadata removal before touching disk; a disk failure rolls the transaction back.
		documentRepository.delete(document);
		documentRepository.flush();
		if (!isDrive) {
			try {
				fileStorageService.delete(internalPath);
			} catch (IOException | RuntimeException exception) {
				logger.error("Unable to delete stored document {}", documentId, exception);
				throw new IllegalStateException("Không thể xóa tệp vật lý; metadata được giữ lại để thử dọn sau", exception);
			}
		}
	}

	private Subject findOwnedActiveSubject(UUID userId, UUID subjectId) {
		return subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId)
				.orElseThrow(DocumentService::notFound);
	}

	private StudyDocument findOwnedDocument(UUID userId, UUID documentId) {
		return documentRepository.findByIdAndUserId(documentId, userId)
				.orElseThrow(DocumentService::notFound);
	}

	private DocumentResponse toResponse(StudyDocument document) {
		return new DocumentResponse(
				document.getId(),
				document.getSubjectId(),
				document.getTitle(),
				document.getFileName(),
				document.getFileType(),
				document.getFileSize(),
				document.getStorageProvider(),
				document.getDriveFileId(),
				document.getDriveWebViewLink(),
				document.getCreatedAt(),
				document.getUpdatedAt());
	}

	private String normalizeStorageProvider(String storageMode) {
		if (storageMode == null || storageMode.isBlank()) {
			return "LOCAL";
		}
		String upper = storageMode.trim().toUpperCase(Locale.ROOT);
		if ("LOCAL".equals(upper) || "GOOGLE_DRIVE".equals(upper)) {
			return upper;
		}
		throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nơi lưu trữ không hợp lệ (LOCAL hoặc GOOGLE_DRIVE).");
	}

	private String ensureFileExtension(String rawName, String fileType) {
		String base = (rawName == null || rawName.isBlank()) ? "tai-lieu" : rawName.trim();
		String lower = base.toLowerCase(Locale.ROOT);
		String expectedExt = "." + fileType.toLowerCase(Locale.ROOT);
		if (lower.endsWith(expectedExt) || ("JPG".equals(fileType) && lower.endsWith(".jpeg"))) {
			return base;
		}
		return base + expectedExt;
	}

	private String normalizeTitle(String requestedTitle, String originalFileName) {
		String title = requestedTitle == null || requestedTitle.isBlank()
				? withoutExtension(originalFileName)
				: requestedTitle.trim();
		if (title.isBlank() || title.length() > 200) {
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Tên tài liệu phải có từ 1 đến 200 ký tự.");
		}
		return title;
	}

	private String withoutExtension(String fileName) {
		int dot = fileName.lastIndexOf('.');
		return dot > 0 ? fileName.substring(0, dot).trim() : fileName.trim();
	}

	private static ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài liệu hoặc môn học");
	}
}
