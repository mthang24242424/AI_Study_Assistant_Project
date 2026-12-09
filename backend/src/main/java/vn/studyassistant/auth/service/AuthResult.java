package vn.studyassistant.auth.service;

import vn.studyassistant.auth.dto.UserResponse;

public record AuthResult(UserResponse user, String accessToken) {
}
