package vn.studyassistant.googledrive.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.studyassistant.common.config.SecurityConfig;
import vn.studyassistant.googledrive.dto.GoogleDriveStatusResponse;
import vn.studyassistant.googledrive.service.GoogleDriveService;

@org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest(GoogleDriveController.class)
@Import({ SecurityConfig.class, GoogleDriveControllerSecurityTest.TestSecurityConfiguration.class })
class GoogleDriveControllerSecurityTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private GoogleDriveService googleDriveService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@Test
	void statusRequiresAuthWhileCallbackIsPublic() throws Exception {
		mockMvc.perform(get("/api/integrations/google-drive/status"))
				.andExpect(status().isUnauthorized());

		when(googleDriveService.handleCallback("auth-code", "signed-state")).thenReturn("/documents");
		mockMvc.perform(get("/api/integrations/google-drive/callback")
					.param("code", "auth-code")
					.param("state", "signed-state"))
				.andExpect(status().isFound())
				.andExpect(header().string("Location", "http://localhost:8080/documents?drive=connected"));
	}

	@Test
	void authenticatedUserCanReadDriveStatus() throws Exception {
		UUID userId = UUID.randomUUID();
		var jwt = Jwt.withTokenValue("drive-test-token")
				.header("alg", "HS256")
				.subject(userId.toString())
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(120))
				.build();
		when(jwtDecoder.decode("drive-test-token")).thenReturn(jwt);
		when(googleDriveService.getStatus(userId)).thenReturn(
				new GoogleDriveStatusResponse(true, true, "student@example.com", false, "client-id", null, null, "folder-1"));

		mockMvc.perform(get("/api/integrations/google-drive/status")
					.cookie(new jakarta.servlet.http.Cookie("study_access", "drive-test-token")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.connected").value(true))
				.andExpect(jsonPath("$.google_email").value("student@example.com"));
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableWebSecurity
	static class TestSecurityConfiguration {
	}
}
