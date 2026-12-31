package vn.studyassistant.document.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.studyassistant.common.config.SecurityConfig;
import vn.studyassistant.document.dto.DocumentResponse;
import vn.studyassistant.document.service.DocumentAskService;
import vn.studyassistant.document.service.DocumentService;

@org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest(DocumentController.class)
@Import({ SecurityConfig.class, DocumentControllerSecurityTest.TestSecurityConfiguration.class })
class DocumentControllerSecurityTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private DocumentService documentService;

	@MockitoBean
	private DocumentAskService documentAskService;

	@MockitoBean
	private JwtDecoder jwtDecoder;

	@Test
	void documentRoutesRequireAuthentication() throws Exception {
		mockMvc.perform(get("/api/subjects/{id}/documents", UUID.randomUUID()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void authenticatedOwnerCanUploadReadContentAndDeleteDocument() throws Exception {
		UUID userId = UUID.randomUUID();
		UUID subjectId = UUID.randomUUID();
		UUID documentId = UUID.randomUUID();
		DocumentResponse document = new DocumentResponse(
				documentId, subjectId, "Biology notes", "notes.txt", "TXT", 18,
				Instant.now(), Instant.now());

		String csrfToken = UUID.randomUUID().toString();
		var csrfCookie = new jakarta.servlet.http.Cookie("XSRF-TOKEN", csrfToken);
		var jwt = Jwt.withTokenValue("document-test-token")
				.header("alg", "HS256")
				.subject(userId.toString())
				.issuedAt(Instant.now())
				.expiresAt(Instant.now().plusSeconds(120))
				.build();
		when(jwtDecoder.decode("document-test-token")).thenReturn(jwt);
		when(documentService.upload(eq(userId), eq(subjectId), any(), isNull(), eq("LOCAL"))).thenReturn(document);
		when(documentService.getContent(userId, documentId)).thenReturn("Extracted notes");

		MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain", "Biology notes".getBytes());
		mockMvc.perform(multipart("/api/subjects/{id}/documents", subjectId)
					.file(file)
					.cookie(csrfCookie)
					.cookie(new jakarta.servlet.http.Cookie("study_access", "document-test-token"))
					.header("X-XSRF-TOKEN", csrfToken))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").value(documentId.toString()))
				.andExpect(jsonPath("$.file_type").value("TXT"))
				.andExpect(jsonPath("$.storage_provider").value("LOCAL"));

		mockMvc.perform(get("/api/documents/{id}/content", documentId)
					.cookie(new jakarta.servlet.http.Cookie("study_access", "document-test-token")))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
				.andExpect(content().string("Extracted notes"));

		mockMvc.perform(delete("/api/documents/{id}", documentId)
					.cookie(new jakarta.servlet.http.Cookie("study_access", "document-test-token"))
					.cookie(csrfCookie)
					.header("X-XSRF-TOKEN", csrfToken))
				.andExpect(status().isNoContent());
		verify(documentService).upload(eq(userId), eq(subjectId), any(), isNull(), eq("LOCAL"));
		verify(documentService).delete(userId, documentId);
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableWebSecurity
	static class TestSecurityConfiguration {
	}
}
