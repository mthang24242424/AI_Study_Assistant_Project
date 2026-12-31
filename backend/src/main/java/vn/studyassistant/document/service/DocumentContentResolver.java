package vn.studyassistant.document.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import vn.studyassistant.document.entity.StudyDocument;
import vn.studyassistant.googledrive.service.GoogleDriveApiClient;
import vn.studyassistant.googledrive.service.GoogleDriveService;

@Service
public class DocumentContentResolver {

	private static final Logger logger = LoggerFactory.getLogger(DocumentContentResolver.class);

	public record OpenedContent(
			InputStream stream,
			long contentLength,
			String mimeType,
			String fileName) implements AutoCloseable {
		@Override
		public void close() throws IOException {
			if (stream != null) {
				stream.close();
			}
		}
	}

	private final FileStorageService fileStorageService;
	private final GoogleDriveService googleDriveService;

	@Autowired
	public DocumentContentResolver(
			FileStorageService fileStorageService,
			@Autowired(required = false) GoogleDriveService googleDriveService) {
		this.fileStorageService = fileStorageService;
		this.googleDriveService = googleDriveService;
	}

	public OpenedContent open(UUID userId, StudyDocument document) {
		String mimeType = DocumentExtractionService.mimeTypeFor(document.getFileType());
		if ("GOOGLE_DRIVE".equalsIgnoreCase(document.getStorageProvider())) {
			if (googleDriveService == null) {
				throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Tích hợp Google Drive chưa khả dụng.");
			}
			boolean exportAsPdf = document.getFilePath() != null
					&& document.getFilePath().startsWith("drive-export-pdf:");
			GoogleDriveApiClient.DriveDownloadStream driveStream = exportAsPdf
					? googleDriveService.openExportPdfStream(userId, document.getDriveFileId())
					: googleDriveService.openFileStream(userId, document.getDriveFileId());
			long length = driveStream.contentLength() > 0 ? driveStream.contentLength() : document.getFileSize();
			return new OpenedContent(driveStream.stream(), length, mimeType, document.getFileName());
		}

		try {
			long length = fileStorageService.size(document.getFilePath());
			InputStream stream = fileStorageService.openStream(document.getFilePath());
			return new OpenedContent(stream, length, mimeType, document.getFileName());
		} catch (IOException exception) {
			logger.error("Unable to open local document {}", document.getId(), exception);
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tệp gốc trên máy chủ");
		}
	}

	public byte[] readBytesUpTo(UUID userId, StudyDocument document, int maxBytes) throws IOException {
		try (OpenedContent content = open(userId, document);
				ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			byte[] buffer = new byte[8192];
			int read;
			int total = 0;
			while ((read = content.stream().read(buffer)) != -1) {
				total += read;
				if (total > maxBytes) {
					return null;
				}
				output.write(buffer, 0, read);
			}
			return output.toByteArray();
		}
	}
}
