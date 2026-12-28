package vn.studyassistant.export.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
public class PdfExportService {
	private static final float MARGIN = 52;
	private static final float BODY_SIZE = 10.5f;
	private static final float LINE_HEIGHT = 15;
	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;

	public PdfExportService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
	}

	@Transactional(readOnly = true)
	public byte[] export(UUID userId, UUID quizId, String mode) {
		if (!"blank".equals(mode) && !"answer".equals(mode)) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chế độ xuất PDF không hợp lệ");
		}
		Quiz quiz;
		try {
			quiz = jdbcTemplate.queryForObject("""
					SELECT q.title, s.name AS subject_name
					FROM quizzes q JOIN subjects s ON s.id = q.subject_id
					WHERE q.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
					""", (rs, row) -> new Quiz(rs.getString("title"), rs.getString("subject_name")), quizId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bộ đề");
		}
		List<Question> questions = jdbcTemplate.query("""
				SELECT content, options::text AS options_json, correct_answer, explanation
				FROM questions WHERE quiz_id = ? ORDER BY order_index
				""", (rs, row) -> new Question(rs.getString("content"),
				readOptions(rs.getString("options_json")), rs.getString("correct_answer").trim(),
				rs.getString("explanation")), quizId);
		if (questions.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Bộ đề chưa có câu hỏi để xuất PDF");

		try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream();
				InputStream fontStream = getClass().getResourceAsStream("/fonts/NotoSans.ttf")) {
			if (fontStream == null) throw new IllegalStateException("Không tìm thấy font Noto Sans");
			PDType0Font font = PDType0Font.load(document, fontStream);
			Layout layout = new Layout(document, font);
			layout.heading(quiz.title());
			layout.paragraph("Môn học: " + quiz.subjectName(), BODY_SIZE, 8);
			layout.paragraph("Chế độ: " + ("answer".equals(mode) ? "Đề kèm đáp án" : "Đề trắng"), BODY_SIZE, 18);
			int index = 0;
			for (Question question : questions) {
				index++;
				List<String> block = new ArrayList<>();
				block.addAll(layout.wrap("Câu " + index + ". " + question.content(), BODY_SIZE));
				for (String key : List.of("A", "B", "C", "D")) {
					block.addAll(layout.wrap("    " + key + ". " + question.options().get(key), BODY_SIZE));
				}
				if ("answer".equals(mode)) {
					block.addAll(layout.wrap("Đáp án đúng: " + question.correctAnswer(), BODY_SIZE));
					block.addAll(layout.wrap("Giải thích: " + question.explanation(), BODY_SIZE));
				}
				layout.questionBlock(block);
			}
			layout.closePage();
			document.save(output);
			return output.toByteArray();
		} catch (IOException exception) {
			throw new IllegalStateException("Không thể tạo tệp PDF", exception);
		}
	}

	private Map<String, String> readOptions(String json) {
		try { return objectMapper.readValue(json, new TypeReference<>() { }); }
		catch (IOException exception) { throw new IllegalStateException("Không thể đọc lựa chọn của câu hỏi", exception); }
	}

	private record Quiz(String title, String subjectName) { }
	private record Question(String content, Map<String, String> options, String correctAnswer, String explanation) { }

	private static final class Layout {
		private final PDDocument document;
		private final PDType0Font font;
		private PDPage page;
		private PDPageContentStream stream;
		private float y;

		private Layout(PDDocument document, PDType0Font font) throws IOException {
			this.document = document;
			this.font = font;
			newPage();
		}

		private void heading(String value) throws IOException {
			paragraph(value, 18, 12);
		}

		private void paragraph(String value, float size, float after) throws IOException {
			List<String> lines = wrap(value, size);
			ensure(lines.size() * (size + 4) + after);
			stream.setFont(font, size);
			for (String line : lines) { draw(line, size); y -= size + 4; }
			y -= after;
		}

		private void questionBlock(List<String> lines) throws IOException {
			float height = lines.size() * LINE_HEIGHT + 14;
			if (height <= page.getMediaBox().getHeight() - 2 * MARGIN && y - height < MARGIN) newPage();
			stream.setFont(font, BODY_SIZE);
			for (String line : lines) {
				if (y < MARGIN + LINE_HEIGHT) newPage();
				draw(line, BODY_SIZE);
				y -= LINE_HEIGHT;
			}
		y -= 14;
		}

		private List<String> wrap(String text, float size) throws IOException {
			List<String> lines = new ArrayList<>();
			String supportedText = replaceUnsupportedGlyphs(text);
			String[] paragraphs = supportedText.split("\\R", -1);
			for (String paragraph : paragraphs) {
				StringBuilder line = new StringBuilder();
				for (String word : paragraph.split("\\s+")) {
					if (word.isEmpty()) continue;
					appendWord(word, line, lines, size);
				}
				if (!line.isEmpty()) lines.add(line.toString());
			}
			return lines;
		}

		private void appendWord(String word, StringBuilder line, List<String> lines, float size) throws IOException {
			float maxWidth = PDRectangle.A4.getWidth() - 2 * MARGIN;
			if (!line.isEmpty()) {
				String candidate = line + " " + word;
				if (font.getStringWidth(candidate) * size / 1000f <= maxWidth) {
					line.append(' ').append(word);
					return;
				}
				lines.add(line.toString());
				line.setLength(0);
			}

			int offset = 0;
			while (offset < word.length()) {
				int end = offset;
				float width = 0;
				while (end < word.length()) {
					int codePoint = word.codePointAt(end);
					String glyph = new String(Character.toChars(codePoint));
					float glyphWidth = font.getStringWidth(glyph) * size / 1000f;
					if (end > offset && width + glyphWidth > maxWidth) break;
					width += glyphWidth;
					end += Character.charCount(codePoint);
				}
				if (end == word.length()) {
					line.append(word, offset, end);
					return;
				}
				lines.add(word.substring(offset, end));
				offset = end;
			}
		}

		private String replaceUnsupportedGlyphs(String text) throws IOException {
			StringBuilder result = new StringBuilder();
			for (int offset = 0; offset < text.length();) {
				int codePoint = text.codePointAt(offset);
				offset += Character.charCount(codePoint);
				if (codePoint == '\n' || codePoint == '\r') {
					result.appendCodePoint(codePoint);
				} else if (Character.isISOControl(codePoint)) {
					result.append(' ');
				} else {
					result.appendCodePoint(font.hasGlyph(codePoint) ? codePoint : '?');
				}
			}
			return result.toString();
		}

		private void ensure(float height) throws IOException {
			if (y - height < MARGIN) newPage();
		}

		private void draw(String value, float size) throws IOException {
			stream.beginText();
			stream.setFont(font, size);
			stream.newLineAtOffset(MARGIN, y);
			stream.showText(value);
			stream.endText();
		}

		private void newPage() throws IOException {
			closePage();
			page = new PDPage(PDRectangle.A4);
			document.addPage(page);
			stream = new PDPageContentStream(document, page);
			y = page.getMediaBox().getHeight() - MARGIN;
		}

		private void closePage() throws IOException {
			if (stream != null) { stream.close(); stream = null; }
		}
	}
}
