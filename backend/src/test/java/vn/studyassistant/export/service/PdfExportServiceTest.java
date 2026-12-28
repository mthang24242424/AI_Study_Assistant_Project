package vn.studyassistant.export.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.fasterxml.jackson.databind.ObjectMapper;

class PdfExportServiceTest {

	@Test
	void preservesParagraphBreaksWrapsLongWordsAndFallsBackForUnsupportedGlyphs() throws Exception {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		when(jdbcTemplate.queryForObject(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), any(Object[].class)))
				.thenAnswer(invocation -> {
					RowMapper<?> mapper = invocation.getArgument(1);
					ResultSet resultSet = mock(ResultSet.class);
					when(resultSet.getString("title")).thenReturn("Tài liệu kiểm thử");
					when(resultSet.getString("subject_name")).thenReturn("Môn học");
					return mapper.mapRow(resultSet, 0);
				});
		when(jdbcTemplate.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), any(Object[].class)))
				.thenAnswer(invocation -> {
					RowMapper<?> mapper = invocation.getArgument(1);
					ResultSet resultSet = mock(ResultSet.class);
					when(resultSet.getString("content"))
							.thenReturn("Dòng thứ nhất\nDòng thứ hai " + "x".repeat(900) + " 🚀");
					when(resultSet.getString("options_json"))
							.thenReturn("{\"A\":\"Một\",\"B\":\"Hai\",\"C\":\"Ba\",\"D\":\"Bốn\"}");
					when(resultSet.getString("correct_answer")).thenReturn("A");
					when(resultSet.getString("explanation")).thenReturn("Giải thích");
					return List.of(mapper.mapRow(resultSet, 0));
				});
		PdfExportService service = new PdfExportService(jdbcTemplate, new ObjectMapper());

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), "blank");

		try (var document = Loader.loadPDF(pdf)) {
			String extractedText = new PDFTextStripper().getText(document);
			int firstParagraph = extractedText.indexOf("Dòng th? nh?t");
			int secondParagraph = extractedText.indexOf("Dòng th? hai");
			assertTrue(firstParagraph >= 0);
			assertTrue(secondParagraph > firstParagraph);
			assertTrue(extractedText.substring(firstParagraph, secondParagraph).contains("\n"));
			assertTrue(extractedText.chars().filter(character -> character == 'x').count() >= 900);
			assertTrue(extractedText.contains("?"));
			assertFalse(extractedText.contains("🚀"));
		}
	}
}
