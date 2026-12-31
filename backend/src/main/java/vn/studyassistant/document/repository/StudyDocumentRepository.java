package vn.studyassistant.document.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import vn.studyassistant.document.entity.StudyDocument;

public interface StudyDocumentRepository extends JpaRepository<StudyDocument, UUID> {

	List<StudyDocument> findAllBySubjectIdAndUserIdOrderByCreatedAtDesc(UUID subjectId, UUID userId);

	List<StudyDocument> findAllBySubjectIdAndUserId(UUID subjectId, UUID userId);

	Optional<StudyDocument> findByIdAndUserId(UUID id, UUID userId);

	Optional<StudyDocument> findFirstBySubjectIdAndUserIdAndDriveFileIdOrderByUpdatedAtDesc(
			UUID subjectId, UUID userId, String driveFileId);
}
