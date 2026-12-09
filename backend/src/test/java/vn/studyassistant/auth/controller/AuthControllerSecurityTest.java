package vn.studyassistant.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import jakarta.servlet.http.Cookie;
import com.jayway.jsonpath.JsonPath;

import vn.studyassistant.auth.dto.UserResponse;
import vn.studyassistant.auth.service.AuthResult;
import vn.studyassistant.auth.service.AuthCookieService;
import vn.studyassistant.auth.service.AuthService;
import vn.studyassistant.common.config.SecurityConfig;

@WebMvcTest(AuthController.class)
@Import({
	SecurityConfig.class,
	AuthCookieService.class,
	AuthControllerSecurityTest.TestSecurityConfiguration.class
})
class AuthControllerSecurityTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private AuthService authService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@Test
	void unsafeAuthRequestsRequireTheCookieCsrfTokenAndLoginReturnsHttpOnlyJwtCookie() throws Exception {
		MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
				.andExpect(status().isOk())
				.andReturn();
		String csrfToken = JsonPath.read(csrfResult.getResponse().getContentAsString(), "$.token");

		assertNotNull(csrfResult.getResponse().getCookie("XSRF-TOKEN"));
		mockMvc.perform(post("/api/auth/register")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"full_name":"Student","email":"student@example.com","password":"password123"}
								"""))
				.andExpect(status().isForbidden());

		UserResponse user = new UserResponse(
				UUID.randomUUID(), "student@example.com", "Student", Instant.now(), Instant.now());
		when(authService.register(any())).thenReturn(user);
		MvcResult registerResult = mockMvc.perform(post("/api/auth/register")
						.cookie(csrfResult.getResponse().getCookie("XSRF-TOKEN"))
						.header("X-XSRF-TOKEN", csrfToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"full_name":"Student","email":"student@example.com","password":"password123"}
								"""))
				.andExpect(status().isCreated())
				.andReturn();
		assertTrue(registerResult.getResponse().getContentAsString().contains("\"full_name\":\"Student\""));

		when(authService.login(any())).thenReturn(new AuthResult(user, "signed-jwt"));
		MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
						.cookie(csrfResult.getResponse().getCookie("XSRF-TOKEN"))
						.header("X-XSRF-TOKEN", csrfToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"email":"student@example.com","password":"password123"}
								"""))
				.andExpect(status().isOk())
				.andReturn();

		String accessCookie = loginResult.getResponse().getHeader("Set-Cookie");
		assertNotNull(accessCookie);
		assertTrue(accessCookie.startsWith("study_access=signed-jwt"));
		assertTrue(accessCookie.contains("HttpOnly"));
		assertTrue(accessCookie.contains("SameSite=Lax"));
		assertTrue(accessCookie.contains("Max-Age=86400"));
		assertFalse(loginResult.getResponse().getContentAsString().contains("signed-jwt"));
		mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());

		var jwt = org.springframework.security.oauth2.jwt.Jwt.withTokenValue("signed-jwt")
				.header("alg", "HS256")
				.subject(user.id().toString())
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(120))
				.build();
		when(jwtDecoder.decode("signed-jwt")).thenReturn(jwt);
		when(authService.getProfile(user.id())).thenReturn(user);
		MvcResult profileResult = mockMvc.perform(get("/api/auth/me")
						.cookie(new Cookie("study_access", "signed-jwt"))
						.cookie(csrfResult.getResponse().getCookie("XSRF-TOKEN")))
				.andExpect(status().isOk())
				.andReturn();
		assertNull(profileResult.getResponse().getCookie("XSRF-TOKEN"));

		UserResponse updatedUser = new UserResponse(
				user.id(), user.email(), "Updated Student", user.createdAt(), Instant.now());
		when(authService.updateFullName(eq(user.id()), any())).thenReturn(updatedUser);
		mockMvc.perform(patch("/api/auth/me")
						.cookie(new Cookie("study_access", "signed-jwt"))
						.cookie(csrfResult.getResponse().getCookie("XSRF-TOKEN"))
						.header("X-XSRF-TOKEN", csrfToken)
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"full_name":"Updated Student"}
								"""))
				.andExpect(status().isOk());

		MvcResult logoutResult = mockMvc.perform(post("/api/auth/logout")
						.cookie(new Cookie("study_access", "signed-jwt"))
						.cookie(csrfResult.getResponse().getCookie("XSRF-TOKEN"))
						.header("X-XSRF-TOKEN", csrfToken))
				.andExpect(status().isNoContent())
				.andReturn();
		assertEquals(0, logoutResult.getResponse().getCookie("study_access").getMaxAge());
		assertEquals(0, logoutResult.getResponse().getCookie("XSRF-TOKEN").getMaxAge());
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableWebSecurity
	static class TestSecurityConfiguration {
	}
}
