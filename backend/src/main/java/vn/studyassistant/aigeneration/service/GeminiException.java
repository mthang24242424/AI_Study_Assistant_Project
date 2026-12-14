package vn.studyassistant.aigeneration.service;

import java.time.Instant;

import org.springframework.http.HttpStatus;

public class GeminiException extends RuntimeException {
	private final HttpStatus status;
	private final Instant retryAt;

	public GeminiException(HttpStatus status, String message) {
		this(status, message, null);
	}

	public GeminiException(HttpStatus status, String message, Instant retryAt) {
		super(message);
		this.status = status;
		this.retryAt = retryAt;
	}

	public HttpStatus getStatus() { return status; }
	public Instant getRetryAt() { return retryAt; }
}
