package vn.studyassistant.document.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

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
	private static final int PDF_HEADER_SCAN_BYTES = 1024;

	private final PdfOcrService pdfOcrService;

	public DocumentExtractionService() {
		this(null);
	}

	@Autowired
	public DocumentExtractionService(@Autowired(required = false) PdfOcrService pdfOcrService) {
		this.pdfOcrService = pdfOcrService;
	}

	public ExtractedDocument validateAndExtract(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn một tệp không rỗng");
		}
		if (file.getSize() > MAX_FILE_SIZE) {
			throw tooLarge();
		}

		String safeFileName = safeOriginalFileName(file.getOriginalFilename());
		String extension = extensionOf(safeFileName);
		String mimeType = normalizedMimeType(file.getContentType());
		if (!extension.equals("pdf") && !extension.equals("txt")) {
			throw unsupported();
		}
		if (extension.equals("pdf") && !mimeType.equals("application/pdf") && !mimeType.equals("application/octet-stream")) {
			throw unsupported();
		}
		if (extension.equals("txt") && !mimeType.equals("text/plain") && !mimeType.equals("application/octet-stream")) {
			throw unsupported();
		}

		final byte[] bytes;
		try {
			bytes = file.getBytes();
		} catch (IOException exception) {
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "FILE_READ_FAILED", "Không thể đọc tệp tải lên");
		}
		if (bytes.length == 0) {
			throw new DocumentUploadException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Vui lòng chọn một tệp không rỗng");
		}
		if (bytes.length > MAX_FILE_SIZE) {
			throw tooLarge();
		}

		String extractedText = extension.equals("pdf") ? extractPdf(bytes) : decodeUtf8Text(bytes);
		if (extractedText.isBlank()) {
			throw new DocumentUploadException(
					HttpStatus.UNPROCESSABLE_CONTENT,
					"NO_EXTRACTABLE_TEXT",
					extension.equals("pdf")
							? "PDF không có lớp văn bản để trích xuất. Hãy dùng PDF có văn bản hoặc nhập nội dung thủ công."
							: "Tệp TXT không có nội dung văn bản.");
		}
		return new ExtractedDocument(safeFileName, extension.toUpperCase(Locale.ROOT), bytes.length, extractedText, bytes);
	}

	private String extractPdf(byte[] bytes) {
		if (!hasPdfSignature(bytes)) throw unsupported();
		try (PDDocument document = Loader.loadPDF(bytes)) {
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

	private String decodeUtf8Text(byte[] bytes) {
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

	private boolean hasPdfSignature(byte[] bytes) {
		byte[] signature = "%PDF-".getBytes(StandardCharsets.US_ASCII);
		int scanLength = Math.min(bytes.length - signature.length + 1, PDF_HEADER_SCAN_BYTES);
		for (int offset = 0; offset < scanLength; offset++) {
			boolean matches = true;
			for (int index = 0; index < signature.length; index++) {
				if (bytes[offset + index] != signature[index]) { matches = false; break; }
			}
			if (matches) return true;
		}
		return false;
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

	private DocumentUploadException unsupported() {
		return new DocumentUploadException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_FILE_TYPE", "Chỉ chấp nhận tệp PDF hoặc TXT hợp lệ.");
	}

	private DocumentUploadException tooLarge() {
		return new DocumentUploadException(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "Tệp vượt quá giới hạn 10 MB.");
	}

	public record ExtractedDocument(String originalFileName, String fileType, long fileSize, String text, byte[] bytes) {
	}
}
