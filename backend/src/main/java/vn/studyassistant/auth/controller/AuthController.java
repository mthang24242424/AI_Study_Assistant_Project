package vn.studyassistant.auth.controller;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import vn.studyassistant.auth.dto.CsrfResponse;
import vn.studyassistant.auth.dto.LoginRequest;
import vn.studyassistant.auth.dto.RegisterRequest;
import vn.studyassistant.auth.dto.UpdateProfileRequest;
import vn.studyassistant.auth.dto.UserResponse;
import vn.studyassistant.auth.service.AuthCookieService;
import vn.studyassistant.auth.service.AuthResult;
import vn.studyassistant.auth.service.AuthService;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "01. Tài khoản & xác thực")
public class AuthController {

	private final AuthService authService;
	private final AuthCookieService authCookieService;
	private final CsrfTokenRepository csrfTokenRepository;

	public AuthController(
			AuthService authService,
			AuthCookieService authCookieService,
			CsrfTokenRepository csrfTokenRepository) {
		this.authService = authService;
		this.authCookieService = authCookieService;
		this.csrfTokenRepository = csrfTokenRepository;
	}

	@PostMapping("/register")
	ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
		return ResponseEntity.status(201).body(authService.register(request));
	}

	@PostMapping("/login")
	ResponseEntity<UserResponse> login(@Valid @RequestBody LoginRequest request) {
		AuthResult result = authService.login(request);
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, authCookieService.accessTokenCookie(result.accessToken()).toString())
				.body(result.user());
	}

	@GetMapping("/csrf")
	CsrfResponse csrf(CsrfToken csrfToken) {
		return new CsrfResponse(csrfToken.getToken());
	}

	@PostMapping("/logout")
	ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
		csrfTokenRepository.saveToken(null, request, response);
		return ResponseEntity.noContent()
				.header(HttpHeaders.SET_COOKIE, authCookieService.expiredAccessTokenCookie().toString())
				.build();
	}

	@GetMapping("/me")
	UserResponse getProfile(@AuthenticationPrincipal Jwt jwt) {
		return authService.getProfile(UUID.fromString(jwt.getSubject()));
	}

	@PatchMapping("/me")
	UserResponse updateProfile(
			@AuthenticationPrincipal Jwt jwt,
			@Valid @RequestBody UpdateProfileRequest request) {
		return authService.updateFullName(UUID.fromString(jwt.getSubject()), request);
	}
}
