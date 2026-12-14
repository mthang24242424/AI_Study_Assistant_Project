package vn.studyassistant.aigeneration.service;

public class InvalidSourceLengthException extends RuntimeException {
	private final int actualLength;
	public InvalidSourceLengthException(int actualLength) { super("Văn bản phải có từ 150 đến 15.000 ký tự"); this.actualLength = actualLength; }
	public int getActualLength() { return actualLength; }
}
