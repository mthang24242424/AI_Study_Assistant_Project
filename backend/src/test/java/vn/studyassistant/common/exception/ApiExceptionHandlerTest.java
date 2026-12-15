package vn.studyassistant.common.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import com.fasterxml.jackson.databind.ObjectMapper;

class ApiExceptionHandlerTest {

	private final ApiExceptionHandler handler = new ApiExceptionHandler();

	@Test
	void validationErrorsUseTheSrsResponseShape() throws NoSuchMethodException {
		MethodParameter parameter = new MethodParameter(
				ValidationRequest.class.getDeclaredMethod("submit", Object.class), 0);
		BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "request");
		bindingResult.addError(new FieldError("request", "name", "Tên môn học không được để trống"));

		var response = handler.handleMethodArgumentNotValid(
				new MethodArgumentNotValidException(parameter, bindingResult));

		assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
		assertNotNull(response.getBody());
		assertEquals(400, response.getBody().status());
		assertEquals("VALIDATION_ERROR", response.getBody().code());
		assertEquals("Dữ liệu đầu vào không hợp lệ", response.getBody().message());
		assertEquals("Tên môn học không được để trống", response.getBody().fieldErrors().get("name"));
		assertNotNull(response.getBody().timestamp());
	}

	@Test
	void dataIntegrityErrorsDoNotExposeDatabaseDetails() {
		var response = handler.handleDataIntegrityViolation(
				new DataIntegrityViolationException("duplicate key: private database details"));

		assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
		assertNotNull(response.getBody());
		assertEquals("DATA_CONFLICT", response.getBody().code());
		assertEquals("Dữ liệu bị xung đột", response.getBody().message());
		assertEquals(0, response.getBody().fieldErrors().size());
	}

	@Test
	void fieldErrorsUseTheSrsJsonPropertyName() throws Exception {
		String json = new ObjectMapper().writeValueAsString(
				new ApiErrorResponse(null, 400, "VALIDATION_ERROR", "Invalid input", Map.of("name", "Required")));

		assertTrue(json.contains("\"field_errors\":{\"name\":\"Required\"}"));
		assertFalse(json.contains("\"fieldErrors\""));
	}

	private static class ValidationRequest {
		@SuppressWarnings("unused") // MethodParameter resolves this method reflectively in the validation test.
		void submit(Object request) {
		}
	}
}
