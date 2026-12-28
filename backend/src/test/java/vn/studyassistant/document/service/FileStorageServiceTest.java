package vn.studyassistant.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
}
