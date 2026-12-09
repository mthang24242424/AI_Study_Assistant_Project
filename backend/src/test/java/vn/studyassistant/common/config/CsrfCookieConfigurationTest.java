package vn.studyassistant.common.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.DefaultCsrfToken;

class CsrfCookieConfigurationTest {

	@Test
	void csrfCookieIsReadableAndSecureInProduction() {
		MockEnvironment environment = new MockEnvironment();
		environment.setActiveProfiles("production");
		CookieCsrfTokenRepository repository = new SecurityConfig().csrfTokenRepository(environment);
		MockHttpServletRequest request = new MockHttpServletRequest();
		MockHttpServletResponse response = new MockHttpServletResponse();

		repository.saveToken(new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "token"), request, response);

		var csrfCookie = response.getCookie("XSRF-TOKEN");
		assertNotNull(csrfCookie);
		assertFalse(csrfCookie.isHttpOnly());
		assertTrue(csrfCookie.getSecure());
		assertEquals("Lax", csrfCookie.getAttribute("SameSite"));
	}
}
