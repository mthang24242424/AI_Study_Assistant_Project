package vn.studyassistant.googledrive.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class GoogleDriveTokenCryptoTest {

	@Test
	void encryptsAndDecryptsTokenUsingAesGcm() {
		GoogleDriveTokenCrypto crypto = new GoogleDriveTokenCrypto("my-strong-secret-key-for-tests", "");

		String encrypted = crypto.encrypt("ya29.sample-access-token");

		assertThat(encrypted).startsWith("v1:");
		assertThat(encrypted).doesNotContain("ya29.sample-access-token");
		assertThat(crypto.decrypt(encrypted)).isEqualTo("ya29.sample-access-token");
	}

	@Test
	void failsToDecryptTamperedCiphertext() {
		GoogleDriveTokenCrypto crypto = new GoogleDriveTokenCrypto("my-strong-secret-key-for-tests", "");
		String encrypted = crypto.encrypt("secret-refresh-token");
		String tampered = encrypted.substring(0, encrypted.length() - 2) + "AA";

		assertThatThrownBy(() -> crypto.decrypt(tampered)).isInstanceOf(RuntimeException.class);
	}
}
