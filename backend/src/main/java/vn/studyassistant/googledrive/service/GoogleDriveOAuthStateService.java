package vn.studyassistant.googledrive.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class GoogleDriveOAuthStateService {

	private static final Duration STATE_TTL = Duration.ofMinutes(5);
	private static final String HMAC_ALGORITHM = "HmacSHA256";

	public record VerifiedState(UUID userId, String returnTo) {
	}

	private final SecretKeySpec macKey;
	private final Clock clock;
	private final ConcurrentHashMap<String, Instant> activeNonces = new ConcurrentHashMap<>();

	@Autowired
	public GoogleDriveOAuthStateService(
			@Value("${app.google-drive.token-encryption-key:}") String encryptionKey,
			@Value("${app.jwt.secret:}") String jwtSecretFallback) {
		this(resolveSecret(encryptionKey, jwtSecretFallback), Clock.systemUTC());
	}

	GoogleDriveOAuthStateService(String secret, Clock clock) {
		this.macKey = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM);
		this.clock = clock;
	}

	public String createState(UUID userId, String rawReturnTo) {
		pruneExpiredNonces();
		String returnTo = sanitizeReturnTo(rawReturnTo);
		String nonce = UUID.randomUUID().toString();
		Instant expiresAt = clock.instant().plus(STATE_TTL);
		activeNonces.put(nonce, expiresAt);

		String payload = userId + "|" + encodeField(returnTo) + "|" + nonce + "|" + expiresAt.getEpochSecond();
		String encodedPayload = Base64.getUrlEncoder().withoutPadding()
				.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
		String signature = sign(encodedPayload);
		return encodedPayload + "." + signature;
	}

	public VerifiedState verifyAndConsume(String state) {
		pruneExpiredNonces();
		if (state == null || state.isBlank()) {
			throw new IllegalArgumentException("Thiếu tham số state OAuth");
		}
		String[] parts = state.split("\\.", 2);
		if (parts.length != 2) {
			throw new IllegalArgumentException("Tham số state OAuth không hợp lệ");
		}
		String encodedPayload = parts[0];
		String expectedSig = sign(encodedPayload);
		if (!MessageDigest.isEqual(
				expectedSig.getBytes(StandardCharsets.US_ASCII),
				parts[1].getBytes(StandardCharsets.US_ASCII))) {
			throw new IllegalArgumentException("Chữ ký state OAuth không hợp lệ");
		}
		String payload = new String(Base64.getUrlDecoder().decode(encodedPayload), StandardCharsets.UTF_8);
		String[] fields = payload.split("\\|", 4);
		if (fields.length != 4) {
			throw new IllegalArgumentException("Nội dung state OAuth không hợp lệ");
		}
		UUID userId = UUID.fromString(fields[0]);
		String returnTo = sanitizeReturnTo(decodeField(fields[1]));
		String nonce = fields[2];
		long expEpoch = Long.parseLong(fields[3]);

		if (clock.instant().getEpochSecond() > expEpoch) {
			activeNonces.remove(nonce);
			throw new IllegalArgumentException("Phiên kết nối Google Drive đã hết hạn");
		}
		Instant consumed = activeNonces.remove(nonce);
		if (consumed == null) {
			throw new IllegalArgumentException("Tham số state OAuth đã được sử dụng hoặc không tồn tại");
		}
		return new VerifiedState(userId, returnTo);
	}

	public static String sanitizeReturnTo(String rawReturnTo) {
		if (rawReturnTo == null || rawReturnTo.isBlank()) {
			return "/documents";
		}
		String trimmed = rawReturnTo.trim();
		if (!trimmed.startsWith("/") || trimmed.startsWith("//") || trimmed.contains("\\") || trimmed.contains("://")) {
			return "/documents";
		}
		return trimmed;
	}

	private void pruneExpiredNonces() {
		Instant now = clock.instant();
		activeNonces.entrySet().removeIf(entry -> !entry.getValue().isAfter(now));
	}

	private String sign(String data) {
		try {
			Mac mac = Mac.getInstance(HMAC_ALGORITHM);
			mac.init(macKey);
			byte[] raw = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
		} catch (Exception exception) {
			throw new IllegalStateException("Không thể ký tham số state OAuth", exception);
		}
	}

	private static String encodeField(String value) {
		return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
	}

	private static String decodeField(String encoded) {
		return new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
	}

	private static String resolveSecret(String primary, String fallback) {
		if (primary != null && !primary.isBlank()) {
			return primary;
		}
		if (fallback != null && !fallback.isBlank()) {
			return fallback;
		}
		return "dev-ephemeral-oauth-state-secret";
	}
}
