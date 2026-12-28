package vn.studyassistant.common.exception;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import vn.studyassistant.auth.service.EmailAlreadyExistsException;
import vn.studyassistant.auth.service.InvalidPasswordException;
import vn.studyassistant.document.service.DocumentUploadException;
import vn.studyassistant.aigeneration.service.GeminiException;
import vn.studyassistant.aigeneration.service.InvalidSourceLengthException;
import vn.studyassistant.aigeneration.service.InvalidAIResponseException;
import vn.studyassistant.aigeneration.service.AIResponseValidationException;

@RestControllerAdvice
public class ApiExceptionHandler {

	private static final Logger logger = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ApiErrorResponse> handleMethodArgumentNotValid(MethodArgumentNotValidException exception) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		for (FieldError fieldError : exception.getBindingResult().getFieldErrors()) {
			String message = fieldError.getDefaultMessage() == null
					? "Giá trị không hợp lệ"
					: fieldError.getDefaultMessage();
			fieldErrors.putIfAbsent(fieldError.getField(), message);
		}
		return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu đầu vào không hợp lệ", fieldErrors);
	}

	@ExceptionHandler(ConstraintViolationException.class)
	ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException exception) {
		Map<String, String> fieldErrors = new LinkedHashMap<>();
		for (ConstraintViolation<?> violation : exception.getConstraintViolations()) {
			String propertyPath = violation.getPropertyPath().toString();
			String field = propertyPath.substring(propertyPath.lastIndexOf('.') + 1);
			fieldErrors.putIfAbsent(field, violation.getMessage());
		}
		return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Dữ liệu đầu vào không hợp lệ", fieldErrors);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ApiErrorResponse> handleUnreadableMessage(HttpMessageNotReadableException exception) {
		return error(HttpStatus.BAD_REQUEST, "INVALID_REQUEST_BODY", "Nội dung request không hợp lệ");
	}

	@ExceptionHandler(AIResponseValidationException.class)
	ResponseEntity<ApiErrorResponse> handleAIResponseValidation(AIResponseValidationException exception) {
		return error(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", exception.getMessage());
	}

	@ExceptionHandler({ MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class })
	ResponseEntity<ApiErrorResponse> handleBadRequest(Exception exception) {
		return error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Tham số yêu cầu không hợp lệ hoặc bị thiếu");
	}

	@ExceptionHandler(DataIntegrityViolationException.class)
	ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException exception) {
		return error(HttpStatus.CONFLICT, "DATA_CONFLICT", "Dữ liệu bị xung đột");
	}

	@ExceptionHandler(EmailAlreadyExistsException.class)
	ResponseEntity<ApiErrorResponse> handleEmailAlreadyExists(EmailAlreadyExistsException exception) {
		return error(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", "Email đã được đăng ký");
	}

	@ExceptionHandler(InvalidPasswordException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidPassword(InvalidPasswordException exception) {
		return error(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_ERROR",
				"Dữ liệu đầu vào không hợp lệ",
				Map.of("password", exception.getMessage()));
	}

	@ExceptionHandler(NoResourceFoundException.class)
	ResponseEntity<ApiErrorResponse> handleNotFound(NoResourceFoundException exception) {
		return error(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "Không tìm thấy tài nguyên");
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	ResponseEntity<ApiErrorResponse> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException exception) {
		return error(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE", "Định dạng dữ liệu không được hỗ trợ");
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	ResponseEntity<ApiErrorResponse> handleUploadTooLarge(MaxUploadSizeExceededException exception) {
		return error(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "File vượt quá dung lượng cho phép");
	}

	@ExceptionHandler(MissingServletRequestPartException.class)
	ResponseEntity<ApiErrorResponse> handleMissingUploadPart(MissingServletRequestPartException exception) {
		return error(HttpStatus.BAD_REQUEST, "MISSING_FILE", "Vui lòng đính kèm tệp cần tải lên");
	}

	@ExceptionHandler(DocumentUploadException.class)
	ResponseEntity<ApiErrorResponse> handleDocumentUpload(DocumentUploadException exception) {
		return error(exception.getStatus(), exception.getCode(), exception.getMessage());
	}

	@ExceptionHandler(GeminiException.class)
	ResponseEntity<?> handleGeminiException(GeminiException exception) {
		if (exception.getRetryAt() != null) {
			long retrySeconds = Math.max(1, java.time.Duration.between(Instant.now(), exception.getRetryAt()).toSeconds());
			return ResponseEntity.status(exception.getStatus())
					.header(org.springframework.http.HttpHeaders.RETRY_AFTER, Long.toString(retrySeconds))
					.body(new RateLimitErrorResponse(Instant.now(), exception.getStatus().value(), "AI_RATE_LIMITED",
							exception.getMessage(), exception.getRetryAt()));
		}
		return error(exception.getStatus(), "AI_PROVIDER_ERROR", exception.getMessage());
	}

	@ExceptionHandler(InvalidSourceLengthException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidSourceLength(InvalidSourceLengthException exception) {
		return error(HttpStatus.BAD_REQUEST, "INVALID_SOURCE_LENGTH", exception.getMessage(),
				Map.of("sourceText", "Độ dài hiện tại: " + exception.getActualLength() + " ký tự; yêu cầu từ 150 đến 60.000"));
	}

	@ExceptionHandler(InvalidAIResponseException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidAIResponse(InvalidAIResponseException exception) {
		return error(HttpStatus.BAD_GATEWAY, "AI_INVALID_RESPONSE", "AI không trả về cấu trúc câu hỏi hợp lệ sau khi thử lại");
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	ResponseEntity<ApiErrorResponse> handleMethodNotAllowed(HttpRequestMethodNotSupportedException exception) {
		return error(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "Phương thức HTTP không được hỗ trợ");
	}

	@ExceptionHandler(ResponseStatusException.class)
	ResponseEntity<ApiErrorResponse> handleResponseStatus(ResponseStatusException exception) {
		HttpStatusCode status = exception.getStatusCode();
		String code = status instanceof HttpStatus httpStatus ? httpStatus.name() : "HTTP_" + status.value();
		String message = exception.getReason() == null ? "Yêu cầu không thể xử lý" : exception.getReason();
		return error(status, code, message);
	}

	@ExceptionHandler(AuthenticationException.class)
	ResponseEntity<ApiErrorResponse> handleUnauthenticated(AuthenticationException exception) {
		return error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Chưa đăng nhập hoặc thông tin xác thực không hợp lệ");
	}

	@ExceptionHandler(AccessDeniedException.class)
	ResponseEntity<ApiErrorResponse> handleAccessDenied(AccessDeniedException exception) {
		return error(HttpStatus.FORBIDDEN, "FORBIDDEN", "Không có quyền thực hiện thao tác này");
	}

	@ExceptionHandler(ErrorResponseException.class)
	ResponseEntity<ApiErrorResponse> handleErrorResponse(ErrorResponseException exception) {
		HttpStatusCode status = exception.getStatusCode();
		String code = status instanceof HttpStatus httpStatus ? httpStatus.name() : "HTTP_" + status.value();
		return error(status, code, "Yêu cầu không thể xử lý");
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiErrorResponse> handleUnexpected(Exception exception) {
		logger.error("Unexpected API error", exception);
		return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "Đã xảy ra lỗi hệ thống");
	}

	private ResponseEntity<ApiErrorResponse> error(HttpStatusCode status, String code, String message) {
		return error(status, code, message, Map.of());
	}

	private ResponseEntity<ApiErrorResponse> error(
			HttpStatusCode status,
			String code,
			String message,
			Map<String, String> fieldErrors) {
		ApiErrorResponse response = new ApiErrorResponse(Instant.now(), status.value(), code, message, fieldErrors);
		return ResponseEntity.status(status).body(response);
	}
}
