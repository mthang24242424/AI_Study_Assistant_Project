package vn.studyassistant.aigeneration.service;

public class AIResponseValidationException extends RuntimeException {
	public AIResponseValidationException(String message) { super(message); }
	public AIResponseValidationException(String message, Throwable cause) { super(message, cause); }
}
