package vn.studyassistant.subject.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import vn.studyassistant.subject.entity.Subject;

public interface SubjectRepository extends JpaRepository<Subject, UUID> {

	@Query(value = """
			select s.id as "id", s.name as "name", s.description as "description",
				(select count(*) from study_documents d where d.subject_id = s.id) as "documentCount",
				(select count(*) from quizzes q where q.subject_id = s.id and q.deleted_at is null) as "quizCount",
				s.created_at as "createdAt", s.updated_at as "updatedAt"
			from subjects s
			where s.user_id = :userId and s.deleted_at is null
				and (:search is null or lower(s.name) like concat('%', lower(:search), '%'))
			order by s.updated_at desc, s.name asc
			""", nativeQuery = true)
	List<SubjectSummaryProjection> findActiveSubjectsWithCounts(
			@Param("userId") UUID userId,
			@Param("search") String search);

	Optional<Subject> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

	Optional<Subject> findFirstByUserIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID userId, String name);

	@Modifying
	@Query(value = "update quizzes set deleted_at = :deletedAt, updated_at = :deletedAt where subject_id = :subjectId and deleted_at is null", nativeQuery = true)
	int softDeleteActiveQuizzes(@Param("subjectId") UUID subjectId, @Param("deletedAt") Instant deletedAt);
}
