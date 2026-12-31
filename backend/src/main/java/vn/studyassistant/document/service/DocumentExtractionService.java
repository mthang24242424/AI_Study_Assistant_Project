package vn.studyassistant.document.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentExtractionService {

	public static final long MAX_FILE_SIZE = 50L * 1024 * 1024;
	public static final int MAX_FILES_PER_BATCH = 20;
	private static final int PDF_HEADER_SCAN_BYTES = 1024;
	private static final int STREAM_BUFFER_SIZE = 8192;
	private static final Set<String> IMAGE_TYPES = Set.of("PNG", "JPG", "WEBP");
	private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("pdf", "txt", "png", "jpg", "jpeg", "webp");

	private static final byte[] PNG_SIGNATURE = new byte[] {
		(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
	};

	private final PdfOcrService pdfOcrService;

	public DocumentExtractionService() {
		this(null);
	}

	@Autowired
	public DocumentExtractionService(@Autowired(required = false) PdfOcrService pdfOcrService) {
		this.pdfOcrService = pdfOcrService;
	}

	public static boolean isImageType(String fileType) {
		return fileType != null && IMAGE_TYPES.contains(fileType.trim().toUpperCase(Locale.ROOT));
	}

	public static String mimeTypeFor(String fileType) {
		if (fileType == null) {
			return "application/octet-stream";
		}
		return switch (fileType.trim().toUpperCase(Locale.ROOT)) {
			case "PDF" -> "application/pdf";
			case "TXT" -> "text/plain";
			case "PNG" -> "image/png";
			case "JPG", "JPEG" -> "image/jpeg";
			case "WEBP" -> "image/webp";
			default -> "application/octet-stream";
		};
	}

	public static String fileTypeFromMime(String mimeType) {
		if (mimeType == null) {
			return null;
		}
		String normalized = mimeType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
		return switch (normalized) {
			case "application/pdf" -> "PDF";
			case "text/plain" -> "TXT";
			case "image/png" -> "PNG";
			case "image/jpeg", "image/jpg" -> "JPG";
			case "image/webp" -> "WEBP";
			default -> null;
		};
	}

	public ExtractedDocument validateAndExtract(MultipartFile file) {
		try (TempExtractedDocument temp = validateAndExtractToTempFile(file)) {
			byte[] bytes = Files.readAllBytes(temp.tempPath());
			return new ExtractedDocument(temp.originalFileName(), temp.fileType(), temp.fileSize(), temp.text(), bytes);
		} catch (IOException exception) {
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "FILE_READ_FAILED", "Không thể đọc tệp tải lên");
		}
	}

	public TempExtractedDocument validateAndExtractToTempFile(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn một tệp không rỗng");
		}
		if (file.getSize() > MAX_FILE_SIZE) {
			throw tooLarge();
		}
		try (InputStream inputStream = file.getInputStream()) {
			return validateAndExtractStream(inputStream, file.getOriginalFilename(), file.getContentType(), file.getSize());
		} catch (IOException exception) {
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "FILE_READ_FAILED", "Không thể đọc tệp tải lên");
		}
	}

	public TempExtractedDocument validateAndExtractStream(
			InputStream inputStream,
			String originalFileName,
			String contentType,
			long declaredSize) {
		if (inputStream == null) {
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn một tệp không rỗng");
		}
		if (declaredSize > MAX_FILE_SIZE) {
			throw tooLarge();
		}

		String safeFileName = safeOriginalFileName(originalFileName);
		String rawExtension = extensionOf(safeFileName);
		String mimeType = normalizedMimeType(contentType);
		if (!SUPPORTED_EXTENSIONS.contains(rawExtension)) {
			throw unsupported();
		}
		String fileType = normalizeFileType(rawExtension);
		if (!isAllowedMime(fileType, mimeType)) {
			throw unsupported();
		}

		Path tempPath = null;
		try {
			tempPath = Files.createTempFile("study-doc-", "." + fileType.toLowerCase(Locale.ROOT));
			long totalBytes = copyWithLimit(inputStream, tempPath);
			if (totalBytes == 0) {
				deleteQuietly(tempPath);
				throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn một tệp không rỗng");
			}
			String extractedText = extractAndValidateFile(tempPath, fileType);
			if (!isImageType(fileType) && extractedText.isBlank()) {
				deleteQuietly(tempPath);
				throw new DocumentUploadException(
						HttpStatus.UNPROCESSABLE_CONTENT,
						"NO_EXTRACTABLE_TEXT",
						"PDF".equals(fileType)
								? "PDF không có lớp văn bản để trích xuất. Hãy dùng PDF có văn bản hoặc nhập nội dung thủ công."
								: "Tệp TXT không có nội dung văn bản.");
			}
			return new TempExtractedDocument(safeFileName, fileType, mimeTypeFor(fileType), totalBytes, extractedText, tempPath);
		} catch (DocumentUploadException exception) {
			deleteQuietly(tempPath);
			throw exception;
		} catch (IOException exception) {
			deleteQuietly(tempPath);
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "FILE_READ_FAILED", "Không thể đọc tệp tải lên");
		} catch (RuntimeException exception) {
			deleteQuietly(tempPath);
			throw exception;
		}
	}

	private long copyWithLimit(InputStream inputStream, Path target) throws IOException {
		byte[] buffer = new byte[STREAM_BUFFER_SIZE];
		long total = 0;
		try (OutputStream outputStream = Files.newOutputStream(target)) {
			int read;
			while ((read = inputStream.read(buffer)) != -1) {
				total += read;
				if (total > MAX_FILE_SIZE) {
					throw tooLarge();
				}
				outputStream.write(buffer, 0, read);
			}
		}
		return total;
	}

	private String extractAndValidateFile(Path tempPath, String fileType) throws IOException {
		return switch (fileType) {
			case "PDF" -> extractPdf(tempPath);
			case "TXT" -> decodeUtf8Text(tempPath);
			case "PNG" -> {
				if (!hasPngSignature(readHeader(tempPath, 16))) {
					throw unsupported();
				}
				yield "";
			}
			case "JPG" -> {
				if (!hasJpegSignature(readHeader(tempPath, 16))) {
					throw unsupported();
				}
				yield "";
			}
			case "WEBP" -> {
				if (!hasWebpSignature(readHeader(tempPath, 16))) {
					throw unsupported();
				}
				yield "";
			}
			default -> throw unsupported();
		};
	}

	private String extractPdf(Path tempPath) throws IOException {
		if (!hasPdfSignature(readHeader(tempPath, PDF_HEADER_SCAN_BYTES))) {
			throw unsupported();
		}
		try (PDDocument document = Loader.loadPDF(tempPath.toFile())) {
			String text = new PDFTextStripper().getText(document);
			if (text != null && !text.isBlank()) {
				return text;
			}
			if (pdfOcrService != null) {
				String ocrText = pdfOcrService.extractText(document);
				if (ocrText != null && !ocrText.isBlank()) {
					return ocrText;
				}
			}
			return text == null ? "" : text;
		} catch (DocumentUploadException exception) {
			throw exception;
		} catch (IOException | RuntimeException exception) {
			throw new DocumentUploadException(
					HttpStatus.UNPROCESSABLE_CONTENT,
					"PDF_EXTRACTION_FAILED",
					"Không thể đọc hoặc trích xuất PDF. Hãy kiểm tra tệp hoặc dùng PDF có lớp văn bản.");
		}
	}

	private String decodeUtf8Text(Path tempPath) throws IOException {
		byte[] bytes = Files.readAllBytes(tempPath);
		try {
			String text = StandardCharsets.UTF_8.newDecoder()
					.onMalformedInput(CodingErrorAction.REPORT)
					.onUnmappableCharacter(CodingErrorAction.REPORT)
					.decode(ByteBuffer.wrap(bytes)).toString();
			if (!text.isEmpty() && text.charAt(0) == '\uFEFF') text = text.substring(1);
			if (text.codePoints().anyMatch(codePoint -> Character.isISOControl(codePoint)
					&& codePoint != '\n' && codePoint != '\r' && codePoint != '\t' && codePoint != '\f')) {
				throw unsupported();
			}
			return text;
		} catch (CharacterCodingException exception) {
			throw new DocumentUploadException(
					HttpStatus.UNPROCESSABLE_CONTENT,
					"INVALID_UTF8_TEXT",
					"Tệp TXT không được mã hóa UTF-8 hợp lệ.");
		}
	}

	private byte[] readHeader(Path tempPath, int maxBytes) throws IOException {
		try (InputStream inputStream = Files.newInputStream(tempPath)) {
			return inputStream.readNBytes(maxBytes);
		}
	}

	private boolean hasPdfSignature(byte[] header) {
		byte[] signature = "%PDF-".getBytes(StandardCharsets.US_ASCII);
		int scanLength = Math.min(header.length - signature.length + 1, PDF_HEADER_SCAN_BYTES);
		for (int offset = 0; offset < scanLength; offset++) {
			boolean matches = true;
			for (int index = 0; index < signature.length; index++) {
				if (header[offset + index] != signature[index]) { matches = false; break; }
			}
			if (matches) return true;
		}
		return false;
	}

	private boolean hasPngSignature(byte[] header) {
		if (header.length < PNG_SIGNATURE.length) return false;
		for (int i = 0; i < PNG_SIGNATURE.length; i++) {
			if (header[i] != PNG_SIGNATURE[i]) return false;
		}
		return true;
	}

	private boolean hasJpegSignature(byte[] header) {
		return header.length >= 3
				&& header[0] == (byte) 0xFF
				&& header[1] == (byte) 0xD8
				&& header[2] == (byte) 0xFF;
	}

	private boolean hasWebpSignature(byte[] header) {
		return header.length >= 12
				&& header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
				&& header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
	}

	private boolean isAllowedMime(String fileType, String mimeType) {
		if (mimeType.isEmpty() || mimeType.equals("application/octet-stream")) {
			return true;
		}
		return switch (fileType) {
			case "PDF" -> mimeType.equals("application/pdf");
			case "TXT" -> mimeType.equals("text/plain");
			case "PNG" -> mimeType.equals("image/png");
			case "JPG" -> mimeType.equals("image/jpeg") || mimeType.equals("image/jpg");
			case "WEBP" -> mimeType.equals("image/webp");
			default -> false;
		};
	}

	private String normalizeFileType(String rawExtension) {
		String upper = rawExtension.toUpperCase(Locale.ROOT);
		return "JPEG".equals(upper) ? "JPG" : upper;
	}

	private String safeOriginalFileName(String originalFileName) {
		if (originalFileName == null || originalFileName.isBlank()) throw unsupported();
		String normalized = originalFileName.replace('\\', '/');
		String baseName = normalized.substring(normalized.lastIndexOf('/') + 1)
				.replaceAll("[\\p{Cntrl}]", "_").trim();
		if (baseName.isBlank() || baseName.length() > 255) throw unsupported();
		return baseName;
	}

	private String extensionOf(String safeFileName) {
		int dot = safeFileName.lastIndexOf('.');
		return dot < 0 ? "" : safeFileName.substring(dot + 1).toLowerCase(Locale.ROOT);
	}

	private String normalizedMimeType(String mimeType) {
		return mimeType == null ? "" : mimeType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
	}

	private static void deleteQuietly(Path path) {
		if (path != null) {
			try {
				Files.deleteIfExists(path);
			} catch (IOException ignored) {
				// Best effort cleanup for temp file.
			}
		}
	}

	private DocumentUploadException unsupported() {
		return new DocumentUploadException(
				HttpStatus.UNSUPPORTED_MEDIA_TYPE,
				"UNSUPPORTED_FILE_TYPE",
				"Chỉ chấp nhận tệp PDF, TXT hoặc ảnh PNG/JPG/WEBP hợp lệ.");
	}

	private DocumentUploadException tooLarge() {
		return new DocumentUploadException(
				HttpStatus.CONTENT_TOO_LARGE,
				"FILE_TOO_LARGE",
				"Tệp vượt quá giới hạn 50 MB.");
	}

	public record ExtractedDocument(String originalFileName, String fileType, long fileSize, String text, byte[] bytes) {
	}

	public record TempExtractedDocument(
			String originalFileName,
			String fileType,
			String mimeType,
			long fileSize,
			String text,
			Path tempPath) implements AutoCloseable {
		@Override
		public void close() {
			deleteQuietly(tempPath);
		}
	}
}
