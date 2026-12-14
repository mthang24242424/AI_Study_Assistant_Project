package vn.studyassistant.subject.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;


import vn.studyassistant.common.config.SecurityConfig;
import vn.studyassistant.subject.dto.SubjectRequest;
import vn.studyassistant.subject.dto.SubjectResponse;
import vn.studyassistant.subject.service.SubjectService;

@org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest(SubjectController.class)
@Import({SecurityConfig.class, SubjectControllerSecurityTest.TestSecurityConfiguration.class})
class SubjectControllerSecurityTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private SubjectService subjectService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@Test
	void subjectRoutesRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/subjects")).andExpect(status().isUnauthorized());
	}

	@Test
	void unownedSubjectIsReturnedAsNotFound() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID anotherUsersSubjectId = UUID.randomUUID();
		when(jwtDecoder.decode("subject-owner-check-token")).thenReturn(Jwt.withTokenValue("subject-owner-check-token")
				.header("alg", "HS256").subject(userId.toString()).issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(120)).build());
		when(subjectService.get(userId, anotherUsersSubjectId))
				.thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));

		mockMvc.perform(get("/api/subjects/{id}", anotherUsersSubjectId)
					.cookie(new jakarta.servlet.http.Cookie("study_access", "subject-owner-check-token")))
				.andExpect(status().isNotFound());
	}

	@Test
	void authenticatedUserCanSearchCreateReadUpdateAndDeleteOwnedSubjects() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID subjectId = UUID.randomUUID();
		SubjectResponse subject = new SubjectResponse(
				subjectId, "Biology", "Cell structure", 2, 1, Instant.now(), Instant.now());

		String csrfToken = UUID.randomUUID().toString();
		var csrfCookie = new jakarta.servlet.http.Cookie("XSRF-TOKEN", csrfToken);
		var jwt = Jwt.withTokenValue("subject-test-token")
				.header("alg", "HS256")
				.subject(userId.toString())
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(120))
				.build();
		when(jwtDecoder.decode("subject-test-token")).thenReturn(jwt);
		when(subjectService.list(userId, "bio")).thenReturn(List.of(subject));
		when(subjectService.create(eq(userId), any(SubjectRequest.class))).thenReturn(subject);
		when(subjectService.get(userId, subjectId)).thenReturn(subject);
		when(subjectService.update(eq(userId), eq(subjectId), any(SubjectRequest.class))).thenReturn(subject);

		var authCookie = new jakarta.servlet.http.Cookie("study_access", "subject-test-token");
		mockMvc.perform(get("/api/subjects").param("search", "bio").cookie(authCookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].document_count").value(2));
		mockMvc.perform(post("/api/subjects")
					.cookie(authCookie).cookie(csrfCookie).header("X-XSRF-TOKEN", csrfToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Biology\",\"description\":\"Cell structure\"}"))
				.andExpect(status().isCreated());
		mockMvc.perform(get("/api/subjects/{id}", subjectId).cookie(authCookie))
				.andExpect(status().isOk()).andExpect(jsonPath("$.id").value(subjectId.toString()));
		mockMvc.perform(put("/api/subjects/{id}", subjectId)
					.cookie(authCookie).cookie(csrfCookie).header("X-XSRF-TOKEN", csrfToken)
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"name\":\"Biology\",\"description\":\"Cell structure\"}"))
				.andExpect(status().isOk());
		mockMvc.perform(delete("/api/subjects/{id}", subjectId)
					.cookie(authCookie).cookie(csrfCookie).header("X-XSRF-TOKEN", csrfToken))
				.andExpect(status().isNoContent());

		verify(subjectService).list(userId, "bio");
		verify(subjectService).create(eq(userId), any(SubjectRequest.class));
		verify(subjectService).update(eq(userId), eq(subjectId), any(SubjectRequest.class));
		verify(subjectService).delete(userId, subjectId);
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableWebSecurity
	static class TestSecurityConfiguration {
	}
}
