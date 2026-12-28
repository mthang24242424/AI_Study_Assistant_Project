package vn.studyassistant.subject.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.document.repository.StudyDocumentRepository;
import vn.studyassistant.document.service.FileStorageService;
import vn.studyassistant.subject.dto.SubjectRequest;
import vn.studyassistant.subject.dto.SubjectResponse;
import vn.studyassistant.subject.entity.Subject;
import vn.studyassistant.subject.repository.SubjectRepository;
import vn.studyassistant.subject.repository.SubjectSummaryProjection;

@Service
public class SubjectService {

	private static final Logger logger = LoggerFactory.getLogger(SubjectService.class);
	private final SubjectRepository subjectRepository;
	private final StudyDocumentRepository documentRepository;
	private final FileStorageService fileStorageService;

	public SubjectService(
			SubjectRepository subjectRepository,
			StudyDocumentRepository documentRepository,
			FileStorageService fileStorageService) {
		this.subjectRepository = subjectRepository;
		this.documentRepository = documentRepository;
		this.fileStorageService = fileStorageService;
	}

	@Transactional(readOnly = true)
	public List<SubjectResponse> list(UUID userId, String search) {
		String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
		return subjectRepository.findActiveSubjectsWithCounts(userId, normalizedSearch).stream()
				.map(this::toResponse)
				.toList();
	}

	@Transactional
	public SubjectResponse create(UUID userId, SubjectRequest request) {
		Subject subject = subjectRepository.save(new Subject(
				userId,
				normalizeName(request.name()),
				normalizeDescription(request.description())));
		return new SubjectResponse(
				subject.getId(), subject.getName(), subject.getDescription(), 0, 0,
				subject.getCreatedAt(), subject.getUpdatedAt());
	}

	@Transactional(readOnly = true)
	public SubjectResponse get(UUID userId, UUID subjectId) {
		findOwnedActiveSubject(userId, subjectId);
		return subjectRepository.findActiveSubjectsWithCounts(userId, null).stream()
				.filter(summary -> summary.getId().equals(subjectId))
				.findFirst()
				.map(this::toResponse)
				.orElseThrow(SubjectService::notFound);
	}

	@Transactional
	public SubjectResponse update(UUID userId, UUID subjectId, SubjectRequest request) {
		Subject subject = findOwnedActiveSubject(userId, subjectId);
		subject.update(normalizeName(request.name()), normalizeDescription(request.description()));
		subjectRepository.flush();
		return get(userId, subjectId);
	}

	@Transactional
	public void delete(UUID userId, UUID subjectId) {
		Subject subject = findOwnedActiveSubject(userId, subjectId);
		List<StudyDocument> documents = documentRepository.findAllBySubjectIdAndUserId(subjectId, userId);
		documentRepository.deleteAll(documents);
		documentRepository.flush();
		Instant deletedAt = Instant.now();
		// Both updates share this transaction. Attempts and answer snapshots keep their FKs/data.
		subjectRepository.softDeleteActiveQuizzes(subjectId, deletedAt);
		subject.softDelete(deletedAt);
		subjectRepository.flush();
		Runnable deleteFiles = () -> {
			for (StudyDocument document : documents) {
				try {
					fileStorageService.delete(document.getFilePath());
				} catch (IOException | RuntimeException exception) {
					logger.error("Unable to remove stored document {} after subject deletion", document.getId(), exception);
				}
			}
		};
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					deleteFiles.run();
				}
			});
		} else {
			deleteFiles.run();
		}
	}

	private Subject findOwnedActiveSubject(UUID userId, UUID subjectId) {
		return subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId)
				.orElseThrow(SubjectService::notFound);
	}

	private SubjectResponse toResponse(SubjectSummaryProjection summary) {
		return new SubjectResponse(
				summary.getId(),
				summary.getName(),
				summary.getDescription(),
				summary.getDocumentCount() == null ? 0 : summary.getDocumentCount(),
				summary.getQuizCount() == null ? 0 : summary.getQuizCount(),
				summary.getCreatedAt(),
				summary.getUpdatedAt());
	}

	private String normalizeName(String name) {
		return name.trim();
	}

	private String normalizeDescription(String description) {
		if (description == null || description.isBlank()) return null;
		return description.trim();
	}

	private static ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy môn học");
	}
}
