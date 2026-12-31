package vn.studyassistant.googledrive.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GoogleDriveTokenCrypto {

	private static final String VERSION_PREFIX = "v1";
	private static final String TRANSFORMATION = "AES/GCM/NoPadding";
	private static final int IV_LENGTH_BYTES = 12;
	private static final int TAG_LENGTH_BITS = 128;

	private final SecretKey secretKey;
	private final SecureRandom secureRandom = new SecureRandom();

	@Autowired
	public GoogleDriveTokenCrypto(
			@Value("${app.google-drive.token-encryption-key:}") String encryptionKey,
			@Value("${app.jwt.secret:}") String jwtSecretFallback) {
		String rawMaterial = (encryptionKey != null && !encryptionKey.isBlank())
				? encryptionKey
				: jwtSecretFallback;
		if (rawMaterial == null || rawMaterial.isBlank()) {
			rawMaterial = "dev-ephemeral-google-drive-key-change-me";
		}
		this.secretKey = deriveKey(rawMaterial);
	}

	public String encrypt(String plainText) {
		if (plainText == null) {
			return null;
		}
		try {
			byte[] iv = new byte[IV_LENGTH_BYTES];
			secureRandom.nextBytes(iv);
			Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
			byte[] cipherBytes = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
			return VERSION_PREFIX + ":"
					+ Base64.getUrlEncoder().withoutPadding().encodeToString(iv) + ":"
					+ Base64.getUrlEncoder().withoutPadding().encodeToString(cipherBytes);
		} catch (Exception exception) {
			throw new IllegalStateException("Không thể mã hóa token Google Drive", exception);
		}
	}

	public String decrypt(String encrypted) {
		if (encrypted == null || encrypted.isBlank()) {
			return null;
		}
		String[] parts = encrypted.split(":", 3);
		if (parts.length != 3 || !VERSION_PREFIX.equals(parts[0])) {
			throw new IllegalArgumentException("Định dạng token mã hóa không hợp lệ");
		}
		try {
			byte[] iv = Base64.getUrlDecoder().decode(parts[1]);
			byte[] cipherBytes = Base64.getUrlDecoder().decode(parts[2]);
			Cipher cipher = Cipher.getInstance(TRANSFORMATION);
			cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
			byte[] plainBytes = cipher.doFinal(cipherBytes);
			return new String(plainBytes, StandardCharsets.UTF_8);
		} catch (Exception exception) {
			throw new IllegalStateException("Không thể giải mã token Google Drive", exception);
		}
	}

	private static SecretKey deriveKey(String rawMaterial) {
		try {
			MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
			byte[] keyBytes = sha256.digest(rawMaterial.getBytes(StandardCharsets.UTF_8));
			return new SecretKeySpec(keyBytes, "AES");
		} catch (Exception exception) {
			throw new IllegalStateException("Không thể khởi tạo khóa mã hóa AES-256", exception);
		}
	}
}
