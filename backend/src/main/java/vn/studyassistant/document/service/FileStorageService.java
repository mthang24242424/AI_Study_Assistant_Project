package vn.studyassistant.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class FileStorageService {

	private static final Pattern INTERNAL_FILE_NAME = Pattern.compile("[0-9a-fA-F-]{36}\\.(pdf|txt|png|jpg|jpeg|webp)");
	private final Path storageRoot;

	public FileStorageService(@Value("${app.storage.upload-dir}") String uploadDir) {
		this.storageRoot = Path.of(uploadDir).toAbsolutePath().normalize();
	}

	public String store(byte[] bytes, String extension) {
		String internalName = UUID.randomUUID() + "." + normalizeExtension(extension);
		Path target = resolveInternalPath(internalName);
		try {
			Files.createDirectories(storageRoot);
			Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
			return internalName;
		} catch (IOException exception) {
			throw new IllegalStateException("Không thể lưu tệp tải lên", exception);
		}
	}

	public String store(InputStream inputStream, String extension) {
		String internalName = UUID.randomUUID() + "." + normalizeExtension(extension);
		Path target = resolveInternalPath(internalName);
		try {
			Files.createDirectories(storageRoot);
			try (OutputStream outputStream = Files.newOutputStream(
					target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
				inputStream.transferTo(outputStream);
			}
			return internalName;
		} catch (IOException exception) {
			try {
				Files.deleteIfExists(target);
			} catch (IOException cleanupException) {
				exception.addSuppressed(cleanupException);
			}
			throw new IllegalStateException("Không thể lưu tệp tải lên", exception);
		}
	}

	public Path resolvePath(String internalName) {
		return resolveInternalPath(internalName);
	}

	public InputStream openStream(String internalName) throws IOException {
		return Files.newInputStream(resolveInternalPath(internalName), StandardOpenOption.READ);
	}

	public long size(String internalName) throws IOException {
		return Files.size(resolveInternalPath(internalName));
	}

	public byte[] read(String internalName) throws IOException {
		return Files.readAllBytes(resolveInternalPath(internalName));
	}

	public void delete(String internalName) throws IOException {
		Files.deleteIfExists(resolveInternalPath(internalName));
	}

	private String normalizeExtension(String extension) {
		if (extension == null) {
			throw new IllegalArgumentException("Đuôi tệp nội bộ không hợp lệ");
		}
		String normalized = extension.trim().toLowerCase(Locale.ROOT);
		if ("jpeg".equals(normalized)) {
			return "jpg";
		}
		return normalized;
	}

	private Path resolveInternalPath(String internalName) {
		if (internalName == null || !INTERNAL_FILE_NAME.matcher(internalName).matches()) {
			throw new IllegalArgumentException("Đường dẫn tệp nội bộ không hợp lệ");
		}
		Path target = storageRoot.resolve(internalName).normalize();
		if (!target.getParent().equals(storageRoot)) {
			throw new IllegalArgumentException("Đường dẫn tệp vượt ngoài thư mục lưu trữ");
		}
		return target;
	}
}
