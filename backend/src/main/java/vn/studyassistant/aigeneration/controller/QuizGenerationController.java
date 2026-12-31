package vn.studyassistant.aigeneration.controller;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import vn.studyassistant.aigeneration.dto.AppendQuestionsGenerateRequest;
import vn.studyassistant.aigeneration.dto.ConfirmAppendQuestionsRequest;
import vn.studyassistant.aigeneration.dto.ConfirmQuizPreviewRequest;
import vn.studyassistant.aigeneration.dto.GenerateQuizRequest;
import vn.studyassistant.aigeneration.dto.QuizGenerationProgressEvent;
import vn.studyassistant.aigeneration.dto.QuizPreviewResponse;
import vn.studyassistant.aigeneration.dto.QuizResponse;
import vn.studyassistant.aigeneration.service.AIResponseValidationException;
import vn.studyassistant.aigeneration.service.GeminiException;
import vn.studyassistant.aigeneration.service.GenerationProgressListener;
import vn.studyassistant.aigeneration.service.InvalidAIResponseException;
import vn.studyassistant.aigeneration.service.InvalidSourceLengthException;
import vn.studyassistant.aigeneration.service.QuizGenerationService;
import vn.studyassistant.aigeneration.service.QuizPreviewService;
import vn.studyassistant.quiz.dto.QuizDetailResponse;

@RestController
@Tag(name = "04. Sinh đề AI")
public class QuizGenerationController {
	private static final Logger logger = LoggerFactory.getLogger(QuizGenerationController.class);
	private static final ScheduledExecutorService HEARTBEAT_SCHEDULER = Executors.newSingleThreadScheduledExecutor(
			runnable -> {
				Thread thread = new Thread(runnable, "quiz-sse-heartbeat");
				thread.setDaemon(true);
				return thread;
			});

	private final QuizGenerationService service;
	private final QuizPreviewService previewService;
	private final ObjectMapper objectMapper;

	public QuizGenerationController(
			QuizGenerationService service,
			QuizPreviewService previewService,
			ObjectMapper objectMapper) {
		this.service = service;
		this.previewService = previewService;
		this.objectMapper = objectMapper;
	}

	@PostMapping("/api/quizzes/generate")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizPreviewResponse generate(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody GenerateQuizRequest request) {
		return service.generate(UUID.fromString(jwt.getSubject()), request);
	}

	@PostMapping(value = "/api/quizzes/generate/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public void generateStream(
			@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody GenerateQuizRequest request,
			HttpServletResponse response) throws IOException {
		UUID userId = UUID.fromString(jwt.getSubject());
		streamGeneration(
				response,
				request.numberOfQuestions(),
				listener -> service.generate(userId, request, listener));
	}

	@PostMapping("/api/subjects/{subjectId}/quizzes")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizResponse confirm(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID subjectId,
			@Valid @RequestBody ConfirmQuizPreviewRequest request) {
		return previewService.confirm(UUID.fromString(jwt.getSubject()), subjectId, request);
	}

	@PostMapping("/api/quizzes/{quizId}/questions/generate")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizPreviewResponse generateAdditionalQuestions(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID quizId,
			@Valid @RequestBody AppendQuestionsGenerateRequest request) {
		return service.generateForExistingQuiz(UUID.fromString(jwt.getSubject()), quizId, request);
	}

