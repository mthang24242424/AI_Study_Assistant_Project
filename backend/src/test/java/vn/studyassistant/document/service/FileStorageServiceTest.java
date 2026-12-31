package vn.studyassistant.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileStorageServiceTest {

	@TempDir
	Path tempDir;

	@Test
	void storesWithAnInternalUuidNameAndDeletesOnlyInternalFiles() throws Exception {
		FileStorageService storage = new FileStorageService(tempDir.resolve("private-uploads").toString());

		String internalName = storage.store("content".getBytes(), "txt");

		assertTrue(internalName.matches("[0-9a-fA-F-]{36}\\.txt"));
		assertEquals("content", Files.readString(tempDir.resolve("private-uploads").resolve(internalName)));
		assertEquals("content", new String(storage.read(internalName)));
		assertThrows(IllegalArgumentException.class, () -> storage.read("..\\outside.txt"));
		assertThrows(IllegalArgumentException.class, () -> storage.delete("..\\outside.txt"));
		storage.delete(internalName);
		assertTrue(Files.notExists(tempDir.resolve("private-uploads").resolve(internalName)));
	}

	@Test
	void streamsImageUploadsAndNormalizesJpegExtension() throws Exception {
		FileStorageService storage = new FileStorageService(tempDir.resolve("private-uploads").toString());
		byte[] bytes = "image-stream-data".getBytes(StandardCharsets.UTF_8);

		String internalName = storage.store(new ByteArrayInputStream(bytes), "jpeg");

		assertTrue(internalName.matches("[0-9a-fA-F-]{36}\\.jpg"));
		assertEquals(bytes.length, storage.size(internalName));
		try (var stream = storage.openStream(internalName)) {
			assertEquals("image-stream-data", new String(stream.readAllBytes(), StandardCharsets.UTF_8));
		}
		storage.delete(internalName);
		assertTrue(Files.notExists(storage.resolvePath(internalName)));
	}
}
