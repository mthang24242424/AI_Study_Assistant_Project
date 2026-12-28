package vn.studyassistant.document.service;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;

import vn.studyassistant.document.dto.DocumentResponse;
import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.document.repository.StudyDocumentRepository;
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

	public DocumentService(
			StudyDocumentRepository documentRepository,
			SubjectRepository subjectRepository,
			DocumentExtractionService extractionService,
			FileStorageService fileStorageService,
			PlatformTransactionManager transactionManager) {
		this.documentRepository = documentRepository;
		this.subjectRepository = subjectRepository;
		this.extractionService = extractionService;
		this.fileStorageService = fileStorageService;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	@Transactional(readOnly = true)
	public List<DocumentResponse> list(UUID userId, UUID subjectId) {
		findOwnedActiveSubject(userId, subjectId);
		return documentRepository.findAllBySubjectIdAndUserIdOrderByCreatedAtDesc(subjectId, userId).stream()
				.map(this::toResponse)
				.toList();
	}

	public DocumentResponse upload(UUID userId, UUID subjectId, MultipartFile file, String requestedTitle) {
		transactionTemplate.executeWithoutResult(status -> findOwnedActiveSubject(userId, subjectId));
		DocumentExtractionService.ExtractedDocument extracted = extractionService.validateAndExtract(file);
		String title = normalizeTitle(requestedTitle, extracted.originalFileName());
		String internalName = fileStorageService.store(extracted.bytes(), extracted.fileType().toLowerCase());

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
						extracted.text());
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

	@Transactional
	public void delete(UUID userId, UUID documentId) {
		StudyDocument document = findOwnedDocument(userId, documentId);
		// Flush the metadata removal before touching disk; a disk failure rolls the transaction back.
		documentRepository.delete(document);
		documentRepository.flush();
		try {
			fileStorageService.delete(document.getFilePath());
		} catch (IOException | RuntimeException exception) {
			logger.error("Unable to delete stored document {}", documentId, exception);
			throw new IllegalStateException("Không thể xóa tệp vật lý; metadata được giữ lại để thử dọn sau", exception);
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
				document.getId(), document.getSubjectId(), document.getTitle(), document.getFileName(),
				document.getFileType(), document.getFileSize(), document.getCreatedAt(), document.getUpdatedAt());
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