	@PostMapping(value = "/api/quizzes/{quizId}/questions/generate/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
	public void generateAdditionalQuestionsStream(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID quizId,
			@Valid @RequestBody AppendQuestionsGenerateRequest request,
			HttpServletResponse response) throws IOException {
		UUID userId = UUID.fromString(jwt.getSubject());
		streamGeneration(
				response,
				request.numberOfQuestions(),
				listener -> service.generateForExistingQuiz(userId, quizId, request, listener));
	}

	@PostMapping("/api/quizzes/{quizId}/questions/append")
	@ResponseStatus(HttpStatus.CREATED)
	public QuizDetailResponse confirmAppendQuestions(
			@AuthenticationPrincipal Jwt jwt,
			@PathVariable UUID quizId,
			@Valid @RequestBody ConfirmAppendQuestionsRequest request) {
		return previewService.confirmAppend(UUID.fromString(jwt.getSubject()), quizId, request);
	}

	private void streamGeneration(
			HttpServletResponse response,
			int targetQuestions,
			Function<GenerationProgressListener, QuizPreviewResponse> runner) throws IOException {
		response.setStatus(HttpStatus.OK.value());
		response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform");
		response.setHeader("X-Accel-Buffering", "no");
		response.setHeader(HttpHeaders.CONNECTION, "keep-alive");

		SseWriter writer = new SseWriter(response, objectMapper);
		writer.sendEvent("progress", QuizGenerationProgressEvent.ofStage(
				"PREPARING",
				"Đã kết nối máy chủ AI — bắt đầu xử lý yêu cầu…",
				2,
				0,
				targetQuestions));

		ScheduledFuture<?> heartbeat = HEARTBEAT_SCHEDULER.scheduleAtFixedRate(
				writer::sendHeartbeat, 5, 5, TimeUnit.SECONDS);
		try {
			QuizPreviewResponse result = runner.apply(event -> writer.sendEvent("progress", event));
			writer.sendEvent("result", result);
		} catch (Exception exception) {
			writer.sendEvent("error", mapStreamError(exception));
		} finally {
			heartbeat.cancel(false);
		}
	}

	private Map<String, Object> mapStreamError(Exception exception) {
		Map<String, Object> payload = new LinkedHashMap<>();
		payload.put("timestamp", Instant.now());

		if (exception instanceof GeminiException ge) {
			payload.put("status", ge.getStatus().value());
			if (ge.getRetryAt() != null) {
				payload.put("code", "AI_RATE_LIMITED");
				payload.put("retry_at", ge.getRetryAt());
			} else {
				payload.put("code", "AI_PROVIDER_ERROR");
			}
			payload.put("message", ge.getMessage());
			return payload;
		}
		if (exception instanceof InvalidSourceLengthException isle) {
			payload.put("status", HttpStatus.BAD_REQUEST.value());
			payload.put("code", "INVALID_SOURCE_LENGTH");
			payload.put("message", isle.getMessage());
			return payload;
		}
		if (exception instanceof InvalidAIResponseException) {
			payload.put("status", HttpStatus.BAD_GATEWAY.value());
			payload.put("code", "AI_INVALID_RESPONSE");
			payload.put("message", "AI không trả về cấu trúc câu hỏi hợp lệ sau khi thử lại");
			return payload;
		}
		if (exception instanceof AIResponseValidationException ave) {
			payload.put("status", HttpStatus.BAD_REQUEST.value());
			payload.put("code", "VALIDATION_ERROR");
			payload.put("message", ave.getMessage());
			return payload;
		}
		if (exception instanceof ResponseStatusException rse) {
			int codeValue = rse.getStatusCode().value();
			String errorCode = rse.getStatusCode() instanceof HttpStatus httpStatus
					? httpStatus.name()
					: "HTTP_" + codeValue;
			payload.put("status", codeValue);
			payload.put("code", errorCode);
			payload.put("message", rse.getReason() == null ? "Yêu cầu không thể xử lý" : rse.getReason());
			return payload;
		}

		logger.error("Unexpected SSE quiz generation error", exception);
		payload.put("status", HttpStatus.INTERNAL_SERVER_ERROR.value());
		payload.put("code", "INTERNAL_SERVER_ERROR");
		payload.put("message", "Đã xảy ra lỗi hệ thống khi tạo đề");
		return payload;
	}

	private static final class SseWriter {
		private final HttpServletResponse response;
		private final OutputStream out;
		private final ObjectMapper objectMapper;
		private boolean closed;

		private SseWriter(HttpServletResponse response, ObjectMapper objectMapper) throws IOException {
			this.response = response;
			this.out = response.getOutputStream();
			this.objectMapper = objectMapper;
		}

		private synchronized void sendEvent(String eventName, Object data) {
			if (closed) {
				return;
			}
			try {
				String json = objectMapper.writeValueAsString(data);
				String frame = "event: " + eventName + "\ndata: " + json + "\n\n";
				out.write(frame.getBytes(StandardCharsets.UTF_8));
				out.flush();
				response.flushBuffer();
			} catch (IOException exception) {
				closed = true;
				logger.debug("SSE client disconnected during event {}: {}", eventName, exception.getMessage());
			}
		}

		private synchronized void sendHeartbeat() {
			if (closed) {
				return;
			}
			try {
				out.write(": heartbeat\n\n".getBytes(StandardCharsets.UTF_8));
				out.flush();
				response.flushBuffer();
			} catch (IOException exception) {
				closed = true;
				logger.debug("SSE client disconnected during heartbeat: {}", exception.getMessage());
			}
		}
	}
}
