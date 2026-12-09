package vn.studyassistant.common.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import vn.studyassistant.auth.service.JwtService;

class JwtServiceTest {

	@Test
	void accessTokensAreSignedForTheUserAndExpireAfterOneDay() {
		byte[] secretBytes = "unit-test-secret-with-at-least-32-bytes".getBytes(StandardCharsets.UTF_8);
		SecretKey secretKey = new SecretKeySpec(secretBytes, "HmacSHA256");
		JwtConfiguration configuration = new JwtConfiguration();
		JwtEncoder encoder = configuration.jwtEncoder(secretKey);
		JwtDecoder decoder = configuration.jwtDecoder(secretKey);
		UUID userId = UUID.randomUUID();
		String email = "student@example.com";

		String token = new JwtService(encoder).createAccessToken(userId, email);
		var decoded = decoder.decode(token);

		assertEquals(userId.toString(), decoded.getSubject());
		assertEquals(email, decoded.getClaimAsString("email"));
		assertEquals(JwtService.ISSUER, decoded.getIssuer().toString());
		assertEquals(Duration.ofHours(24), Duration.between(decoded.getIssuedAt(), decoded.getExpiresAt()));
	}

	@Test
	void passwordEncoderUsesBcryptStrengthAtLeastTen() {
		PasswordEncoder encoder = new JwtConfiguration().passwordEncoder();
		String hash = encoder.encode("secure-password");
		int strength = Integer.parseInt(hash.split("\\$")[2]);

		assertTrue(strength >= 10);
		assertTrue(encoder.matches("secure-password", hash));
	}

	@Test
	void jwtConfigurationRejectsShortSecrets() {
		assertThrows(
				IllegalStateException.class,
				() -> new JwtConfiguration().jwtSecretKey("too-short"));
	}
}
