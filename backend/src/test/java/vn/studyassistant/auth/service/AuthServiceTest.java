package vn.studyassistant.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import vn.studyassistant.auth.dto.RegisterRequest;
import vn.studyassistant.auth.dto.UpdateProfileRequest;
import vn.studyassistant.auth.entity.User;
import vn.studyassistant.auth.repository.UserRepository;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

	@Mock
	private UserRepository userRepository;

	@Mock
	private PasswordEncoder passwordEncoder;

	@Mock
	private JwtService jwtService;

	@InjectMocks
	private AuthService authService;

	@Test
	void registrationNormalizesEmailAndStoresOnlyEncodedPassword() {
		when(userRepository.existsByEmail("student@example.com")).thenReturn(false);
		when(passwordEncoder.encode("secure-password")).thenReturn("$2a$12$encoded");
		when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

		var response = authService.register(
				new RegisterRequest("  Student Name  ", " Student@Example.com ", "secure-password"));

		ArgumentCaptor<User> userCaptor = ArgumentCaptor.forClass(User.class);
		verify(userRepository).save(userCaptor.capture());
		assertEquals("student@example.com", userCaptor.getValue().getEmail());
		assertEquals("$2a$12$encoded", userCaptor.getValue().getPasswordHash());
		assertEquals("Student Name", response.fullName());
		verify(passwordEncoder).encode("secure-password");
	}

	@Test
	void duplicateEmailIsRejectedBeforePasswordIsEncoded() {
		when(userRepository.existsByEmail("student@example.com")).thenReturn(true);

		assertThrows(
				EmailAlreadyExistsException.class,
				() -> authService.register(
						new RegisterRequest("Student", "Student@Example.com", "secure-password")));

		verify(passwordEncoder, never()).encode(any());
		verify(userRepository, never()).save(any());
	}

	@Test
	void loginUsesSameFailureForAnUnknownEmailAndWrongPassword() {
		when(userRepository.findByEmail("student@example.com")).thenReturn(Optional.empty());

		var exception = assertThrows(
				BadCredentialsException.class,
				() -> authService.login(
						new vn.studyassistant.auth.dto.LoginRequest("Student@Example.com", "wrong-password")));

		assertEquals("Email hoặc mật khẩu không đúng", exception.getMessage());
	}

	@Test
	void loginDoesNotRevealWhetherThePasswordWasWrong() {
		User user = new User("student@example.com", "$2a$12$hash", "Student");
		when(userRepository.findByEmail("student@example.com")).thenReturn(Optional.of(user));
		when(passwordEncoder.matches("wrong-password", user.getPasswordHash())).thenReturn(false);

		var exception = assertThrows(
				BadCredentialsException.class,
				() -> authService.login(
						new vn.studyassistant.auth.dto.LoginRequest("student@example.com", "wrong-password")));

		assertEquals("Email hoặc mật khẩu không đúng", exception.getMessage());
		verify(jwtService, never()).createAccessToken(any(UUID.class), any(String.class));
	}

	@Test
	void profileUpdateFlushesChangesBeforeReturning() {
		UUID userId = UUID.randomUUID();
		User user = new User("student@example.com", "$2a$12$hash", "Old Name");
		when(userRepository.findById(userId)).thenReturn(Optional.of(user));
		when(userRepository.saveAndFlush(user)).thenReturn(user);

		var response = authService.updateFullName(userId, new UpdateProfileRequest("  New Name  "));

		assertEquals("New Name", response.fullName());
		verify(userRepository).saveAndFlush(user);
	}
}
