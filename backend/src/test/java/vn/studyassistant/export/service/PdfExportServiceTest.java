package vn.studyassistant.export.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.export.dto.PdfExportRequest;

class PdfExportServiceTest {

	private record MockQuestion(String content, String optionsJson, String correctAnswer, String explanation,
			String sourceReference) { }

	private PdfExportService createService(String title, String subjectName, String difficulty,
			List<MockQuestion> questions) {
		JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
		when(jdbcTemplate.queryForObject(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
				any(Object[].class)))
				.thenAnswer(invocation -> {
					RowMapper<?> mapper = invocation.getArgument(1);
					ResultSet resultSet = mock(ResultSet.class);
					when(resultSet.getString("title")).thenReturn(title);
					when(resultSet.getString("subject_name")).thenReturn(subjectName);
					when(resultSet.getString("difficulty")).thenReturn(difficulty);
					return mapper.mapRow(resultSet, 0);
				});
		when(jdbcTemplate.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(),
				any(Object[].class)))
				.thenAnswer(invocation -> {
					RowMapper<?> mapper = invocation.getArgument(1);
					List<Object> mapped = new ArrayList<>();
					for (int i = 0; i < questions.size(); i++) {
						MockQuestion question = questions.get(i);
						ResultSet resultSet = mock(ResultSet.class);
						when(resultSet.getString("content")).thenReturn(question.content());
						when(resultSet.getString("options_json")).thenReturn(question.optionsJson());
						when(resultSet.getString("correct_answer")).thenReturn(question.correctAnswer());
						when(resultSet.getString("explanation")).thenReturn(question.explanation());
						when(resultSet.getString("source_reference")).thenReturn(question.sourceReference());
						mapped.add(mapper.mapRow(resultSet, i));
					}
					return mapped;
				});
		return new PdfExportService(jdbcTemplate, new ObjectMapper());
	}

	@Test
	void preservesParagraphBreaksWrapsLongWordsAndFallsBackForUnsupportedGlyphs() throws Exception {
		PdfExportService service = createService(
				"Tài liệu kiểm thử",
				"Môn học",
				"MEDIUM",
				List.of(new MockQuestion(
						"Dòng thứ nhất\nDòng thứ hai " + "x".repeat(900) + " 🚀",
						"{\"A\":\"Một\",\"B\":\"Hai\",\"C\":\"Ba\",\"D\":\"Bốn\"}",
						"A",
						"Giải thích chi tiết",
						null)));

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), "blank");

		try (var document = Loader.loadPDF(pdf)) {
			String extractedText = new PDFTextStripper().getText(document);
			int firstParagraph = extractedText.indexOf("Dòng thứ nhất");
			int secondParagraph = extractedText.indexOf("Dòng thứ hai");
			assertTrue(firstParagraph >= 0, () -> "Missing exact Vietnamese text in:\n" + extractedText);
			assertTrue(secondParagraph > firstParagraph);
			assertTrue(extractedText.substring(firstParagraph, secondParagraph).contains("\n"));
			assertTrue(extractedText.chars().filter(character -> character == 'x').count() >= 900);
			assertTrue(extractedText.contains("?"));
			assertFalse(extractedText.contains("🚀"));
		}
	}

	@Test
	void rendersFullVietnameseAlphabetAndNormalizedDiacriticsWithoutCorruption() throws Exception {
		// Include NFD-decomposed Vietnamese text: "Sinh ho\u0323c" and "Ho\u0323c ta\u0323\u0302p"
		PdfExportService service = createService(
				"Ôn tập: Sinh học 10 - Ho\u0323c ta\u0323\u0302p",
				"Sinh ho\u0323c 10",
				"EASY",
				List.of(new MockQuestion(
						"Loại phản ứng nào trong tế bào cần tiêu tốn năng lượng và hình thành các liên kết hóa học phức tạp từ các chất đơn giản?",
						"{\"A\":\"Phản ứng dị hoá\",\"B\":\"Phản ứng phân giải\",\"C\":\"Phản ứng đồng hoá\",\"D\":\"Phản ứng thuỷ phân\"}",
						"C",
						"Phản ứng đồng hoá giúp tăng tốc độ tổng hợp và lũy thừa sinh khối.",
						"SGK Sinh học 10 - Chương chuyển hoá vật chất")));

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), "answer");

		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("Ôn tập: Sinh học 10 - Học tập"));
			assertTrue(text.contains("Môn học: Sinh học 10"));
			assertTrue(text.contains("Chế độ: Đề kèm đáp án"));
			assertTrue(text.contains("Loại phản ứng nào trong tế bào cần tiêu tốn năng lượng"));
			assertTrue(text.contains("phức tạp từ các chất đơn giản?"));
			assertTrue(text.contains("Phản ứng dị hoá"));
			assertTrue(text.contains("Phản ứng phân giải"));
			assertTrue(text.contains("Phản ứng đồng hoá"));
			assertTrue(text.contains("Phản ứng thuỷ phân"));
			assertTrue(text.contains("tốc độ tổng hợp và lũy thừa sinh khối."));
			// Only legitimate question mark should appear, never corrupted replacement inside words
			assertFalse(text.contains("t?p"));
			assertFalse(text.contains("h?c"));
			assertFalse(text.contains("ph?n"));
			assertFalse(text.contains("đ?ng"));
		}
	}

	@Test
	void blankModeHidesAnswersAndShowsStudentInfoStrip() throws Exception {
		PdfExportService service = createService(
				"Đề kiểm tra Sinh học",
				"Sinh học 10",
				"HARD",
				List.of(new MockQuestion(
						"Pha sáng của quá trình quang hợp diễn ra ở đâu?",
						"{\"A\":\"Chất nền\",\"B\":\"Màng thylakoid\",\"C\":\"Màng ngoài\",\"D\":\"Màng trong\"}",
						"B",
						"Giải thích bí mật chỉ dành cho chế độ đáp án.",
						"Trang 42")));

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), "blank");

		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document);
			assertTrue(text.contains("Đề trắng"));
			assertTrue(text.contains("Họ và tên:"));
			assertTrue(text.contains("Pha sáng của quá trình quang hợp diễn ra ở đâu?"));
			assertTrue(text.contains("Chất nền"));
			assertTrue(text.contains("Màng thylakoid"));
			assertTrue(text.contains("Trang 1 / 1"));
			assertFalse(text.contains("Đáp án đúng"));
			assertFalse(text.contains("Giải thích bí mật"));
			assertFalse(text.contains("Bảng đáp án nhanh"));
		}
	}

	@Test
	void answerModeIncludesCorrectAnswerExplanationSourceAndAnswerKeyTable() throws Exception {
		PdfExportService service = createService(
				"Đề ôn tập enzym",
				"Sinh học 10",
				"MEDIUM",
				List.of(new MockQuestion(
						"Bản chất xúc tác sinh học của enzyme thể hiện qua đặc điểm nào?",
						"{\"A\":\"Tăng năng lượng hoạt hoá\",\"B\":\"Tự tiêu hao sau phản ứng\",\"C\":\"Giảm năng lượng hoạt hoá\",\"D\":\"Đổi cân bằng hoá học\"}",
						"C",
						"Enzyme làm giảm năng lượng hoạt hoá để tăng tốc độ phản ứng.",
						"Chương 3 - Enzyme")));

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), "answer");

		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document);
			assertTrue(text.contains("Đề kèm đáp án"));
			assertTrue(text.contains("Đáp án đúng: C"));
			assertTrue(text.contains("Giải thích:"));
			assertTrue(text.contains("Tham chiếu:"));
			assertTrue(text.contains("Chương 3 - Enzyme"));
			assertTrue(text.contains("Bảng đáp án nhanh"));
			assertFalse(text.contains("Họ và tên:"));
		}
	}

	@Test
	void paginatesMultiPageQuizWithAccuratePageNumbers() throws Exception {
		List<MockQuestion> questions = new ArrayList<>();
		for (int i = 1; i <= 15; i++) {
			questions.add(new MockQuestion(
					"Câu hỏi sinh học số " + i + " về quá trình chuyển hoá vật chất và năng lượng trong tế bào nhân thực diễn ra như thế nào?",
					"{\"A\":\"Phương án thứ nhất với nội dung giải thích đầy đủ cho câu " + i + "\","
							+ "\"B\":\"Phương án thứ hai với nội dung giải thích đầy đủ cho câu " + i + "\","
							+ "\"C\":\"Phương án thứ ba với nội dung giải thích đầy đủ cho câu " + i + "\","
							+ "\"D\":\"Phương án thứ tư với nội dung giải thích đầy đủ cho câu " + i + "\"}",
					List.of("A", "B", "C", "D").get((i - 1) % 4),
					"Giải thích chi tiết cho câu " + i + " giúp học sinh hiểu rõ cơ chế sinh học và tránh nhầm lẫn.",
					"SGK Sinh học 10 - Bài " + i));
		}
		PdfExportService service = createService(
				"Ôn tập: sgk-sinh-hoc-lop-10-1762705900647268688753",
				"Sinh học 10",
				"MEDIUM",
				questions);

		for (String mode : List.of("blank", "answer")) {
			byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), mode);
			try (var document = Loader.loadPDF(pdf)) {
				int pageCount = document.getNumberOfPages();
				assertTrue(pageCount >= 2, "Expected >= 2 pages for mode=" + mode + " but got " + pageCount);
				String text = new PDFTextStripper().getText(document);
				for (int i = 1; i <= 15; i++) {
					assertTrue(text.contains("Câu " + i + "."), "Missing Câu " + i + " in mode=" + mode);
				}
				for (int p = 1; p <= pageCount; p++) {
					assertTrue(text.contains("Trang " + p + " / " + pageCount),
							"Missing footer Trang " + p + " / " + pageCount + " in mode=" + mode);
				}
			}
		}
	}

	@Test
	void rejectsInvalidModeAndEmptyQuiz() {
		PdfExportService emptyService = createService("Đề rỗng", "Toán", "EASY", List.of());

		ResponseStatusException badMode = assertThrows(ResponseStatusException.class,
				() -> emptyService.export(UUID.randomUUID(), UUID.randomUUID(), "invalid"));
		assertEquals(HttpStatus.BAD_REQUEST, badMode.getStatusCode());

		ResponseStatusException emptyQuiz = assertThrows(ResponseStatusException.class,
				() -> emptyService.export(UUID.randomUUID(), UUID.randomUUID(), "blank"));
		assertEquals(HttpStatus.CONFLICT, emptyQuiz.getStatusCode());
	}

	@Test
	void customizesHeaderSubtitleDurationThemeFontScaleAndTwoColumnWrappedOptions() throws Exception {
		PdfExportService service = createService(
				"Tiêu đề gốc",
				"Sinh học 10",
				"MEDIUM",
				List.of(new MockQuestion(
						"Chọn phát biểu đúng về quá trình chuyển hoá vật chất trong tế bào:",
						"{\"A\":\"Đây là một phương án khá dài để kiểm tra tự động xuống dòng trong lưới hai cột cân đối\","
								+ "\"B\":\"Đây là phương án thứ hai cũng khá dài để đảm bảo không bị chồng lấn hay cắt chữ\","
								+ "\"C\":\"Phương án C ngắn gọn\","
								+ "\"D\":\"Phương án D ngắn gọn\"}",
						"A",
						"Giải thích kiểm thử",
						"Bài 13")));

		PdfExportRequest request = new PdfExportRequest(
				"blank",
				"Kiểm tra giữa kì I - Sinh học 10",
				"Trường THPT Chuyên - Năm học 2026-2027",
				"Sinh học nâng cao",
				45,
				false,
				"TWO_COLUMN",
				"LARGE",
				"MONOCHROME",
				true,
				true,
				true,
				false,
				null,
				null,
				null,
				null,
				null,
				null,
				null,
				null, null, null, null, null, null, null, null,
				null, null, null, null, null, null);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);

		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("Kiểm tra giữa kì I - Sinh học 10"));
			assertTrue(text.contains("Trường THPT Chuyên - Năm học 2026-2027"));
			assertTrue(text.contains("Môn học: Sinh học nâng cao"));
			assertTrue(text.contains("Thời gian gợi ý: 45 phút"));
			// In TWO_COLUMN mode, PDFTextStripper reads across both columns line by line
			assertTrue(text.contains("lưới hai"), () -> "Text:\n" + text);
			assertTrue(text.contains("cột cân đối"), () -> "Text:\n" + text);
			assertTrue(text.contains("chồng lấn"), () -> "Text:\n" + text);
			assertTrue(text.contains("hay cắt"), () -> "Text:\n" + text);
			assertTrue(text.contains("chữ"), () -> "Text:\n" + text);
			assertTrue(text.contains("C. Phương án C ngắn gọn"), () -> "Text:\n" + text);
			assertTrue(text.contains("D. Phương án D ngắn gọn"), () -> "Text:\n" + text);
			assertFalse(text.contains("Họ và tên:"));
			assertFalse(text.contains("Trang 1 /"));
		}
	}

	@Test
	void customizesAnswerModeTogglesAndQuestionOverrides() throws Exception {
		PdfExportService service = createService(
				"Đề gốc",
				"Sinh học 10",
				"EASY",
				List.of(new MockQuestion(
						"Câu hỏi gốc không được xuất",
						"{\"A\":\"A\",\"B\":\"B\",\"C\":\"C\",\"D\":\"D\"}",
						"A",
						"Giải thích gốc",
						"Nguồn gốc")));

		List<PdfExportRequest.QuestionOverride> overrides = List.of(
				new PdfExportRequest.QuestionOverride(
						"Câu hỏi tùy chỉnh đứng đầu",
						Map.of("A", "Đáp án một", "B", "Đáp án hai", "C", "Đáp án ba", "D", "Đáp án bốn"),
						"B",
						"Giải thích bí mật đã tắt",
						"Trang 99"),
				new PdfExportRequest.QuestionOverride(
						"Câu hỏi tùy chỉnh đứng thứ hai",
						Map.of("A", "Một", "B", "Hai", "C", "Ba", "D", "Bốn"),
						"D",
						"Giải thích thứ hai",
						"Trang 100"));

		PdfExportRequest request = new PdfExportRequest(
				"answer",
				"Đề đáp án tùy chỉnh",
				null,
				null,
				null,
				true,
				"SINGLE",
				"MEDIUM",
				"EMERALD",
				false,
				false,
				false,
				true,
				null,
				null,
				null,
				null,
				null,
				null,
				overrides,
				null, null, null, null, null, null, null, null,
				null, null, null, null, null, null);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);

		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("Đề đáp án tùy chỉnh"));
			assertTrue(text.contains("Họ và tên:"));
			assertTrue(text.contains("Câu 1. Câu hỏi tùy chỉnh đứng đầu"));
			assertTrue(text.contains("Câu 2. Câu hỏi tùy chỉnh đứng thứ hai"));
			assertFalse(text.contains("Câu hỏi gốc không được xuất"));
			assertFalse(text.contains("Giải thích bí mật đã tắt"));
			assertFalse(text.contains("Tham chiếu:"));
			assertFalse(text.contains("Bảng đáp án nhanh"));
			assertTrue(text.contains("Trang 1 / 1"));
		}
	}

	@Test
	void rejectsEmptyOrInvalidQuestionOverrides() {
		PdfExportService service = createService("Đề test", "Sinh", "EASY", List.of());

		PdfExportRequest emptyQuestions = new PdfExportRequest(
				"blank", null, null, null, null, null, null, null, null, null, null, null, null,
				null, null, null, null, null, null, List.of(),
				null, null, null, null, null, null, null, null,
				null, null, null, null, null, null);
		ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
				() -> service.export(UUID.randomUUID(), UUID.randomUUID(), emptyQuestions));
		assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

		PdfExportRequest missingOption = new PdfExportRequest(
				"blank", null, null, null, null, null, null, null, null, null, null, null, null,
				null, null, null, null, null, null,
				List.of(new PdfExportRequest.QuestionOverride(
						"Câu thiếu phương án",
						Map.of("A", "1", "B", "2", "C", "3"),
						"A",
						"Giải thích",
						null)),
				null, null, null, null, null, null, null, null,
				null, null, null, null, null, null);
		ResponseStatusException badOptions = assertThrows(ResponseStatusException.class,
				() -> service.export(UUID.randomUUID(), UUID.randomUUID(), missingOption));
		assertEquals(HttpStatus.BAD_REQUEST, badOptions.getStatusCode());
	}

	@Test
	void supportsCustomizingAndClearingAllBoilerplateLabels() throws Exception {
		PdfExportService service = createService(
				"Đề gốc",
				"Sinh học 10",
				"MEDIUM",
				List.of(new MockQuestion(
						"Nội dung câu kiểm thử?",
						"{\"A\":\"Một\",\"B\":\"Hai\",\"C\":\"Ba\",\"D\":\"Bốn\"}",
						"B",
						"Giải thích ngắn",
						"Trang 12")));

		PdfExportRequest customRequest = new PdfExportRequest(
				"answer",
				"Đề kiểm tra 15 phút",
				null,
				null,
				null,
				true,
				"AUTO",
				"MEDIUM",
				"INDIGO",
				true,
				true,
				true,
				true,
				"SỞ GD&ĐT HÀ NỘI · KIỂM TRA 15 PHÚT",
				"Học phần: Sinh học đại cương · Mã đề: 101",
				"Họ tên SV: ............\nMSSV: ............",
				"Bài",
				"Đáp án chấm nhanh",
				"Khoa Sinh học - Lưu hành nội bộ",
				null,
				null, null, null, null, null, null, null, null,
				null, null, null, null, null, null);

		byte[] customPdf = service.export(UUID.randomUUID(), UUID.randomUUID(), customRequest);
		try (var document = Loader.loadPDF(customPdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("SỞ GD&ĐT HÀ NỘI · KIỂM TRA 15 PHÚT"));
			assertTrue(text.contains("Học phần: Sinh học đại cương · Mã đề: 101"));
			assertTrue(text.contains("Họ tên SV: ............"));
			assertTrue(text.contains("MSSV: ............"));
			assertTrue(text.contains("Bài 1. Nội dung câu kiểm thử?"));
			assertTrue(text.contains("Đáp án chấm nhanh"));
			assertTrue(text.contains("Bài 1: B"));
			assertTrue(text.contains("Khoa Sinh học - Lưu hành nội bộ"));
			assertFalse(text.contains("ĐỀ KIỂM TRA TRẮC NGHIỆM"));
			assertFalse(text.contains("Họ và tên:"));
			assertFalse(text.contains("Bảng đáp án nhanh"));
		}

		PdfExportRequest clearedRequest = new PdfExportRequest(
				"blank",
				"Đề tối giản",
				null,
				null,
				null,
				true,
				"AUTO",
				"MEDIUM",
				"INDIGO",
				true,
				true,
				true,
				true,
				"",
				"",
				"",
				"Câu",
				"",
				"",
				null,
				null, null, null, null, null, null, null, null,
				null, null, null, null, null, null);

		byte[] clearedPdf = service.export(UUID.randomUUID(), UUID.randomUUID(), clearedRequest);
		try (var document = Loader.loadPDF(clearedPdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("Đề tối giản"));
			assertFalse(text.contains("ĐỀ KIỂM TRA TRẮC NGHIỆM"));
			assertFalse(text.contains("Môn học:"));
			assertFalse(text.contains("Họ và tên:"));
			assertTrue(text.contains("Trang 1 / 1"));
		}
	}

	@Test
	void rendersRichTextFormattingWithoutRawTagsAndPreservesPlainMode() throws Exception {
		PdfExportService service = createService(
				"Đề hoá sinh",
				"Sinh học 10",
				"EASY",
				List.of(new MockQuestion(
						"Phản ứng tạo <b>CO<sub>2</sub></b>, <i>H<sub>2</sub>O</i>, <u>năng lượng</u> 10<sup>6</sup> và pH &lt; 7",
						"{\"A\":\"CO<sub>2</sub>\",\"B\":\"O<sub>2</sub>\",\"C\":\"H<sub>2</sub>\",\"D\":\"N<sub>2</sub>\"}",
						"A",
						"Giải thích có <b>in đậm</b> và <i>in nghiêng</i>.",
						"Trang 10")));

		PdfExportRequest richRequest = new PdfExportRequest(
				"answer", null, null, null, null, null, null, null, null, null, null, null, null,
				null, null, null, null, null, null, null,
				true, 10.5f, 1.4f, "LEFT", "NORMAL", "CARD", true, true,
				null, null, null, null, null, null);
		try (var document = Loader.loadPDF(service.export(UUID.randomUUID(), UUID.randomUUID(), richRequest))) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("CO2"), () -> text);
			assertTrue(text.contains("H2O"), () -> text);
			assertTrue(text.contains("năng lượng"), () -> text);
			assertTrue(text.contains("106"), () -> text);
			assertTrue(text.contains("pH < 7"), () -> text);
			assertFalse(text.contains("<b>"));
			assertFalse(text.contains("<sub>"));
			assertFalse(text.contains("<i>"));
			assertFalse(text.contains("<u>"));
			assertFalse(text.contains("<sup>"));
			assertFalse(text.contains("&lt;"));
		}

		PdfExportService plainService = createService(
				"Đề literal",
				"Tin học",
				"EASY",
				List.of(new MockQuestion(
						"Công thức <b>literal</b>",
						"{\"A\":\"1\",\"B\":\"2\",\"C\":\"3\",\"D\":\"4\"}",
						"A",
						"Ok",
						null)));
		PdfExportRequest plainRequest = PdfExportRequest.defaults("blank");
		try (var document = Loader.loadPDF(plainService.export(UUID.randomUUID(), UUID.randomUUID(), plainRequest))) {
			String text = new PDFTextStripper().getText(document);
			assertTrue(text.contains("<b>literal</b>"), () -> text);
		}
	}

	@Test
	void supportsWordLayoutOptionsCenterAlignUnderlineHeaderMarginsAndFontSize() throws Exception {
		PdfExportService service = createService(
				"Đề kiểm tra học kì",
				"Sinh học 10",
				"HARD",
				List.of(new MockQuestion(
						"Quá trình quang hợp diễn ra ở bào quan nào?",
						"{\"A\":\"Lục lạp\",\"B\":\"Ti thể\",\"C\":\"Ribosome\",\"D\":\"Nhân tế bào\"}",
						"A",
						"Lục lạp là bào quan thực hiện quang hợp ở thực vật.",
						"Bài 16")));

		PdfExportRequest request = new PdfExportRequest(
				"blank", null, "Trường THPT Chuyên", null, 30, true,
				"TWO_COLUMN", "MEDIUM", "INDIGO", true, true, true, true,
				null, null, null, null, null, null, null,
				true, 12f, 1.6f, "CENTER", "WIDE", "UNDERLINE", false, false,
				null, null, null, null, null, null);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);
		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("Đề kiểm tra học kì"));
			assertTrue(text.contains("Trường THPT Chuyên"));
			assertTrue(text.contains("Quá trình quang hợp diễn ra ở bào quan nào?"));
			assertTrue(text.contains("Trang 1 / 1"));
		}
	}

	@Test
	void supportsIndependentPerBlockAlignment() throws Exception {
		PdfExportService service = createService(
				"Tiêu đề gốc",
				"Sinh học 10",
				"MEDIUM",
				List.of(new MockQuestion(
						"Câu hỏi gốc",
						"{\"A\":\"1\",\"B\":\"2\",\"C\":\"3\",\"D\":\"4\"}",
						"A",
						"Giải thích",
						"Bài 1")));

		List<PdfExportRequest.QuestionOverride> overrides = List.of(
				new PdfExportRequest.QuestionOverride(
						"Câu hỏi căn giữa",
						Map.of("A", "Một", "B", "Hai", "C", "Ba", "D", "Bốn"),
						"B",
						"Giải thích câu 1",
						"Trang 1",
						"CENTER"),
				new PdfExportRequest.QuestionOverride(
						"Câu hỏi căn trái",
						Map.of("A", "Một", "B", "Hai", "C", "Ba", "D", "Bốn"),
						"C",
						"Giải thích câu 2",
						"Trang 2",
						"LEFT"));

		PdfExportRequest request = new PdfExportRequest(
				"answer",
				"Tiêu đề căn giữa",
				"Phụ đề căn phải",
				"Sinh học 10",
				30,
				true,
				"AUTO",
				"MEDIUM",
				"INDIGO",
				true,
				true,
				true,
				true,
				"NHÃN CĂN TRÁI",
				"Thông tin căn trái",
				"Họ tên căn giữa: ........",
				"Câu",
				"Bảng đáp án căn giữa",
				"Chân trang",
				overrides,
				true,
				10.5f,
				1.4f,
				"LEFT",
				"NORMAL",
				"CARD",
				true,
				true,
				"LEFT",
				"CENTER",
				"RIGHT",
				"LEFT",
				"CENTER",
				"CENTER");

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);
		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("NHÃN CĂN TRÁI"));
			assertTrue(text.contains("Tiêu đề căn giữa"));
			assertTrue(text.contains("Phụ đề căn phải"));
			assertTrue(text.contains("Họ tên căn giữa:"));
			assertTrue(text.contains("Câu hỏi căn giữa"));
			assertTrue(text.contains("Câu hỏi căn trái"));
			assertTrue(text.contains("Bảng đáp án căn giữa"));
		}
	}

	@Test
	void rendersOfficialHeaderWithBoxedBadgeAndSingleLineStudentInfo() throws Exception {
		PdfExportService service = createService(
				"Đề gốc",
				"Toán",
				"MEDIUM",
				List.of(new MockQuestion(
						"Nghiệm của phương trình 2x - 4 = 0 là?",
						"{\"A\":\"1\",\"B\":\"2\",\"C\":\"3\",\"D\":\"4\"}",
						"B",
						"x = 2",
						null)));

		PdfExportRequest.ExamHeaderOptions examHeader = new PdfExportRequest.ExamHeaderOptions(
				"SỞ GIÁO DỤC VÀ ĐÀO TẠO<br>THÀNH PHỐ HỒ CHÍ MINH",
				"ĐỀ CHÍNH THỨC",
				"BOXED",
				"(Đề thi gồm 02 trang)",
				true,
				"PLAIN_EXAM",
				"",
				null, null, null);

		PdfExportRequest request = new PdfExportRequest(
				"blank",
				"KÌ THI TUYỂN SINH LỚP 10 THPT NĂM HỌC 2026 – 2027",
				"Môn thi: Toán",
				"Toán",
				120,
				true,
				"AUTO", "MEDIUM", "MONOCHROME",
				true, true, true, true,
				"", "<i>Thời gian làm bài: 120 phút, không kể thời gian phát đề</i>",
				"Họ và tên học sinh: .................    Số báo danh: .............",
				"Câu", "Bảng đáp án", "Chân trang",
				null, true, 10.5f, 1.35f, "CENTER", "NORMAL", "OFFICIAL", true, false,
				"CENTER", "CENTER", "CENTER", "CENTER", "LEFT", "CENTER",
				examHeader);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);
		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("SỞ GIÁO DỤC VÀ ĐÀO TẠO"), () -> text);
			assertTrue(text.contains("THÀNH PHỐ HỒ CHÍ MINH"), () -> text);
			assertTrue(text.contains("ĐỀ CHÍNH THỨC"), () -> text);
			assertTrue(text.contains("(Đề thi gồm 02 trang)"), () -> text);
			assertTrue(text.contains("KÌ THI TUYỂN SINH LỚP 10 THPT"), () -> text);
			assertTrue(text.contains("Môn thi: Toán"), () -> text);
			assertTrue(text.contains("Họ và tên học sinh:"), () -> text);
			assertTrue(text.contains("Số báo danh:"), () -> text);
		}
	}

	@Test
	void rendersOfficialHeaderWithUnderlineBadgeDividerAndExamCodeBox() throws Exception {
		PdfExportService service = createService(
				"Đề gốc",
				"Tiếng Anh",
				"MEDIUM",
				List.of(new MockQuestion(
						"Choose the correct answer.",
						"{\"A\":\"go\",\"B\":\"goes\",\"C\":\"went\",\"D\":\"gone\"}",
						"A",
						"Present simple",
						null)));

		PdfExportRequest.ExamHeaderOptions examHeader = new PdfExportRequest.ExamHeaderOptions(
				"<b>UBND TỈNH ĐỒNG NAI</b><br><b>SỞ GIÁO DỤC VÀ ĐÀO TẠO</b>",
				"ĐỀ THI CHÍNH THỨC",
				"UNDERLINE",
				"(Đề thi có 04 trang)",
				true,
				"PLAIN_EXAM",
				"Mã đề: 1135",
				null, null, null);

		PdfExportRequest request = new PdfExportRequest(
				"blank",
				"KỲ THI THỬ TỐT NGHIỆP TRUNG HỌC PHỔ THÔNG NĂM 2026",
				"Môn thi: TIẾNG ANH",
				"Tiếng Anh",
				50,
				true,
				"AUTO", "MEDIUM", "MONOCHROME",
				true, true, true, true,
				"", "<i>Thời gian làm bài: 50 phút, không kể thời gian phát đề</i>",
				"<b>Họ, tên thí sinh:</b> ........................<br><b>Số báo danh:</b> ........................",
				"Câu", "Bảng đáp án", "Chân trang",
				null, true, 10.5f, 1.35f, "CENTER", "NORMAL", "OFFICIAL", true, false,
				"CENTER", "CENTER", "CENTER", "CENTER", "LEFT", "CENTER",
				examHeader);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);
		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("UBND TỈNH ĐỒNG NAI"), () -> text);
			assertTrue(text.contains("ĐỀ THI CHÍNH THỨC"), () -> text);
			assertTrue(text.contains("Mã đề: 1135"), () -> text);
			assertTrue(text.contains("Họ, tên thí sinh:"), () -> text);
			assertTrue(text.contains("Số báo danh:"), () -> text);
		}
	}

	@Test
	void rendersSchoolFormHeaderWithThreeColumnScoreTable() throws Exception {
		PdfExportService service = createService(
				"Đề gốc",
				"Toán học",
				"EASY",
				List.of(new MockQuestion(
						"1 + 1 bằng mấy?",
						"{\"A\":\"1\",\"B\":\"2\",\"C\":\"3\",\"D\":\"4\"}",
						"B",
						"1 + 1 = 2",
						null)));

		PdfExportRequest.ExamHeaderOptions examHeader = new PdfExportRequest.ExamHeaderOptions(
				"", "", "UNDERLINE", "", false,
				"SCORE_TABLE", "",
				"Họ và tên, lớp", "Điểm", "Nhận xét của giáo viên");

		PdfExportRequest request = new PdfExportRequest(
				"blank",
				"ĐỀ KIỂM TRA CUỐI HỌC KÌ I – TOÁN HỌC",
				"Trường: ........................................",
				"Toán học",
				45,
				true,
				"AUTO", "MEDIUM", "MONOCHROME",
				true, true, true, true,
				"ĐỀ KIỂM TRA SỐ 1 – MÔN TOÁN HỌC",
				"",
				"Họ và tên: ..............................\nLớp: ...............",
				"Câu", "Bảng đáp án", "Chân trang",
				null, true, 10.5f, 1.35f, "LEFT", "NORMAL", "SCHOOL_FORM", true, false,
				"LEFT", "CENTER", "LEFT", "CENTER", "LEFT", "CENTER",
				examHeader);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);
		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("ĐỀ KIỂM TRA SỐ 1 – MÔN TOÁN HỌC"), () -> text);
			assertTrue(text.contains("ĐỀ KIỂM TRA CUỐI HỌC KÌ I – TOÁN HỌC"), () -> text);
			assertTrue(text.contains("Họ và tên, lớp"), () -> text);
			assertTrue(text.contains("Điểm"), () -> text);
			assertTrue(text.contains("Nhận xét của giáo viên"), () -> text);
			assertTrue(text.contains("Lớp:"), () -> text);
			assertFalse(text.contains("PHIẾU"));
		}
	}

	@Test
	void rendersMathGlyphsViaFallbackFontsAndVectorFiguresWithoutRawLatexOrQuestionMarks() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		var graphFigure = mapper.readTree("""
				{"type":"function_graph","caption":"Đồ thị hàm số y = x^3 - 3x","expression":"x^3 - 3*x","x_min":-3,"x_max":3,"y_min":-4,"y_max":4,"graph_points":[{"x":-1,"y":2,"label":"CĐ"}]}
				""");
		var tableFigure = mapper.readTree("""
				{"type":"variation_table","caption":"Bảng biến thiên hàm bậc ba","x_values":["-\\\\infty","-1","1","+\\\\infty"],"y_prime_marks":["0","0"],"y_prime_signs":["+","-","+"],"y_values":["-\\\\infty","2","-2","+\\\\infty"],"y_arrows":["up","down","up"]}
				""");
		var geomFigure = mapper.readTree("""
				{"type":"geometry","caption":"Hình chóp S.ABC","vertices":[{"id":"S","x":120,"y":25,"label":"S"},{"id":"A","x":50,"y":150,"label":"A"},{"id":"B","x":140,"y":185,"label":"B"},{"id":"C","x":240,"y":145,"label":"C"}],"segments":[{"from":"S","to":"A"},{"from":"S","to":"B"},{"from":"S","to":"C"},{"from":"A","to":"B"},{"from":"B","to":"C"},{"from":"A","to":"C","dashed":true}],"right_angles":[{"vertex":"A","p1":"S","p2":"B"}]}
				""");

		PdfExportService service = createService(
				"Đề Toán THPT",
				"Toán học",
				"MEDIUM",
				List.of(new MockQuestion(
						"Placeholder", "{\"A\":\"1\",\"B\":\"2\",\"C\":\"3\",\"D\":\"4\"}", "A", "OK", null)));

		PdfExportRequest request = new PdfExportRequest(
				"answer", "Đề Toán kiểm thử", null, "Toán học", 30, false,
				"AUTO", "MEDIUM", "INDIGO", true, false, false, true,
				null, null, null, "Câu", null, null,
				List.of(
						new PdfExportRequest.QuestionOverride(
								"Tính $I = \\int_0^1 x\\,dx$ với $m \\ge 2$ và $A \\cup B, A \\cap B$, cho $\\overrightarrow{AB}$ và đồ thị sau:",
								Map.of("A", "$\\frac{2\\sqrt{35}}{3}$", "B", "$\\frac{\\sqrt{6}}{9}$", "C", "$m \\ge 2$", "D", "$1$"),
								"A",
								"Rút gọn căn thức được $\\frac{2\\sqrt{35}}{3}$.",
								null,
								"LEFT",
								graphFigure),
						new PdfExportRequest.QuestionOverride(
								"Cho bảng biến thiên dưới đây:",
								Map.of("A", "2", "B", "-2", "C", "1", "D", "-1"),
								"A",
								"Giá trị cực đại là 2.",
								null,
								"LEFT",
								tableFigure),
						new PdfExportRequest.QuestionOverride(
								"Cho hình chóp S.ABC như hình vẽ:",
								Map.of("A", "a", "B", "2a", "C", "3a", "D", "4a"),
								"A",
								"Quan sát hình chóp.",
								null,
								"LEFT",
								geomFigure)),
				true, 10.5f, 1.4f, "LEFT", "NORMAL", "CARD", true, true,
				"LEFT", "LEFT", "LEFT", "LEFT", "LEFT", "LEFT", null);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);
		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("√"), () -> "Missing √ in: " + text);
			assertTrue(text.contains("∫"), () -> "Missing ∫ in: " + text);
			assertTrue(text.contains("≥"), () -> "Missing ≥ in: " + text);
			assertTrue(text.contains("∪"), () -> "Missing ∪ in: " + text);
			assertTrue(text.contains("∩"), () -> "Missing ∩ in: " + text);
			assertTrue(text.contains("2√35/3"), () -> "Missing 2√35/3 in: " + text);
			assertTrue(text.contains("m ≥ 2"), () -> "Missing m ≥ 2 in: " + text);
			assertTrue(text.contains("→AB"), () -> "Missing →AB in: " + text);
			assertTrue(text.contains("Đồ thị hàm số y = x³ - 3x"), () -> text);
			assertTrue(text.contains("Bảng biến thiên hàm bậc ba"), () -> text);
			assertTrue(text.contains("Hình chóp S.ABC"), () -> text);
			assertFalse(text.contains("?"), () -> "Unexpected '?' fallback in: " + text);
			assertFalse(text.contains("\\frac"), () -> "Raw \\frac leaked in: " + text);
			assertFalse(text.contains("\\overrightarrow"), () -> "Raw \\overrightarrow leaked in: " + text);
			assertFalse(text.contains("$"), () -> "Raw '$' leaked in: " + text);
		}
	}

	@Test
	void rendersFunctionGraphAxisTicksAndNormalizesVariationTableCommaSignWithDoubleBar() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		var graphFigure = mapper.readTree("""
				{"type":"function_graph","caption":"Đồ thị có chia vạch","expression":"x^3 - 3*x","x_min":-3,"x_max":3,"y_min":-3,"y_max":3}
				""");
		var tableFigure = mapper.readTree("""
				{"type":"variation_table","caption":"BBT có tiệm cận đứng","x_values":["-\\\\infty","-1","+\\\\infty"],"y_prime_marks":["||"],"y_prime_signs":[",",","],"y_values":["1","-\\\\infty|+\\\\infty","1"],"y_arrows":["down","down"]}
				""");

		PdfExportService service = createService(
				"Đề Toán",
				"Toán học",
				"MEDIUM",
				List.of(new MockQuestion(
						"Placeholder", "{\"A\":\"1\",\"B\":\"2\",\"C\":\"3\",\"D\":\"4\"}", "A", "OK", null)));

		PdfExportRequest request = new PdfExportRequest(
				"blank", "Đề kiểm tra", null, "Toán học", 15, false,
				"AUTO", "MEDIUM", "INDIGO", false, false, false, true,
				null, null, null, "Câu", null, null,
				List.of(
						new PdfExportRequest.QuestionOverride(
								"Quan sát đồ thị:",
								Map.of("A", "1", "B", "2", "C", "3", "D", "4"),
								"A", null, null, "LEFT", graphFigure),
						new PdfExportRequest.QuestionOverride(
								"Quan sát bảng biến thiên:",
								Map.of("A", "1", "B", "2", "C", "3", "D", "4"),
								"A", null, null, "LEFT", tableFigure)),
				true, 10.5f, 1.4f, "LEFT", "NORMAL", "CARD", true, true,
				"LEFT", "LEFT", "LEFT", "LEFT", "LEFT", "LEFT", null);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);
		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("-2") && text.contains("-1") && text.contains("1") && text.contains("2"),
					() -> "Missing axis tick labels in: " + text);
			assertTrue(text.contains("-∞") && text.contains("+∞"),
					() -> "Missing split double-bar values in: " + text);
			assertFalse(text.contains(" , "), () -> "Comma typo sign leaked into PDF: " + text);
			assertTrue(text.contains("-"), () -> "Normalized minus sign missing in: " + text);
		}
	}

	@Test
	void rendersMultiCurveFunctionGraphWithShadedRegionAndLegend() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		var multiGraph = mapper.readTree("""
				{"type":"function_graph","caption":"Miền phẳng giới hạn","expression":"x^2 - 4*x + 3","extra_expressions":[{"expression":"x - 1","label":"y = x - 1","dashed":false}],"shade_x_range":[1,4],"x_min":-1,"x_max":5,"y_min":-2,"y_max":5,"graph_points":[{"x":1,"y":0},{"x":4,"y":3}]}
				""");

		PdfExportService service = createService(
				"Đề Toán",
				"Toán học",
				"HARD",
				List.of(new MockQuestion(
						"Placeholder", "{\"A\":\"1\",\"B\":\"2\",\"C\":\"3\",\"D\":\"4\"}", "A", "OK", null)));

		PdfExportRequest request = new PdfExportRequest(
				"blank", "Đề tích phân", null, "Toán học", 15, false,
				"AUTO", "MEDIUM", "INDIGO", false, false, false, true,
				null, null, null, "Câu", null, null,
				List.of(new PdfExportRequest.QuestionOverride(
						"Tính diện tích miền phẳng giới hạn bởi $y = x^2 - 4x + 3$ và $y = x - 1$:",
						Map.of("A", "$\\frac{9}{2}$", "B", "$\\frac{7}{2}$", "C", "$4$", "D", "$5$"),
						"A", null, null, "LEFT", multiGraph)),
				true, 10.5f, 1.4f, "LEFT", "NORMAL", "CARD", true, true,
				"LEFT", "LEFT", "LEFT", "LEFT", "LEFT", "LEFT", null);

		byte[] pdf = service.export(UUID.randomUUID(), UUID.randomUUID(), request);
		try (var document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
			assertTrue(text.contains("y = x - 1"), () -> "Missing legend label in: " + text);
			assertTrue(text.contains("Miền phẳng giới hạn"), () -> text);
			assertFalse(text.contains("?"), () -> "Unexpected '?' glyph in: " + text);
		}
	}
}
