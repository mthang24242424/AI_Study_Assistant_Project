package vn.studyassistant.auth.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.studyassistant.auth.dto.LoginRequest;
import vn.studyassistant.auth.dto.RegisterRequest;
import vn.studyassistant.auth.dto.UpdateProfileRequest;
import vn.studyassistant.auth.dto.UserResponse;
import vn.studyassistant.auth.entity.User;
import vn.studyassistant.auth.repository.UserRepository;

@Service
public class AuthService {

	private static final int BCRYPT_MAX_INPUT_BYTES = 72;
	private static final String INVALID_CREDENTIALS_MESSAGE = "Email hoặc mật khẩu không đúng";

	private final UserRepository userRepository;
	private final PasswordEncoder passwordEncoder;
	private final JwtService jwtService;

	public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
		this.userRepository = userRepository;
		this.passwordEncoder = passwordEncoder;
		this.jwtService = jwtService;
	}

	@Transactional
	public UserResponse register(RegisterRequest request) {
		String email = normalizeEmail(request.email());
		if (userRepository.existsByEmail(email)) {
			throw new EmailAlreadyExistsException();
		}
		if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_INPUT_BYTES) {
			throw new InvalidPasswordException();
		}

		User user = new User(email, passwordEncoder.encode(request.password()), request.fullName().trim());
		return toResponse(userRepository.save(user));
	}

	@Transactional(readOnly = true)
	public AuthResult login(LoginRequest request) {
		if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_INPUT_BYTES) {
			throw new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE);
		}
		User user = userRepository.findByEmail(normalizeEmail(request.email()))
				.filter(candidate -> passwordEncoder.matches(request.password(), candidate.getPasswordHash()))
				.orElseThrow(() -> new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE));
		return new AuthResult(toResponse(user), jwtService.createAccessToken(user.getId(), user.getEmail()));
	}

	@Transactional(readOnly = true)
	public UserResponse getProfile(UUID userId) {
		return toResponse(findUser(userId));
	}

	@Transactional
	public UserResponse updateFullName(UUID userId, UpdateProfileRequest request) {
		User user = findUser(userId);
		user.updateFullName(request.fullName().trim());
		return toResponse(userRepository.saveAndFlush(user));
	}

	private User findUser(UUID userId) {
		return userRepository.findById(userId)
				.orElseThrow(() -> new BadCredentialsException(INVALID_CREDENTIALS_MESSAGE));
	}

	private String normalizeEmail(String email) {
		return email.trim().toLowerCase(Locale.ROOT);
	}

	private UserResponse toResponse(User user) {
		return new UserResponse(
				user.getId(),
				user.getEmail(),
				user.getFullName(),
				user.getCreatedAt(),
				user.getUpdatedAt());
	}
}
