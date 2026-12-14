package vn.studyassistant.aigeneration.service;

public class InvalidAIResponseException extends RuntimeException {
	public InvalidAIResponseException(String message) { super(message); }
}
