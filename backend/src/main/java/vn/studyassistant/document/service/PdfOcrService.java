package vn.studyassistant.document.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import vn.studyassistant.aigeneration.service.GeminiClient;
import vn.studyassistant.aigeneration.service.GeminiException;

@Service
@ConditionalOnProperty(name = "app.ocr.enabled", havingValue = "true")
public class PdfOcrService {

	private static final Logger logger = LoggerFactory.getLogger(PdfOcrService.class);
	private static final int BATCH_SIZE = 3;
	private static final int MAX_OCR_PAGES = 9;
	private static final int TARGET_TEXT_CHARS = 12_000;
	private static final float OCR_DPI = 120f;

	private final GeminiClient geminiClient;

	public PdfOcrService(GeminiClient geminiClient) {
		this.geminiClient = geminiClient;
	}

	public String extractText(PDDocument document) {
		int totalPages = document.getNumberOfPages();
		if (totalPages == 0) {
			return "";
		}
		if (!geminiClient.isConfigured()) {
			throw new DocumentUploadException(
					HttpStatus.UNPROCESSABLE_CONTENT,
					"NO_EXTRACTABLE_TEXT",
					"PDF này là dạng ảnh scan và chưa cấu hình GEMINI_API_KEY trong .env để OCR.");
		}

		int startPage = 0;
		int endExclusive = Math.min(totalPages, MAX_OCR_PAGES);

		PDFRenderer renderer = new PDFRenderer(document);
		StringBuilder combined = new StringBuilder();
		try {
			for (int batchStart = startPage; batchStart < endExclusive; batchStart += BATCH_SIZE) {
				int batchEnd = Math.min(endExclusive, batchStart + BATCH_SIZE);
				List<byte[]> jpegPages = new ArrayList<>(batchEnd - batchStart);
				for (int pageIndex = batchStart; pageIndex < batchEnd; pageIndex++) {
					BufferedImage image = renderer.renderImageWithDPI(pageIndex, OCR_DPI, ImageType.RGB);
					try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
						ImageIO.write(image, "jpg", out);
						jpegPages.add(out.toByteArray());
					}
				}
				String chunk = geminiClient.extractTextFromImages(jpegPages);
				if (chunk != null && !chunk.isBlank()) {
					if (!combined.isEmpty()) combined.append("\n\n");
					combined.append(chunk.strip());
				}
				if (combined.length() >= TARGET_TEXT_CHARS) {
					break;
				}
			}
			return combined.toString();
		} catch (GeminiException exception) {
			if (!combined.isEmpty()) {
				logger.warn("Partial OCR succeeded ({} chars) before error: {}", combined.length(), exception.getMessage());
				return combined.toString();
			}
			throw new DocumentUploadException(
					HttpStatus.UNPROCESSABLE_CONTENT,
					"OCR_FAILED",
					exception.getMessage());
		} catch (IOException | RuntimeException exception) {
			logger.warn("Scanned PDF rendering failed: {}", exception.getMessage());
			return combined.toString();
		}
	}
}
