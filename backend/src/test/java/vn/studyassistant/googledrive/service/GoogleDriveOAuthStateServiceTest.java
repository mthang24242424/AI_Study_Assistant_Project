package vn.studyassistant.googledrive.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class GoogleDriveOAuthStateServiceTest {

	@Test
	void verifiesValidStateOnceAndPreventsReplay() {
		UUID userId = UUID.randomUUID();
		Clock fixed = Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), ZoneOffset.UTC);
		GoogleDriveOAuthStateService service = new GoogleDriveOAuthStateService("hmac-test-secret", fixed);

		String state = service.createState(userId, "/settings");
		var verified = service.verifyAndConsume(state);

		assertThat(verified.userId()).isEqualTo(userId);
		assertThat(verified.returnTo()).isEqualTo("/settings");
		assertThatThrownBy(() -> service.verifyAndConsume(state))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void sanitizesExternalRedirectUrls() {
		assertThat(GoogleDriveOAuthStateService.sanitizeReturnTo("https://evil.example")).isEqualTo("/documents");
		assertThat(GoogleDriveOAuthStateService.sanitizeReturnTo("//evil.example")).isEqualTo("/documents");
		assertThat(GoogleDriveOAuthStateService.sanitizeReturnTo("/quiz-generator")).isEqualTo("/quiz-generator");
	}
}
