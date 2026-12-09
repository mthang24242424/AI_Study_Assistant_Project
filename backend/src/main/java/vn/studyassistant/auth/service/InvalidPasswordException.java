package vn.studyassistant.auth.service;

public class InvalidPasswordException extends RuntimeException {

	public InvalidPasswordException() {
		super("Mật khẩu vượt quá giới hạn được hỗ trợ");
	}
}
