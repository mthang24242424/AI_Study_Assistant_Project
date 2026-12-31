package vn.studyassistant.googledrive.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

@Entity
@Table(name = "user_google_drive_tokens")
public class UserGoogleDriveToken {

	@Id
	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Column(name = "google_email", length = 255)
	private String googleEmail;

	@Column(name = "access_token_enc", nullable = false, columnDefinition = "text")
	private String accessTokenEnc;

	@Column(name = "refresh_token_enc", columnDefinition = "text")
	private String refreshTokenEnc;

	@Column(name = "token_expires_at", nullable = false)
	private Instant tokenExpiresAt;

	@Column(name = "scope", nullable = false, length = 500)
	private String scope;

	@Column(name = "app_folder_id", length = 255)
	private String appFolderId;

	@Column(name = "connected_at", nullable = false, updatable = false)
	private Instant connectedAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected UserGoogleDriveToken() {
	}

	public UserGoogleDriveToken(
			UUID userId,
			String googleEmail,
			String accessTokenEnc,
			String refreshTokenEnc,
			Instant tokenExpiresAt,
			String scope,
			String appFolderId) {
		this.userId = userId;
		this.googleEmail = googleEmail;
		this.accessTokenEnc = accessTokenEnc;
		this.refreshTokenEnc = refreshTokenEnc;
		this.tokenExpiresAt = tokenExpiresAt;
		this.scope = scope;
		this.appFolderId = appFolderId;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		connectedAt = now;
		updatedAt = now;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}

	public UUID getUserId() { return userId; }
	public String getGoogleEmail() { return googleEmail; }
	public String getAccessTokenEnc() { return accessTokenEnc; }
	public String getRefreshTokenEnc() { return refreshTokenEnc; }
	public Instant getTokenExpiresAt() { return tokenExpiresAt; }
	public String getScope() { return scope; }
	public String getAppFolderId() { return appFolderId; }
	public Instant getConnectedAt() { return connectedAt; }
	public Instant getUpdatedAt() { return updatedAt; }

	public void updateTokens(String accessTokenEnc, String refreshTokenEnc, Instant tokenExpiresAt, String scope) {
		this.accessTokenEnc = accessTokenEnc;
		if (refreshTokenEnc != null && !refreshTokenEnc.isBlank()) {
			this.refreshTokenEnc = refreshTokenEnc;
		}
		this.tokenExpiresAt = tokenExpiresAt;
		if (scope != null && !scope.isBlank()) {
			this.scope = scope;
		}
	}

	public void updateEmail(String googleEmail) {
		if (googleEmail != null && !googleEmail.isBlank()) {
			this.googleEmail = googleEmail;
		}
	}

	public void updateAppFolderId(String appFolderId) {
		this.appFolderId = appFolderId;
	}
}
