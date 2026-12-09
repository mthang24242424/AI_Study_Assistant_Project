package vn.studyassistant.auth.service;

import java.time.Duration;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import vn.studyassistant.auth.security.JwtCookieAuthenticationFilter;

@Component
public class AuthCookieService {

	private static final Duration COOKIE_LIFETIME = Duration.ofHours(24);

	private final boolean secure;

	public AuthCookieService(Environment environment) {
		this.secure = environment.acceptsProfiles(Profiles.of("prod", "production"));
	}

	public ResponseCookie accessTokenCookie(String token) {
		return ResponseCookie.from(JwtCookieAuthenticationFilter.COOKIE_NAME, token)
				.httpOnly(true)
				.secure(secure)
				.sameSite("Lax")
				.path("/")
				.maxAge(COOKIE_LIFETIME)
				.build();
	}

	public ResponseCookie expiredAccessTokenCookie() {
		return ResponseCookie.from(JwtCookieAuthenticationFilter.COOKIE_NAME, "")
				.httpOnly(true)
				.secure(secure)
				.sameSite("Lax")
				.path("/")
				.maxAge(Duration.ZERO)
				.build();
	}
}
