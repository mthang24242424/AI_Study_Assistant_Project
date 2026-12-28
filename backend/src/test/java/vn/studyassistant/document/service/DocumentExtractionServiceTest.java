package vn.studyassistant.document.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

class DocumentExtractionServiceTest {

	private final DocumentExtractionService extractionService = new DocumentExtractionService();

	@Test
	void extractsUtf8TextAndReducesPathToSafeDisplayName() {
		MockMultipartFile file = new MockMultipartFile(
				"file", "..\\private\\notes.txt", "text/plain; charset=UTF-8", "Xin chào học tập".getBytes(StandardCharsets.UTF_8));

		var result = extractionService.validateAndExtract(file);

		assertEquals("notes.txt", result.originalFileName());
		assertEquals("TXT", result.fileType());
		assertEquals("Xin chào học tập", result.text());
	}

	@Test
	void rejectsAnExtensionAndContentSignatureMismatch() {
		MockMultipartFile file = new MockMultipartFile(
				"file", "spoof.pdf", "application/pdf", "not a PDF".getBytes(StandardCharsets.UTF_8));

		DocumentUploadException exception = assertThrows(
				DocumentUploadException.class,
				() -> extractionService.validateAndExtract(file));

		assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, exception.getStatus());
	}

	@Test
	void rejectsInvalidUtf8AndOversizedContent() {
		MockMultipartFile invalidUtf8 = new MockMultipartFile("file", "bad.txt", "text/plain", new byte[] {(byte) 0xc3, 0x28});
		DocumentUploadException encodingException = assertThrows(
				DocumentUploadException.class,
				() -> extractionService.validateAndExtract(invalidUtf8));
		assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, encodingException.getStatus());

		MockMultipartFile oversized = new MockMultipartFile(
				"file", "large.txt", "text/plain", new byte[(int) DocumentExtractionService.MAX_FILE_SIZE + 1]);
		DocumentUploadException sizeException = assertThrows(
				DocumentUploadException.class,
				() -> extractionService.validateAndExtract(oversized));
		assertEquals(HttpStatus.CONTENT_TOO_LARGE, sizeException.getStatus());
	}

	@Test
	void acceptsFileAtTheTenMegabyteLimit() {
		byte[] content = new byte[(int) DocumentExtractionService.MAX_FILE_SIZE];
		Arrays.fill(content, (byte) ' ');
		content[0] = 'A';
		MockMultipartFile file = new MockMultipartFile("file", "limit.txt", "text/plain", content);

		var extracted = extractionService.validateAndExtract(file);

		assertEquals(DocumentExtractionService.MAX_FILE_SIZE, extracted.fileSize());
	}

	@Test
	void extractsTextFromPdfAndRejectsAValidScannedPdfWithoutText() throws Exception {
		byte[] textPdf;
		try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			PDPage page = new PDPage();
			document.addPage(page);
			try (PDPageContentStream content = new PDPageContentStream(document, page)) {
				content.beginText();
				content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
				content.newLineAtOffset(40, 700);
				content.showText("Readable PDF text");
				content.endText();
			}
			document.save(output);
			textPdf = output.toByteArray();
		}

		var extracted = extractionService.validateAndExtract(new MockMultipartFile("file", "notes.pdf", "application/pdf", textPdf));
		assertEquals("Readable PDF text", extracted.text().trim());

		byte[] scannedPdf;
		try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			document.addPage(new PDPage());
			document.save(output);
			scannedPdf = output.toByteArray();
		}
		DocumentUploadException exception = assertThrows(
				DocumentUploadException.class,
				() -> extractionService.validateAndExtract(new MockMultipartFile("file", "scan.pdf", "application/pdf", scannedPdf)));
		assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception.getStatus());
		assertEquals("NO_EXTRACTABLE_TEXT", exception.getCode());

		PdfOcrService ocrService = Mockito.mock(PdfOcrService.class);
		Mockito.when(ocrService.extractText(Mockito.any(PDDocument.class))).thenReturn("Nội dung đọc từ ảnh scan");
		DocumentExtractionService ocrExtractionService = new DocumentExtractionService(ocrService);
		var ocrResult = ocrExtractionService.validateAndExtract(
				new MockMultipartFile("file", "scan.pdf", "application/pdf", scannedPdf));
		assertEquals("Nội dung đọc từ ảnh scan", ocrResult.text());
	}
}
