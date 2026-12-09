package vn.studyassistant.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;
import org.springframework.mock.env.MockEnvironment;

class AuthCookieServiceTest {

	@Test
	void accessCookieUsesHttpOnlyLaxAndSecureInProduction() {
		MockEnvironment environment = new MockEnvironment();
		environment.setActiveProfiles("production");
		AuthCookieService cookieService = new AuthCookieService(environment);

		ResponseCookie cookie = cookieService.accessTokenCookie("token");

		assertTrue(cookie.isHttpOnly());
		assertTrue(cookie.isSecure());
		assertEquals("Lax", cookie.getSameSite());
		assertEquals(Duration.ofHours(24), cookie.getMaxAge());
	}
}
