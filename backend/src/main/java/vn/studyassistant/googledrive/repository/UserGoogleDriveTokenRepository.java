package vn.studyassistant.googledrive.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import vn.studyassistant.googledrive.entity.UserGoogleDriveToken;

public interface UserGoogleDriveTokenRepository extends JpaRepository<UserGoogleDriveToken, UUID> {
}
