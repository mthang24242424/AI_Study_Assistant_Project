package vn.studyassistant.auth.service;

public class EmailAlreadyExistsException extends RuntimeException {

	public EmailAlreadyExistsException() {
		super("Email đã được đăng ký");
	}
}
