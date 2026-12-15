package vn.studyassistant.aigeneration.service;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.dto.ConfirmQuizPreviewRequest;
import vn.studyassistant.aigeneration.dto.GeneratedQuestion;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.aigeneration.dto.QuizResponse;
import vn.studyassistant.subject.repository.SubjectRepository;

@Service
public class QuizPreviewService {
	private static final int PREVIEW_TTL_MINUTES = 30;
	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;
	private final AIResponseParser parser;
	private final AIResponseValidator validator;
	private final SubjectRepository subjectRepository;

	public QuizPreviewService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper,
			AIResponseParser parser, AIResponseValidator validator, SubjectRepository subjectRepository) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
		this.parser = parser;
		this.validator = validator;
		this.subjectRepository = subjectRepository;
	}

	@Transactional
	public QuizPreviewResponse create(UUID userId, UUID subjectId, String difficulty,
			List<GeneratedQuestion> questions) {
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId).isEmpty())
			throw notFound();
		UUID previewId = UUID.randomUUID();
		Instant createdAt = Instant.now();
		Instant expiresAt = createdAt.plusSeconds(PREVIEW_TTL_MINUTES * 60L);
		try {
			String payload = objectMapper.writeValueAsString(Map.of("questions", questions, "difficulty", difficulty));
			jdbcTemplate.update(
					"""
								INSERT INTO ai_generation_previews(id, user_id, subject_id, validated_payload, expires_at, created_at)
								VALUES (?, ?, ?, CAST(? AS jsonb), ?, ?)
							""",
					previewId, userId, subjectId, payload, Timestamp.from(expiresAt), Timestamp.from(createdAt));
		} catch (Exception exception) {
			throw new IllegalStateException("Không thể lưu bản xem trước", exception);
		}
		return new QuizPreviewResponse(previewId, expiresAt, List.copyOf(questions));
	}

	@Transactional
	public QuizResponse confirm(UUID userId, UUID subjectId, ConfirmQuizPreviewRequest request) {
		PreviewRow preview;
		try {
			preview = jdbcTemplate.queryForObject("""
					SELECT id, user_id, subject_id, validated_payload::text, expires_at, used_at
					FROM ai_generation_previews WHERE id = ? FOR UPDATE
					""", (rs, row) -> new PreviewRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
					rs.getObject(3, UUID.class), rs.getString(4), rs.getTimestamp(5).toInstant(),
					rs.getTimestamp(6) == null ? null : rs.getTimestamp(6).toInstant()), request.previewId());
		} catch (EmptyResultDataAccessException exception) {
			throw notFound();
		}
		if (!preview.userId().equals(userId) || !preview.subjectId().equals(subjectId))
			throw notFound();
		if (subjectRepository.findByIdAndUserIdAndDeletedAtIsNull(subjectId, userId).isEmpty())
			throw notFound();
		if (preview.usedAt() != null)
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Bản xem trước đã được sử dụng");
		if (!preview.expiresAt().isAfter(Instant.now()))
			throw new ResponseStatusException(HttpStatus.GONE, "Bản xem trước đã hết hạn");
		List<GeneratedQuestion> original = parser.parse(preview.payload());
		validator.validate(original, 50);
		List<GeneratedQuestion> edited = validator.validate(request.questions(), 50);
		if (edited.size() > original.size())
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể thêm câu hỏi ngoài bản xem trước");
		Instant now = Instant.now();
		UUID quizId = UUID.randomUUID();
		jdbcTemplate.update("""
				INSERT INTO quizzes(id, subject_id, title, difficulty, question_count, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				""", quizId, subjectId, request.title().strip(), request.difficulty().name(), edited.size(),
				Timestamp.from(now), Timestamp.from(now));
		for (int index = 0; index < edited.size(); index++) {
			GeneratedQuestion question = edited.get(index);
			try {
				jdbcTemplate.update(
						"""
								INSERT INTO questions(id, quiz_id, content, options, correct_answer, explanation, source_reference, order_index, created_at, updated_at)
								VALUES (?, ?, ?, CAST(? AS jsonb), ?, ?, ?, ?, ?, ?)
								""",
						UUID.randomUUID(), quizId, question.questionText().strip(),
						objectMapper.writeValueAsString(question.options()), question.correctAnswer().trim(),
						question.explanation().strip(), normalizeReference(question.sourceReference()), index + 1,
						Timestamp.from(now), Timestamp.from(now));
			} catch (Exception exception) {
				throw new IllegalStateException("Không thể lưu câu hỏi đã xác nhận", exception);
			}
		}
		int updated = jdbcTemplate.update(
				"UPDATE ai_generation_previews SET used_at = ? WHERE id = ? AND used_at IS NULL", Timestamp.from(now),
				request.previewId());
		if (updated != 1)
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Bản xem trước đã được sử dụng");
		return new QuizResponse(quizId, subjectId, request.title().strip(), request.difficulty().name(), edited.size(),
				edited, now);
	}

	private String normalizeReference(String reference) {
		return reference == null || reference.isBlank() ? null : reference.strip();
	}

	private ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bản xem trước");
	}

	private record PreviewRow(UUID id, UUID userId, UUID subjectId, String payload, Instant expiresAt, Instant usedAt) {
	}
}
