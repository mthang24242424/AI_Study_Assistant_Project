package vn.studyassistant.export.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.apache.fontbox.ttf.CmapLookup;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.state.RenderingMode;
import org.apache.pdfbox.util.Matrix;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import vn.studyassistant.aigeneration.service.AIResponseValidator;
import vn.studyassistant.export.dto.PdfExportRequest;
import vn.studyassistant.export.service.PdfRichText.ScriptPosition;
import vn.studyassistant.export.service.PdfRichText.StyledLine;
import vn.studyassistant.export.service.PdfRichText.TextSpan;

@Service
public class PdfExportService {
	private static final String MODE_BLANK = "blank";
	private static final String MODE_ANSWER = "answer";
	private static final List<String> OPTION_KEYS = List.of("A", "B", "C", "D");

	private static final float MARGIN_TOP = 44f;
	private static final float PAGE_WIDTH = PDRectangle.A4.getWidth();
	private static final float PAGE_HEIGHT = PDRectangle.A4.getHeight();

	private static final float KICKER_SIZE = 8.5f;
	private static final float TITLE_SIZE = 15.5f;
	private static final float TITLE_LINE_HEIGHT = 21f;
	private static final float SUBTITLE_SIZE = 9.5f;
	private static final float SUBTITLE_LINE_HEIGHT = 13.5f;
	private static final float META_SIZE = 9.0f;
	private static final float META_LINE_HEIGHT = 13f;
	private static final float HEADER_PAD_X = 14f;
	private static final float HEADER_PAD_Y = 12f;
	private static final float HEADER_ACCENT_BAR = 3f;

	private static final float STEM_TO_OPTIONS_GAP = 4.5f;
	private static final float OPTION_INDENT = 14f;
	private static final float OPTION_ROW_GAP = 3f;
	private static final float COL_GAP = 16f;

	private static final float CALLOUT_GAP_TOP = 7f;
	private static final float CALLOUT_PAD_X = 10f;
	private static final float CALLOUT_PAD_Y = 7f;
	private static final float CALLOUT_BAR_WIDTH = 2.5f;

	private static final float DIVIDER_SPACE_BEFORE = 6f;
	private static final float DIVIDER_SPACE_AFTER = 8f;

	private static final int ANSWER_KEY_COLS = 5;
	private static final float ANSWER_KEY_HEADING_SIZE = 11.5f;
	private static final float ANSWER_KEY_CELL_HEIGHT = 20f;
	private static final float ANSWER_KEY_FONT_SIZE = 9.5f;

	private static final float FOOTER_LINE_Y = 38f;
	private static final float FOOTER_TEXT_Y = 24f;
	private static final float FOOTER_FONT_SIZE = 8.5f;
	private static final float FOOTER_TITLE_MAX_WIDTH = 360f;

	private static final float SCRIPT_SCALE = 0.68f;
	private static final float SUP_OFFSET_RATIO = 0.34f;
	private static final float SUB_OFFSET_RATIO = -0.16f;
	private static final float ITALIC_SHEAR = 0.2126f;

	private static final Color INK = new Color(17, 24, 39);
	private static final Color MUTED = new Color(75, 85, 99);
	private static final Color BORDER = new Color(209, 213, 219);
	private static final Color DIVIDER = new Color(229, 231, 235);
	private static final Color TABLE_HEADER_BG = new Color(241, 245, 249);

	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;

	public PdfExportService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
	}

	@Transactional(readOnly = true)
	public byte[] export(UUID userId, UUID quizId, String mode) {
		return export(userId, quizId, PdfExportRequest.defaults(mode));
	}

	@Transactional(readOnly = true)
	public byte[] export(UUID userId, UUID quizId, PdfExportRequest request) {
		if (request == null || (!MODE_BLANK.equals(request.mode()) && !MODE_ANSWER.equals(request.mode()))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Chế độ xuất PDF không hợp lệ");
		}
		Quiz quiz;
		try {
			quiz = jdbcTemplate.queryForObject("""
					SELECT q.title, s.name AS subject_name, q.difficulty
					FROM quizzes q JOIN subjects s ON s.id = q.subject_id
					WHERE q.id = ? AND s.user_id = ? AND s.deleted_at IS NULL AND q.deleted_at IS NULL
					""",
					(rs, row) -> new Quiz(
							rs.getString("title"),
							rs.getString("subject_name"),
							rs.getString("difficulty")),
					quizId, userId);
		} catch (EmptyResultDataAccessException exception) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy bộ đề");
		}

		List<Question> questions = resolveQuestions(quizId, request.questions());
		ExportConfig config = resolveConfig(quiz, questions.size(), request);

		try (PDDocument document = new PDDocument();
				ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			List<PDType0Font> fonts = loadPdfFonts(document);
			Layout layout = new Layout(document, fonts, config);

			PDDocumentInformation info = document.getDocumentInformation();
			info.setTitle(layout.sanitizeSingleLine(PdfRichText.stripTags(config.title(), config.richText())));
			info.setSubject(layout.sanitizeSingleLine(PdfRichText.stripTags(config.subjectName(), config.richText())));
			info.setCreator("AI Study Assistant");

			layout.drawHeaderCard(quiz.difficulty(), questions.size());
			if (config.showStudentInfo()) {
				layout.drawStudentInfoStrip();
			}

			for (int i = 0; i < questions.size(); i++) {
				layout.drawQuestion(i + 1, questions.get(i), i < questions.size() - 1);
			}

			if (config.answerMode() && config.showAnswerKeyTable()) {
				layout.drawAnswerKeyTable(questions);
			}

			layout.closePage();
			if (config.showFooter()) {
				layout.drawFooters();
			}

			document.save(output);
			return output.toByteArray();
		} catch (IOException exception) {
			throw new IllegalStateException("Không thể tạo tệp PDF", exception);
		}
	}

	private List<PDType0Font> loadPdfFonts(PDDocument document) throws IOException {
		List<PDType0Font> loaded = new ArrayList<>();
		try (InputStream mainStream = getClass().getResourceAsStream("/fonts/NotoSans.ttf")) {
			if (mainStream == null) {
				throw new IllegalStateException("Không tìm thấy font Noto Sans");
			}
			loaded.add(PDType0Font.load(document, mainStream));
		}
		for (String resource : List.of("/fonts/KaTeX_Main-Regular.ttf", "/fonts/KaTeX_Size1-Regular.ttf")) {
			try (InputStream stream = getClass().getResourceAsStream(resource)) {
				if (stream != null) {
					loaded.add(PDType0Font.load(document, stream));
				}
			}
		}
		return loaded;
	}

	private JsonNode readFigure(String json) {
		if (json == null || json.isBlank()) {
			return null;
		}
		try {
			JsonNode node = objectMapper.readTree(json);
			return (node == null || node.isNull() || !node.isObject()) ? null : node;
		} catch (IOException ignored) {
			return null;
		}
	}

	private List<Question> resolveQuestions(UUID quizId, List<PdfExportRequest.QuestionOverride> overrides) {
		if (overrides == null) {
			List<Question> loaded = jdbcTemplate.query("""
					SELECT content, options::text AS options_json, correct_answer, explanation, source_reference,
					       figure_json::text AS figure_json
					FROM questions WHERE quiz_id = ? ORDER BY order_index
					""",
					(rs, row) -> {
						Map<String, String> rawOptions = readOptions(rs.getString("options_json"));
						Map<String, String> cleanOptions = new LinkedHashMap<>();
						for (Map.Entry<String, String> entry : rawOptions.entrySet()) {
							cleanOptions.put(entry.getKey(), AIResponseValidator.sanitizeDisplayText(entry.getValue()));
						}
						JsonNode figure = null;
						try {
							figure = readFigure(rs.getString("figure_json"));
						} catch (java.sql.SQLException ignored) {
							// Backward-compatible with test ResultSets that omit figure_json
						}
						return new Question(
								AIResponseValidator.sanitizeDisplayText(rs.getString("content")),
								cleanOptions,
								safeTrim(rs.getString("correct_answer")),
								AIResponseValidator.sanitizeDisplayText(rs.getString("explanation")),
								rs.getString("source_reference"),
								TextAlign.LEFT,
								figure);
					},
					quizId);
			if (loaded.isEmpty()) {
				throw new ResponseStatusException(HttpStatus.CONFLICT, "Bộ đề chưa có câu hỏi để xuất PDF");
			}
			return loaded;
		}

		if (overrides.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Vui lòng chọn ít nhất một câu hỏi để xuất PDF");
		}

		List<Question> resolved = new ArrayList<>(overrides.size());
		for (PdfExportRequest.QuestionOverride override : overrides) {
			if (override == null || isBlank(override.content())) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nội dung câu hỏi không được để trống");
			}
			Map<String, String> sourceOptions = override.options();
			if (sourceOptions == null) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mỗi câu hỏi cần đủ 4 phương án A, B, C, D");
			}
			Map<String, String> normalizedOptions = new LinkedHashMap<>();
			for (String key : OPTION_KEYS) {
				String value = sourceOptions.get(key);
				if (isBlank(value)) {
					throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
							"Mỗi câu hỏi cần đủ 4 phương án A, B, C, D");
				}
				normalizedOptions.put(key, AIResponseValidator.sanitizeDisplayText(value.trim()));
			}
			String correct = safeTrim(override.correctAnswer()).toUpperCase(Locale.ROOT);
			if (!OPTION_KEYS.contains(correct)) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Đáp án đúng phải thuộc A, B, C hoặc D");
			}
			resolved.add(new Question(
					AIResponseValidator.sanitizeDisplayText(override.content()),
					normalizedOptions,
					correct,
					AIResponseValidator.sanitizeDisplayText(override.explanation()),
					override.sourceReference(),
					parseAlignOrFallback(override.align(), TextAlign.LEFT),
					override.figure()));
		}
		return resolved;
	}

	private ExportConfig resolveConfig(Quiz quiz, int questionCount, PdfExportRequest request) {
		boolean answerMode = MODE_ANSWER.equals(request.mode());
		boolean richText = Boolean.TRUE.equals(request.richText());
		String title = !isBlank(request.title()) ? request.title().trim() : safeTrim(quiz.title());
		String subtitle = !isBlank(request.subtitle()) ? request.subtitle().trim() : null;
		String subjectName = !isBlank(request.subjectName()) ? request.subjectName().trim() : safeTrim(quiz.subjectName());
		int durationMinutes = request.durationMinutes() != null ? request.durationMinutes() : questionCount;
		boolean showStudentInfo = request.showStudentInfo() != null ? request.showStudentInfo() : !answerMode;
		OptionLayout optionLayout = parseOptionLayout(request.optionLayout());
		FontScaleSpec fontScale = parseFontScale(request.fontScale());
		float bodySize = request.bodyFontSize() != null ? request.bodyFontSize() : fontScale.bodySize;
		float lineSpacing = request.lineSpacing() != null ? request.lineSpacing() : 1.41f;
		float bodyLineHeight = bodySize * lineSpacing;
		float calloutSize = Math.max(8f, bodySize * 0.905f);
		float calloutLineHeight = calloutSize * Math.max(1.32f, lineSpacing * 1.03f);
		float refSize = Math.max(7.6f, bodySize * 0.84f);
		float refLineHeight = refSize * Math.max(1.32f, lineSpacing * 1.03f);

		Palette palette = parsePalette(request.accentTheme());
		TextAlign headerAlign = parseHeaderAlign(request.headerAlign());
		TextAlign headerKickerAlign = parseAlignOrFallback(request.headerKickerAlign(), headerAlign);
		TextAlign titleAlign = parseAlignOrFallback(request.titleAlign(), headerAlign);
		TextAlign subtitleAlign = parseAlignOrFallback(request.subtitleAlign(), headerAlign);
		TextAlign metaAlign = parseAlignOrFallback(request.metaAlign(), headerAlign);
		TextAlign studentInfoAlign = parseAlignOrFallback(request.studentInfoAlign(), TextAlign.LEFT);
		TextAlign answerKeyAlign = parseAlignOrFallback(request.answerKeyAlign(), TextAlign.LEFT);
		float marginX = parsePageMargin(request.pageMargin());
		HeaderStyle headerStyle = parseHeaderStyle(request.headerStyle());
		boolean boldQuestions = request.boldQuestions() != null ? request.boldQuestions() : true;
		boolean showQuestionDivider = request.showQuestionDivider() != null ? request.showQuestionDivider() : true;

		boolean showExplanation = request.showExplanation() != null ? request.showExplanation() : true;
		boolean showSourceReference = request.showSourceReference() != null ? request.showSourceReference() : true;
		boolean showAnswerKeyTable = request.showAnswerKeyTable() != null ? request.showAnswerKeyTable() : true;
		boolean showFooter = request.showFooter() != null ? request.showFooter() : true;

		String defaultKicker = answerMode
				? "ĐỀ KIỂM TRA TRẮC NGHIỆM  ·  ĐÁP ÁN & GIẢI THÍCH"
				: "ĐỀ KIỂM TRA TRẮC NGHIỆM  ·  ĐỀ TRẮNG";
		String headerKicker = request.headerKicker() != null ? request.headerKicker().trim() : defaultKicker;
		String metaLine = request.metaLine() != null ? request.metaLine().trim() : null;
		String studentInfoText = request.studentInfoText() != null ? request.studentInfoText() : null;
		String questionPrefix = !isBlank(request.questionPrefix()) ? request.questionPrefix().trim() : "Câu";
		String answerKeyTitle = request.answerKeyTitle() != null
				? request.answerKeyTitle().trim()
				: "Bảng đáp án nhanh";
		String footerText = request.footerText() != null ? request.footerText().trim() : null;
		ExamHeaderConfig examHeader = resolveExamHeaderConfig(request.examHeader());

		return new ExportConfig(
				answerMode,
				richText,
				title,
				subtitle,
				subjectName,
				durationMinutes,
				showStudentInfo,
				optionLayout,
				new TypographyMetrics(bodySize, bodyLineHeight, calloutSize, calloutLineHeight, refSize, refLineHeight),
				palette,
				headerAlign,
				marginX,
				headerStyle,
				boldQuestions,
				showQuestionDivider,
				showExplanation,
				showSourceReference,
				showAnswerKeyTable,
				showFooter,
				headerKicker,
				metaLine,
				studentInfoText,
				questionPrefix,
				answerKeyTitle,
				footerText,
				headerKickerAlign,
				titleAlign,
				subtitleAlign,
				metaAlign,
				studentInfoAlign,
				answerKeyAlign,
				examHeader);
	}

	private ExamHeaderConfig resolveExamHeaderConfig(PdfExportRequest.ExamHeaderOptions options) {
		if (options == null) {
			return ExamHeaderConfig.defaults();
		}
		OfficialBadgeStyle badgeStyle = parseBadgeStyle(options.leftBadgeStyle());
		StudentInfoStyle studentStyle = parseStudentInfoStyle(options.studentInfoStyle());
		return new ExamHeaderConfig(
				options.leftOrg() != null ? options.leftOrg().trim() : "",
				options.leftBadge() != null ? options.leftBadge().trim() : "",
				badgeStyle,
				options.leftNote() != null ? options.leftNote().trim() : "",
				Boolean.TRUE.equals(options.rightDivider()),
				studentStyle,
				options.examCode() != null ? options.examCode().trim() : "",
				options.scoreLeftHeader() != null ? options.scoreLeftHeader().trim() : "Họ và tên, lớp",
				options.scoreMidHeader() != null ? options.scoreMidHeader().trim() : "Điểm",
				options.scoreRightHeader() != null ? options.scoreRightHeader().trim() : "Nhận xét của giáo viên");
	}

	private OfficialBadgeStyle parseBadgeStyle(String value) {
		if (isBlank(value)) return OfficialBadgeStyle.UNDERLINE;
		return "BOXED".equalsIgnoreCase(value.trim()) ? OfficialBadgeStyle.BOXED : OfficialBadgeStyle.UNDERLINE;
	}

	private StudentInfoStyle parseStudentInfoStyle(String value) {
		if (isBlank(value)) return StudentInfoStyle.STRIP;
		return switch (value.trim().toUpperCase(Locale.ROOT)) {
			case "PLAIN_EXAM" -> StudentInfoStyle.PLAIN_EXAM;
			case "SCORE_TABLE" -> StudentInfoStyle.SCORE_TABLE;
			default -> StudentInfoStyle.STRIP;
		};
	}

	private OptionLayout parseOptionLayout(String value) {
		if (isBlank(value)) return OptionLayout.AUTO;
		return switch (value.trim().toUpperCase(Locale.ROOT)) {
			case "SINGLE" -> OptionLayout.SINGLE;
			case "TWO_COLUMN" -> OptionLayout.TWO_COLUMN;
			default -> OptionLayout.AUTO;
		};
	}

	private FontScaleSpec parseFontScale(String value) {
		if (isBlank(value)) return FontScaleSpec.MEDIUM;
		return switch (value.trim().toUpperCase(Locale.ROOT)) {
			case "SMALL" -> FontScaleSpec.SMALL;
			case "LARGE" -> FontScaleSpec.LARGE;
			default -> FontScaleSpec.MEDIUM;
		};
	}

	private Palette parsePalette(String value) {
		if (isBlank(value)) return Palette.INDIGO;
		return switch (value.trim().toUpperCase(Locale.ROOT)) {
			case "EMERALD" -> Palette.EMERALD;
			case "MONOCHROME" -> Palette.MONOCHROME;
			default -> Palette.INDIGO;
		};
	}

	private TextAlign parseHeaderAlign(String value) {
		return parseAlignOrFallback(value, TextAlign.LEFT);
	}

	private TextAlign parseAlignOrFallback(String value, TextAlign fallback) {
		if (isBlank(value)) return fallback;
		return switch (value.trim().toUpperCase(Locale.ROOT)) {
			case "CENTER" -> TextAlign.CENTER;
			case "RIGHT" -> TextAlign.RIGHT;
			case "LEFT" -> TextAlign.LEFT;
			default -> fallback;
		};
	}

	private float parsePageMargin(String value) {
		if (isBlank(value)) return 46f;
		return switch (value.trim().toUpperCase(Locale.ROOT)) {
			case "NARROW" -> 32f;
			case "WIDE" -> 60f;
			default -> 46f;
		};
	}

	private HeaderStyle parseHeaderStyle(String value) {
		if (isBlank(value)) return HeaderStyle.CARD;
		return switch (value.trim().toUpperCase(Locale.ROOT)) {
			case "UNDERLINE" -> HeaderStyle.UNDERLINE;
			case "PLAIN" -> HeaderStyle.PLAIN;
			case "OFFICIAL" -> HeaderStyle.OFFICIAL;
			case "SCHOOL_FORM" -> HeaderStyle.SCHOOL_FORM;
			default -> HeaderStyle.CARD;
		};
	}

	private Map<String, String> readOptions(String json) {
		if (json == null || json.isBlank()) return Map.of();
		try {
			return objectMapper.readValue(json, new TypeReference<>() { });
		} catch (IOException exception) {
			throw new IllegalStateException("Không thể đọc lựa chọn của câu hỏi", exception);
		}
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static String safeTrim(String value) {
		return value == null ? "" : value.trim();
	}

	private static String formatDifficulty(String difficulty) {
		if (difficulty == null || difficulty.isBlank()) return null;
		return switch (difficulty.trim().toUpperCase(Locale.ROOT)) {
			case "EASY" -> "Dễ";
			case "MEDIUM" -> "Trung bình";
			case "HARD" -> "Khó";
			default -> null;
		};
	}

	private enum OptionLayout { AUTO, SINGLE, TWO_COLUMN }
	private enum TextAlign { LEFT, CENTER, RIGHT }
	private enum HeaderStyle { CARD, UNDERLINE, PLAIN, OFFICIAL, SCHOOL_FORM }
	private enum OfficialBadgeStyle { BOXED, UNDERLINE }
	private enum StudentInfoStyle { STRIP, PLAIN_EXAM, SCORE_TABLE }

	private record ExamHeaderConfig(
			String leftOrg, String leftBadge, OfficialBadgeStyle leftBadgeStyle,
			String leftNote, boolean rightDivider, StudentInfoStyle studentInfoStyle,
			String examCode, String scoreLeftHeader, String scoreMidHeader, String scoreRightHeader) {
		static ExamHeaderConfig defaults() {
			return new ExamHeaderConfig("", "", OfficialBadgeStyle.UNDERLINE, "", false,
					StudentInfoStyle.STRIP, "", "Họ và tên, lớp", "Điểm", "Nhận xét của giáo viên");
		}
	}

	private enum FontScaleSpec {
		SMALL(9.5f), MEDIUM(10.5f), LARGE(11.5f);
		final float bodySize;
		FontScaleSpec(float bodySize) { this.bodySize = bodySize; }
	}

	private enum Palette {
		INDIGO(new Color(30, 58, 138), new Color(248, 250, 252), new Color(236, 253, 245),
				new Color(5, 150, 105), new Color(6, 95, 70)),
		EMERALD(new Color(6, 95, 70), new Color(240, 253, 244), new Color(236, 253, 245),
				new Color(5, 150, 105), new Color(6, 95, 70)),
		MONOCHROME(new Color(31, 41, 55), Color.WHITE, new Color(245, 246, 248),
				new Color(55, 65, 81), new Color(17, 24, 39));
		final Color accent, headerBg, answerBg, answerAccent, answerText;
		Palette(Color accent, Color headerBg, Color answerBg, Color answerAccent, Color answerText) {
			this.accent = accent;
			this.headerBg = headerBg;
			this.answerBg = answerBg;
			this.answerAccent = answerAccent;
			this.answerText = answerText;
		}
	}

	private record TypographyMetrics(
			float bodySize, float lineHeight,
			float calloutSize, float calloutLineHeight,
			float refSize, float refLineHeight) { }

	private record ExportConfig(
			boolean answerMode, boolean richText,
			String title, String subtitle, String subjectName,
			int durationMinutes, boolean showStudentInfo,
			OptionLayout optionLayout, TypographyMetrics metrics, Palette palette,
			TextAlign headerAlign, float marginX, HeaderStyle headerStyle,
			boolean boldQuestions, boolean showQuestionDivider,
			boolean showExplanation, boolean showSourceReference,
			boolean showAnswerKeyTable, boolean showFooter,
			String headerKicker, String metaLine, String studentInfoText,
			String questionPrefix, String answerKeyTitle, String footerText,
			TextAlign headerKickerAlign, TextAlign titleAlign, TextAlign subtitleAlign,
			TextAlign metaAlign, TextAlign studentInfoAlign, TextAlign answerKeyAlign,
			ExamHeaderConfig examHeader) { }

	private record Quiz(String title, String subjectName, String difficulty) { }

	private record Question(String content, Map<String, String> options, String correctAnswer,
			String explanation, String sourceReference, TextAlign align, JsonNode figure) { }

	private record CalloutLine(String prefix, StyledLine styled, float size, float lineHeight,
			Color prefixColor, Color textColor, boolean prefixBold) { }

	private record StyledChunk(boolean whitespace, List<TextSpan> spans) { }

	private static final class Layout {
		private final PDDocument document;
		private final List<PDType0Font> fonts;
		private final PDType0Font primaryFont;
		private final ExportConfig config;
		private final TypographyMetrics metrics;
		private final Palette palette;
		private final float marginX;
		private final float contentWidth;
		private final float marginBottom;
		private final float usableHeight;
		private final Map<Integer, PDType0Font> fontLookupCache = new HashMap<>();
		private final Map<Integer, Boolean> glyphSupportCache = new HashMap<>();
		private final float optionLabelWidth;

		private PDPage page;
		private PDPageContentStream stream;
		private float y;

		private Layout(PDDocument document, List<PDType0Font> fonts, ExportConfig config) throws IOException {
			this.document = document;
			this.fonts = fonts;
			this.primaryFont = fonts.getFirst();
			this.config = config;
			this.metrics = config.metrics();
			this.palette = config.palette();
			this.marginX = config.marginX();
			this.contentWidth = PAGE_WIDTH - 2 * this.marginX;
			this.marginBottom = config.showFooter() ? 54f : 42f;
			this.usableHeight = PAGE_HEIGHT - MARGIN_TOP - this.marginBottom;

			float maxLabel = 0f;
			for (String key : OPTION_KEYS) {
				maxLabel = Math.max(maxLabel, textWidth(key + ". ", metrics.bodySize));
			}
			this.optionLabelWidth = maxLabel + 4f;
			newPage();
		}

		private void drawHeaderCard(String difficulty, int questionCount) throws IOException {
			if (config.headerStyle() == HeaderStyle.OFFICIAL) {
				drawOfficialHeader(difficulty, questionCount);
				return;
			}
			if (config.headerStyle() == HeaderStyle.SCHOOL_FORM) {
				drawSchoolFormHeader(difficulty, questionCount);
				return;
			}
			String rawKicker = config.headerKicker();
			String rawTitle = isBlank(config.title()) ? "Bộ đề ôn tập" : config.title();
			String rawSubtitle = config.subtitle() == null ? "" : config.subtitle();
			String rawMeta = resolveMetaLine(difficulty, questionCount);

			boolean isCard = config.headerStyle() == HeaderStyle.CARD;
			float padX = isCard ? HEADER_PAD_X : 0f;
			float padY = isCard ? HEADER_PAD_Y : 4f;
			float innerWidth = contentWidth - 2 * padX;

			List<StyledLine> kickerLines = isBlank(PdfRichText.stripTags(rawKicker, config.richText()))
					? List.of()
					: wrapStyled(rawKicker, KICKER_SIZE, innerWidth, innerWidth, true, false, false);
			List<StyledLine> titleLines = wrapStyled(rawTitle, TITLE_SIZE, innerWidth, innerWidth, true, false, false);
			if (titleLines.isEmpty()) {
				titleLines = wrapStyled("Bộ đề ôn tập", TITLE_SIZE, innerWidth, innerWidth, true, false, false);
			}
			List<StyledLine> subtitleLines = isBlank(PdfRichText.stripTags(rawSubtitle, config.richText()))
					? List.of()
					: wrapStyled(rawSubtitle, SUBTITLE_SIZE, innerWidth, innerWidth, false, false, false);
			List<StyledLine> metaLines = isBlank(PdfRichText.stripTags(rawMeta, config.richText()))
					? List.of()
					: wrapStyled(rawMeta, META_SIZE, innerWidth, innerWidth, false, false, false);

			float kickerLineHeight = 12f;
			float topBar = isCard ? HEADER_ACCENT_BAR : 0f;
			float cardHeight = topBar
					+ padY
					+ (kickerLines.isEmpty() ? 0f : kickerLines.size() * kickerLineHeight + 4f)
					+ titleLines.size() * TITLE_LINE_HEIGHT
					+ (subtitleLines.isEmpty() ? 0f : 2f + subtitleLines.size() * SUBTITLE_LINE_HEIGHT)
					+ (metaLines.isEmpty() ? 0f : 6f + metaLines.size() * META_LINE_HEIGHT)
					+ padY;

			float topY = y;
			float bottomY = topY - cardHeight;

			if (config.headerStyle() == HeaderStyle.CARD) {
				fillRect(marginX, bottomY, contentWidth, cardHeight, palette.headerBg);
				strokeRect(marginX, bottomY, contentWidth, cardHeight, BORDER, 0.75f);
				fillRect(marginX, topY - HEADER_ACCENT_BAR, contentWidth, HEADER_ACCENT_BAR, palette.accent);
			} else if (config.headerStyle() == HeaderStyle.UNDERLINE) {
				drawLine(marginX, bottomY - 2f, marginX + contentWidth, bottomY - 2f, palette.accent, 1.5f);
			}

			float cursorY = topY - topBar - padY;
			if (!kickerLines.isEmpty()) {
				for (StyledLine line : kickerLines) {
					drawAlignedStyledLine(line, marginX + padX, innerWidth, cursorY - KICKER_SIZE * 0.85f,
							KICKER_SIZE, palette.accent, config.headerKickerAlign());
					cursorY -= kickerLineHeight;
				}
				cursorY -= 4f;
			}
			for (StyledLine line : titleLines) {
				drawAlignedStyledLine(line, marginX + padX, innerWidth, cursorY - TITLE_SIZE * 0.85f,
						TITLE_SIZE, INK, config.titleAlign());
				cursorY -= TITLE_LINE_HEIGHT;
			}
			if (!subtitleLines.isEmpty()) {
				cursorY -= 2f;
				for (StyledLine line : subtitleLines) {
					drawAlignedStyledLine(line, marginX + padX, innerWidth, cursorY - SUBTITLE_SIZE * 0.85f,
							SUBTITLE_SIZE, MUTED, config.subtitleAlign());
					cursorY -= SUBTITLE_LINE_HEIGHT;
				}
			}
			if (!metaLines.isEmpty()) {
				cursorY -= 6f;
				for (StyledLine line : metaLines) {
					drawAlignedStyledLine(line, marginX + padX, innerWidth, cursorY - META_SIZE * 0.85f,
							META_SIZE, MUTED, config.metaAlign());
					cursorY -= META_LINE_HEIGHT;
				}
			}

			y = bottomY - (config.showStudentInfo() ? 10f : 18f);
		}

		private void drawOfficialHeader(String difficulty, int questionCount) throws IOException {
			ExamHeaderConfig header = config.examHeader();
			float gap = 16f;
			float leftWidth = (contentWidth - gap) * 0.40f;
			float rightWidth = contentWidth - gap - leftWidth;
			float leftX = marginX;
			float rightX = marginX + leftWidth + gap;
			float topY = y;

			float leftOrgSize = 9.5f;
			float leftOrgLH = 13f;
			float badgeSize = 9.5f;
			float badgeLH = 13f;
			float noteSize = 9.0f;
			float noteLH = 12.5f;

			List<StyledLine> orgLines = isBlank(PdfRichText.stripTags(header.leftOrg(), config.richText()))
					? List.of()
					: wrapStyled(header.leftOrg(), leftOrgSize, leftWidth, leftWidth, false, false, false);
			List<StyledLine> badgeLines = isBlank(PdfRichText.stripTags(header.leftBadge(), config.richText()))
					? List.of()
					: wrapStyled(header.leftBadge(), badgeSize, leftWidth - 16f, leftWidth - 16f, true, false, false);
			List<StyledLine> noteLines = isBlank(PdfRichText.stripTags(header.leftNote(), config.richText()))
					? List.of()
					: wrapStyled(header.leftNote(), noteSize, leftWidth, leftWidth, false, true, false);

			float leftY = topY;
			for (StyledLine line : orgLines) {
				drawAlignedStyledLine(line, leftX, leftWidth, leftY - leftOrgSize * 0.85f,
						leftOrgSize, INK, TextAlign.CENTER);
				leftY -= leftOrgLH;
			}
			if (!badgeLines.isEmpty()) {
				if (header.leftBadgeStyle() == OfficialBadgeStyle.BOXED) {
					float maxBadgeW = 0f;
					for (StyledLine line : badgeLines) {
						maxBadgeW = Math.max(maxBadgeW, styledWidth(line.spans(), badgeSize));
					}
					float boxW = Math.min(leftWidth - 4f, Math.max(maxBadgeW + 20f, 88f));
					float boxH = badgeLines.size() * badgeLH + 6f;
					float boxX = leftX + (leftWidth - boxW) / 2f;
					leftY -= (orgLines.isEmpty() ? 0f : 3f);
					float boxBottom = leftY - boxH;
					strokeRect(boxX, boxBottom, boxW, boxH, INK, 0.85f);
					float innerCursor = leftY - 3f;
					for (StyledLine line : badgeLines) {
						drawAlignedStyledLine(line, boxX, boxW, innerCursor - badgeSize * 0.88f - (badgeLH - badgeSize) / 2f,
								badgeSize, INK, TextAlign.CENTER);
						innerCursor -= badgeLH;
					}
					leftY = boxBottom - 3f;
				} else {
					if (!orgLines.isEmpty()) {
						float ruleW = Math.min(leftWidth * 0.56f, 110f);
						float ruleX = leftX + (leftWidth - ruleW) / 2f;
						drawLine(ruleX, leftY - 1.5f, ruleX + ruleW, leftY - 1.5f, INK, 0.8f);
						leftY -= 6f;
					}
					for (StyledLine line : badgeLines) {
						drawAlignedStyledLine(line, leftX, leftWidth, leftY - badgeSize * 0.85f,
								badgeSize, INK, TextAlign.CENTER);
						leftY -= badgeLH;
					}
					leftY -= 1.5f;
				}
			}
			for (StyledLine line : noteLines) {
				drawAlignedStyledLine(line, leftX, leftWidth, leftY - noteSize * 0.85f,
						noteSize, INK, TextAlign.CENTER);
				leftY -= noteLH;
			}

			String rawTitle = isBlank(config.title()) ? "Bộ đề ôn tập" : config.title();
			String rawSubtitle = config.subtitle() == null ? "" : config.subtitle();
			String rawMeta = resolveMetaLine(difficulty, questionCount);

			float rTitleSize = 10.5f;
			float rTitleLH = 14.5f;
			float rSubSize = 10.0f;
			float rSubLH = 14f;
			float rMetaSize = 9.5f;
			float rMetaLH = 13.5f;

			List<StyledLine> titleLines = wrapStyled(rawTitle, rTitleSize, rightWidth, rightWidth, true, false, false);
			List<StyledLine> subtitleLines = isBlank(PdfRichText.stripTags(rawSubtitle, config.richText()))
					? List.of()
					: wrapStyled(rawSubtitle, rSubSize, rightWidth, rightWidth, true, false, false);
			List<StyledLine> metaLines = isBlank(PdfRichText.stripTags(rawMeta, config.richText()))
					? List.of()
					: wrapStyled(rawMeta, rMetaSize, rightWidth, rightWidth, false, false, false);

			float rightY = topY;
			for (StyledLine line : titleLines) {
				drawAlignedStyledLine(line, rightX, rightWidth, rightY - rTitleSize * 0.85f,
						rTitleSize, INK, TextAlign.CENTER);
				rightY -= rTitleLH;
			}
			for (StyledLine line : subtitleLines) {
				drawAlignedStyledLine(line, rightX, rightWidth, rightY - rSubSize * 0.85f,
						rSubSize, INK, TextAlign.CENTER);
				rightY -= rSubLH;
			}
			for (StyledLine line : metaLines) {
				drawAlignedStyledLine(line, rightX, rightWidth, rightY - rMetaSize * 0.85f,
						rMetaSize, INK, TextAlign.CENTER);
				rightY -= rMetaLH;
			}
			if (header.rightDivider()) {
				float ruleW = Math.min(rightWidth * 0.45f, 130f);
				float ruleX = rightX + (rightWidth - ruleW) / 2f;
				drawLine(ruleX, rightY - 1.5f, ruleX + ruleW, rightY - 1.5f, INK, 0.8f);
				rightY -= 6f;
			}

			float leftHeight = topY - leftY;
			float rightHeight = topY - rightY;
			y = topY - Math.max(leftHeight, rightHeight) - (config.showStudentInfo() ? 10f : 16f);
		}

		private void drawSchoolFormHeader(String difficulty, int questionCount) throws IOException {
			String rawKicker = config.headerKicker();
			String rawSubtitle = config.subtitle() == null ? "" : config.subtitle();
			String rawTitle = isBlank(config.title()) ? "Bộ đề ôn tập" : config.title();
			String rawMeta = resolveMetaLine(difficulty, questionCount);

			float kickerSize = 10.5f;
			float kickerLH = 14.5f;
			float subSize = 10.0f;
			float subLH = 14.5f;
			float tSize = 13.0f;
			float tLH = 18f;
			float mSize = 9.5f;
			float mLH = 13.5f;

			float cursorY = y;
			List<StyledLine> kickerLines = isBlank(PdfRichText.stripTags(rawKicker, config.richText()))
					? List.of()
					: wrapStyled(rawKicker, kickerSize, contentWidth, contentWidth, true, false, false);
			for (StyledLine line : kickerLines) {
				drawAlignedStyledLine(line, marginX, contentWidth, cursorY - kickerSize * 0.85f,
						kickerSize, INK, config.headerKickerAlign());
				cursorY -= kickerLH;
			}
			if (!kickerLines.isEmpty()) cursorY -= 2f;

			List<StyledLine> subtitleLines = isBlank(PdfRichText.stripTags(rawSubtitle, config.richText()))
					? List.of()
					: wrapStyled(rawSubtitle, subSize, contentWidth, contentWidth, false, false, false);
			for (StyledLine line : subtitleLines) {
				drawAlignedStyledLine(line, marginX, contentWidth, cursorY - subSize * 0.85f,
						subSize, INK, config.subtitleAlign());
				cursorY -= subLH;
			}
			if (!subtitleLines.isEmpty()) cursorY -= 3f;

			List<StyledLine> titleLines = wrapStyled(rawTitle, tSize, contentWidth, contentWidth, true, false, false);
			for (StyledLine line : titleLines) {
				drawAlignedStyledLine(line, marginX, contentWidth, cursorY - tSize * 0.85f,
						tSize, INK, config.titleAlign());
				cursorY -= tLH;
			}

			List<StyledLine> metaLines = isBlank(PdfRichText.stripTags(rawMeta, config.richText()))
					? List.of()
					: wrapStyled(rawMeta, mSize, contentWidth, contentWidth, false, false, false);
			if (!metaLines.isEmpty()) {
				cursorY -= 2f;
				for (StyledLine line : metaLines) {
					drawAlignedStyledLine(line, marginX, contentWidth, cursorY - mSize * 0.85f,
							mSize, MUTED, config.metaAlign());
					cursorY -= mLH;
				}
			}

			y = cursorY - (config.showStudentInfo() ? 8f : 16f);
		}

		private String resolveMetaLine(String difficulty, int questionCount) {
			if (config.metaLine() != null) {
				return config.metaLine();
			}
			String subject = sanitizeSingleLine(PdfRichText.stripTags(config.subjectName(), config.richText()));
			String difficultyLabel = formatDifficulty(difficulty);
			String modeLabel = config.answerMode() ? "Đề kèm đáp án" : "Đề trắng";
			List<String> metaParts = new ArrayList<>();
			if (!subject.isEmpty()) metaParts.add("Môn học: " + subject);
			if (difficultyLabel != null) metaParts.add("Độ khó: " + difficultyLabel);
			metaParts.add("Số câu: " + questionCount + " câu");
			metaParts.add("Thời gian gợi ý: " + config.durationMinutes() + " phút");
			metaParts.add("Chế độ: " + modeLabel);
			return String.join("  ·  ", metaParts);
		}

		private void drawStudentInfoStrip() throws IOException {
			StudentInfoStyle style = config.examHeader().studentInfoStyle();
			if (style == StudentInfoStyle.PLAIN_EXAM) {
				drawPlainExamStudentRow();
				return;
			}
			if (style == StudentInfoStyle.SCORE_TABLE) {
				drawScoreTableStudentBox();
				return;
			}
			float innerWidth = contentWidth - 24f;
			List<StyledLine> lines;
			if (config.studentInfoText() != null) {
				if (PdfRichText.stripTags(config.studentInfoText(), config.richText()).isBlank()) {
					y -= 10f;
					return;
				}
				lines = wrapStyled(config.studentInfoText(), META_SIZE, innerWidth, innerWidth, false, false, false);
				if (lines.isEmpty()) {
					y -= 10f;
					return;
				}
			} else {
				lines = List.of(new StyledLine(List.of(
						new TextSpan(fitStudentInfoLine(innerWidth), false, false, false, ScriptPosition.NORMAL))));
			}

			float stripHeight = Math.max(28f, lines.size() * META_LINE_HEIGHT + 14f);
			float topY = y;
			float bottomY = topY - stripHeight;

			fillRect(marginX, bottomY, contentWidth, stripHeight, Color.WHITE);
			strokeRect(marginX, bottomY, contentWidth, stripHeight, BORDER, 0.75f);

			float textBlockHeight = lines.size() * META_LINE_HEIGHT;
			float cursorY = bottomY + (stripHeight + textBlockHeight) / 2f;
			for (StyledLine line : lines) {
				if (!line.isEmpty()) {
					float baseline = cursorY - META_SIZE * 0.88f - (META_LINE_HEIGHT - META_SIZE) / 2f;
					drawAlignedStyledLine(line, marginX + 12f, innerWidth, baseline, META_SIZE, MUTED,
							config.studentInfoAlign());
				}
				cursorY -= META_LINE_HEIGHT;
			}

			y = bottomY - 18f;
		}

		private void drawPlainExamStudentRow() throws IOException {
			ExamHeaderConfig header = config.examHeader();
			boolean hasExamCode = !isBlank(PdfRichText.stripTags(header.examCode(), config.richText()));
			float codeSize = 9.5f;
			float codeLH = 13.5f;
			List<StyledLine> codeLines = List.of();
			float codeBoxW = 0f;
			float codeBoxH = 0f;
			if (hasExamCode) {
				codeLines = wrapStyled(header.examCode(), codeSize, 110f, 110f, true, false, false);
				float codeTextW = 0f;
				for (StyledLine line : codeLines) {
					codeTextW = Math.max(codeTextW, styledWidth(line.spans(), codeSize));
				}
				codeBoxW = Math.min(130f, Math.max(92f, codeTextW + 22f));
				codeBoxH = Math.max(22f, codeLines.size() * codeLH + 8f);
			}

			float leftMaxW = hasExamCode ? (contentWidth - codeBoxW - 14f) : contentWidth;
			float infoSize = 10.0f;
			float infoLH = 14.5f;
			List<StyledLine> infoLines = List.of();
			if (config.studentInfoText() != null
					&& !PdfRichText.stripTags(config.studentInfoText(), config.richText()).isBlank()) {
				infoLines = wrapStyled(config.studentInfoText(), infoSize, leftMaxW, leftMaxW, false, false, false);
			}

			if (infoLines.isEmpty() && !hasExamCode) {
				y -= 6f;
				return;
			}

			float leftH = infoLines.size() * infoLH;
			float rowH = Math.max(leftH, codeBoxH);
			float topY = y;

			float leftStartY = topY - (rowH - leftH) / 2f;
			for (StyledLine line : infoLines) {
				if (!line.isEmpty()) {
					drawAlignedStyledLine(line, marginX, leftMaxW,
							leftStartY - infoSize * 0.85f - (infoLH - infoSize) / 2f,
							infoSize, INK, config.studentInfoAlign());
				}
				leftStartY -= infoLH;
			}

			if (hasExamCode) {
				float boxX = marginX + contentWidth - codeBoxW;
				float boxBottom = topY - (rowH + codeBoxH) / 2f;
				strokeRect(boxX, boxBottom, codeBoxW, codeBoxH, INK, 0.9f);
				float textH = codeLines.size() * codeLH;
				float codeCursor = boxBottom + (codeBoxH + textH) / 2f;
				for (StyledLine line : codeLines) {
					drawAlignedStyledLine(line, boxX, codeBoxW,
							codeCursor - codeSize * 0.88f - (codeLH - codeSize) / 2f,
							codeSize, INK, TextAlign.CENTER);
					codeCursor -= codeLH;
				}
			}

			y = topY - rowH - 14f;
		}

		private void drawScoreTableStudentBox() throws IOException {
			ExamHeaderConfig header = config.examHeader();
			float col1W = contentWidth * 0.44f;
			float col2W = contentWidth * 0.15f;
			float col3W = contentWidth - col1W - col2W;
			float col1X = marginX;
			float col2X = marginX + col1W;
			float col3X = col2X + col2W;

			float headSize = 10.0f;
			float headLH = 13.5f;
			List<StyledLine> h1 = wrapStyled(header.scoreLeftHeader(), headSize, col1W - 8f, col1W - 8f, true, false, false);
			List<StyledLine> h2 = wrapStyled(header.scoreMidHeader(), headSize, col2W - 8f, col2W - 8f, true, false, false);
			List<StyledLine> h3 = wrapStyled(header.scoreRightHeader(), headSize, col3W - 8f, col3W - 8f, true, false, false);
			int maxHeadLines = Math.max(1, Math.max(h1.size(), Math.max(h2.size(), h3.size())));
			float headerH = Math.max(22f, maxHeadLines * headLH + 8f);

			String bodyRaw = config.studentInfoText() != null
					? config.studentInfoText()
					: "Họ và tên: ..............................\nLớp: ...............";
			float bodySize = 10.0f;
			float bodyLH = 15.5f;
			List<StyledLine> bodyLines = isBlank(PdfRichText.stripTags(bodyRaw, config.richText()))
					? List.of()
					: wrapStyled(bodyRaw, bodySize, col1W - 14f, col1W - 14f, false, false, false);
			float bodyH = Math.max(52f, bodyLines.size() * bodyLH + 14f);

			float headBottom = y - headerH;
			float bodyBottom = headBottom - bodyH;

			fillRect(col1X, headBottom, contentWidth, headerH, TABLE_HEADER_BG);
			strokeRect(col1X, headBottom, col1W, headerH, INK, 0.75f);
			strokeRect(col2X, headBottom, col2W, headerH, INK, 0.75f);
			strokeRect(col3X, headBottom, col3W, headerH, INK, 0.75f);

			drawCenteredHeaderLines(h1, col1X, col1W, headBottom, headerH, headSize, headLH);
			drawCenteredHeaderLines(h2, col2X, col2W, headBottom, headerH, headSize, headLH);
			drawCenteredHeaderLines(h3, col3X, col3W, headBottom, headerH, headSize, headLH);

			strokeRect(col1X, bodyBottom, col1W, bodyH, INK, 0.75f);
			strokeRect(col2X, bodyBottom, col2W, bodyH, INK, 0.75f);
			strokeRect(col3X, bodyBottom, col3W, bodyH, INK, 0.75f);

			float cursorY = headBottom - 7f;
			for (StyledLine line : bodyLines) {
				if (!line.isEmpty()) {
					drawAlignedStyledLine(line, col1X + 7f, col1W - 14f, cursorY - bodySize * 0.85f,
							bodySize, INK, config.studentInfoAlign());
				}
				cursorY -= bodyLH;
			}

			y = bodyBottom - 16f;
		}

		private void drawCenteredHeaderLines(List<StyledLine> lines, float cellX, float cellW,
				float cellBottom, float cellH, float size, float lineH) throws IOException {
			if (lines.isEmpty()) return;
			float blockH = lines.size() * lineH;
			float cursor = cellBottom + (cellH + blockH) / 2f;
			for (StyledLine line : lines) {
				drawAlignedStyledLine(line, cellX + 4f, cellW - 8f,
						cursor - size * 0.88f - (lineH - size) / 2f, size, INK, TextAlign.CENTER);
				cursor -= lineH;
			}
		}

		private String fitStudentInfoLine(float maxWidth) throws IOException {
			String nameLabel = "Họ và tên: ";
			String tail = "    Ngày làm bài: ..../..../........    Điểm: ............";
			int nameDots = 50;
			String candidate = nameLabel + ".".repeat(nameDots) + tail;
			while (nameDots > 12 && textWidth(candidate, META_SIZE) > maxWidth) {
				nameDots -= 2;
				candidate = nameLabel + ".".repeat(nameDots) + tail;
			}
			if (textWidth(candidate, META_SIZE) > maxWidth) {
				candidate = nameLabel + ".".repeat(nameDots) + "    Ngày: ..../..../....    Điểm: ........";
			}
			return candidate;
		}

		private void drawQuestion(int index, Question question, boolean drawDivider) throws IOException {
			String prefixLabel = sanitizeSingleLine(config.questionPrefix());
			if (prefixLabel.isEmpty()) prefixLabel = "Câu";
			String prefix = prefixLabel + " " + index + ". ";
			float prefixWidth = textWidth(prefix, metrics.bodySize) + 1.5f;

			List<StyledLine> stemLines = wrapStyled(question.content(), metrics.bodySize,
					contentWidth - prefixWidth, contentWidth, config.boldQuestions(), false, false);
			if (stemLines.isEmpty()) stemLines = List.of(new StyledLine(List.of()));

			Map<String, String> rawOptions = new HashMap<>();
			for (String key : OPTION_KEYS) {
				rawOptions.put(key, question.options() == null ? "" : question.options().getOrDefault(key, ""));
			}

			float colWidth = (contentWidth - OPTION_INDENT - COL_GAP) / 2f;
			float colTextWidth = colWidth - optionLabelWidth;
			String correct = safeTrim(question.correctAnswer()).toUpperCase(Locale.ROOT);

			boolean twoColumn = switch (config.optionLayout()) {
				case SINGLE -> false;
				case TWO_COLUMN -> colTextWidth > 20f;
				case AUTO -> canUseTwoColumns(rawOptions, colTextWidth);
			};

			float optionWrapWidth = twoColumn ? colTextWidth : (contentWidth - OPTION_INDENT - optionLabelWidth);
			Map<String, List<StyledLine>> wrappedOptions = new HashMap<>();
			for (String key : OPTION_KEYS) {
				boolean isCorrect = config.answerMode() && key.equals(correct);
				List<StyledLine> lines = wrapStyled(rawOptions.get(key), metrics.bodySize,
						optionWrapWidth, optionWrapWidth, isCorrect, false, false);
				wrappedOptions.put(key, lines.isEmpty() ? List.of(new StyledLine(List.of())) : lines);
			}

			float optionsHeight = measureOptionsHeight(twoColumn, wrappedOptions);
			List<CalloutLine> calloutLines = config.answerMode() ? buildCalloutLines(question) : List.of();
			boolean hasCallout = !calloutLines.isEmpty();
			float calloutTotalHeight = 0f;
			if (hasCallout) {
				for (CalloutLine line : calloutLines) calloutTotalHeight += line.lineHeight();
				calloutTotalHeight += 2 * CALLOUT_PAD_Y;
			}

			float figureHeight = PdfFigureRenderer.measureHeight(question.figure());
			float figureGap = figureHeight > 0f ? 6f : 0f;
			float dividerHeight = drawDivider
					? (config.showQuestionDivider() ? DIVIDER_SPACE_BEFORE + DIVIDER_SPACE_AFTER : 10f)
					: 8f;
			float blockHeight = stemLines.size() * metrics.lineHeight
					+ figureHeight + figureGap
					+ STEM_TO_OPTIONS_GAP
					+ optionsHeight
					+ (hasCallout ? CALLOUT_GAP_TOP + calloutTotalHeight : 0f)
					+ dividerHeight;

			if (blockHeight <= usableHeight && y - blockHeight < marginBottom) {
				newPage();
			}

			for (int i = 0; i < stemLines.size(); i++) {
				if (y - metrics.lineHeight < marginBottom) newPage();
				float baseline = y - metrics.bodySize * 0.85f;
				if (i == 0) {
					float firstWidth = prefixWidth
							+ (stemLines.get(i).isEmpty() ? 0f : styledWidth(stemLines.get(i).spans(), metrics.bodySize));
					float startX = switch (question.align()) {
						case CENTER -> marginX + Math.max(0f, (contentWidth - firstWidth) / 2f);
						case RIGHT -> marginX + Math.max(0f, contentWidth - firstWidth);
						case LEFT -> marginX;
					};
					drawText(prefix, startX, baseline, metrics.bodySize, palette.accent, true);
					if (!stemLines.get(i).isEmpty()) {
						drawStyledLine(stream, stemLines.get(i), startX + prefixWidth, baseline,
								metrics.bodySize, INK);
					}
				} else if (!stemLines.get(i).isEmpty()) {
					drawAlignedStyledLine(stemLines.get(i), marginX, contentWidth, baseline,
							metrics.bodySize, INK, question.align());
				}
				y -= metrics.lineHeight;
			}
			if (figureHeight > 0f) {
				if (y - (figureHeight + figureGap) < marginBottom) {
					newPage();
				}
				y -= 3f;
				PdfFigureRenderer.RichTextHelper textHelper = new PdfFigureRenderer.RichTextHelper() {
					@Override
					public float width(String text, float size) throws IOException {
						return textWidth(sanitizeText(text), size);
					}

					@Override
					public void draw(String text, float xPos, float yPos, float size, Color color,
							boolean bold, boolean italic) throws IOException {
						drawTextOn(stream, sanitizeText(text), xPos, yPos, size, color, bold, italic);
					}
				};
				PdfFigureRenderer.draw(stream, question.figure(), marginX, y, contentWidth, textHelper);
				y -= (figureHeight + 3f);
			}
			y -= STEM_TO_OPTIONS_GAP;

			if (twoColumn) {
				drawTwoColumnOptions(wrappedOptions, correct, colWidth);
			} else {
				drawSingleColumnOptions(wrappedOptions, correct);
			}

			if (hasCallout) {
				if (y - (CALLOUT_GAP_TOP + metrics.calloutLineHeight + 2 * CALLOUT_PAD_Y) < marginBottom) {
					newPage();
				} else {
					y -= CALLOUT_GAP_TOP;
				}
				drawCalloutBox(calloutLines);
			}

			if (drawDivider) {
				if (config.showQuestionDivider() && y - (DIVIDER_SPACE_BEFORE + DIVIDER_SPACE_AFTER) >= marginBottom) {
					float lineY = y - DIVIDER_SPACE_BEFORE;
					drawLine(marginX, lineY, marginX + contentWidth, lineY, DIVIDER, 0.5f);
					y -= (DIVIDER_SPACE_BEFORE + DIVIDER_SPACE_AFTER);
				} else if (!config.showQuestionDivider() && y - 10f >= marginBottom) {
					y -= 10f;
				} else {
					y -= 4f;
				}
			} else {
				y -= 8f;
			}
		}

		private boolean canUseTwoColumns(Map<String, String> rawOptions, float colTextWidth) throws IOException {
			if (colTextWidth <= 20f) return false;
			for (String key : OPTION_KEYS) {
				String value = rawOptions.getOrDefault(key, "");
				List<List<TextSpan>> paras = PdfRichText.parseParagraphs(
						value, config.richText(), false, false, false, this::sanitizeText);
				if (paras.size() > 1) return false;
				if (!paras.isEmpty() && styledWidth(paras.get(0), metrics.bodySize) > colTextWidth) return false;
			}
			return true;
		}

		private float measureOptionsHeight(boolean twoColumn, Map<String, List<StyledLine>> wrappedOptions) {
			if (twoColumn) {
				int row1 = Math.max(wrappedOptions.get("A").size(), wrappedOptions.get("B").size());
				int row2 = Math.max(wrappedOptions.get("C").size(), wrappedOptions.get("D").size());
				return (row1 + row2) * metrics.lineHeight + OPTION_ROW_GAP;
			}
			float height = 0f;
			for (int i = 0; i < OPTION_KEYS.size(); i++) {
				height += wrappedOptions.get(OPTION_KEYS.get(i)).size() * metrics.lineHeight;
				if (i < OPTION_KEYS.size() - 1) height += OPTION_ROW_GAP;
			}
			return height;
		}

		private void drawTwoColumnOptions(Map<String, List<StyledLine>> wrappedOptions, String correct, float colWidth)
				throws IOException {
			float leftX = marginX + OPTION_INDENT;
			float rightX = marginX + OPTION_INDENT + colWidth + COL_GAP;
			for (int row = 0; row < 2; row++) {
				String leftKey = OPTION_KEYS.get(row * 2);
				String rightKey = OPTION_KEYS.get(row * 2 + 1);
				List<StyledLine> leftLines = wrappedOptions.get(leftKey);
				List<StyledLine> rightLines = wrappedOptions.get(rightKey);
				int totalRowLines = Math.max(leftLines.size(), rightLines.size());
				float fullRowHeight = totalRowLines * metrics.lineHeight;
				if (fullRowHeight <= usableHeight && y - fullRowHeight < marginBottom) newPage();

				boolean leftHighlight = config.answerMode() && leftKey.equals(correct);
				boolean rightHighlight = config.answerMode() && rightKey.equals(correct);
				int lineIdx = 0;
				while (lineIdx < totalRowLines) {
					if (y - metrics.lineHeight < marginBottom) newPage();
					int availableLines = Math.max(1, (int) Math.floor((y - marginBottom) / metrics.lineHeight));
					int sliceEnd = Math.min(totalRowLines, lineIdx + availableLines);
					if (leftHighlight && lineIdx < leftLines.size()) {
						int leftSlice = Math.min(leftLines.size(), sliceEnd) - lineIdx;
						fillRect(leftX - 4f, y - leftSlice * metrics.lineHeight, colWidth + 4f,
								leftSlice * metrics.lineHeight, palette.answerBg);
					}
					if (rightHighlight && lineIdx < rightLines.size()) {
						int rightSlice = Math.min(rightLines.size(), sliceEnd) - lineIdx;
						fillRect(rightX - 4f, y - rightSlice * metrics.lineHeight, colWidth + 4f,
								rightSlice * metrics.lineHeight, palette.answerBg);
					}
					for (int j = lineIdx; j < sliceEnd; j++) {
						float baseline = y - metrics.bodySize * 0.85f;
						if (j < leftLines.size()) {
							drawOptionLine(leftKey, leftLines.get(j), j == 0, leftX, baseline, leftHighlight);
						}
						if (j < rightLines.size()) {
							drawOptionLine(rightKey, rightLines.get(j), j == 0, rightX, baseline, rightHighlight);
						}
						y -= metrics.lineHeight;
					}
					lineIdx = sliceEnd;
				}
				if (row == 0) y -= OPTION_ROW_GAP;
			}
		}

		private void drawOptionLine(String key, StyledLine line, boolean showLabel, float x, float baseline,
				boolean highlight) throws IOException {
			Color textColor = highlight ? palette.answerText : INK;
			if (showLabel) drawText(key + ". ", x, baseline, metrics.bodySize, textColor, true);
			if (!line.isEmpty()) drawStyledLine(stream, line, x + optionLabelWidth, baseline, metrics.bodySize, textColor);
		}

		private void drawSingleColumnOptions(Map<String, List<StyledLine>> wrappedOptions, String correct)
				throws IOException {
			float labelX = marginX + OPTION_INDENT;
			float textX = labelX + optionLabelWidth;
			for (int i = 0; i < OPTION_KEYS.size(); i++) {
				String key = OPTION_KEYS.get(i);
				List<StyledLine> lines = wrappedOptions.get(key);
				boolean highlight = config.answerMode() && key.equals(correct);
				Color textColor = highlight ? palette.answerText : INK;

				int lineIndex = 0;
				while (lineIndex < lines.size()) {
					if (y - metrics.lineHeight < marginBottom) newPage();
					int availableLines = Math.max(1, (int) Math.floor((y - marginBottom) / metrics.lineHeight));
					int sliceEnd = Math.min(lines.size(), lineIndex + availableLines);
					float sliceHeight = (sliceEnd - lineIndex) * metrics.lineHeight;
					if (highlight) {
						fillRect(labelX - 4f, y - sliceHeight, contentWidth - OPTION_INDENT + 4f, sliceHeight,
								palette.answerBg);
					}
					for (int j = lineIndex; j < sliceEnd; j++) {
						float baseline = y - metrics.bodySize * 0.85f;
						if (j == 0) drawText(key + ". ", labelX, baseline, metrics.bodySize, textColor, true);
						if (!lines.get(j).isEmpty()) {
							drawStyledLine(stream, lines.get(j), textX, baseline, metrics.bodySize, textColor);
						}
						y -= metrics.lineHeight;
					}
					lineIndex = sliceEnd;
				}
				if (i < OPTION_KEYS.size() - 1) y -= OPTION_ROW_GAP;
			}
		}

		private List<CalloutLine> buildCalloutLines(Question question) throws IOException {
			String explanation = config.showExplanation() && question.explanation() != null
					? question.explanation().trim() : "";
			String sourceRef = config.showSourceReference() && question.sourceReference() != null
					? question.sourceReference().trim() : "";
			if (PdfRichText.stripTags(explanation, config.richText()).isBlank()
					&& PdfRichText.stripTags(sourceRef, config.richText()).isBlank()) {
				return List.of();
			}

			List<CalloutLine> result = new ArrayList<>();
			float innerWidth = contentWidth - OPTION_INDENT - 2 * CALLOUT_PAD_X - CALLOUT_BAR_WIDTH;
			String correctAnswer = safeTrim(question.correctAnswer()).toUpperCase(Locale.ROOT);
			result.add(new CalloutLine("",
					new StyledLine(List.of(new TextSpan("Đáp án đúng: " + correctAnswer, true, false, false,
							ScriptPosition.NORMAL))),
					metrics.calloutSize, metrics.calloutLineHeight, palette.answerText, palette.answerText, true));

			if (!PdfRichText.stripTags(explanation, config.richText()).isBlank()) {
				String expPrefix = "Giải thích: ";
				float expPrefixWidth = textWidth(expPrefix, metrics.calloutSize) + 1.5f;
				List<StyledLine> expLines = wrapStyled(explanation, metrics.calloutSize,
						innerWidth - expPrefixWidth, innerWidth, false, false, false);
				for (int i = 0; i < expLines.size(); i++) {
					result.add(new CalloutLine(i == 0 ? expPrefix : "", expLines.get(i),
							metrics.calloutSize, metrics.calloutLineHeight, INK, INK, true));
				}
			}
			if (!PdfRichText.stripTags(sourceRef, config.richText()).isBlank()) {
				String refPrefix = "Tham chiếu: ";
				float refPrefixWidth = textWidth(refPrefix, metrics.refSize) + 1.5f;
				List<StyledLine> refLines = wrapStyled(sourceRef, metrics.refSize,
						innerWidth - refPrefixWidth, innerWidth, false, false, false);
				for (int i = 0; i < refLines.size(); i++) {
					result.add(new CalloutLine(i == 0 ? refPrefix : "", refLines.get(i),
							metrics.refSize, metrics.refLineHeight, MUTED, MUTED, true));
				}
			}
			return result;
		}

		private void drawCalloutBox(List<CalloutLine> lines) throws IOException {
			float boxX = marginX + OPTION_INDENT;
			float boxWidth = contentWidth - OPTION_INDENT;
			float textBaseX = boxX + CALLOUT_BAR_WIDTH + CALLOUT_PAD_X;
			int index = 0;
			while (index < lines.size()) {
				if (y - (lines.get(index).lineHeight() + 2 * CALLOUT_PAD_Y) < marginBottom) newPage();
				float remaining = y - marginBottom - 2 * CALLOUT_PAD_Y;
				float sliceContentHeight = 0f;
				int end = index;
				while (end < lines.size()) {
					float lineH = lines.get(end).lineHeight();
					if (end > index && sliceContentHeight + lineH > remaining) break;
					sliceContentHeight += lineH;
					end++;
				}
				float boxTop = y;
				float boxHeight = sliceContentHeight + 2 * CALLOUT_PAD_Y;
				float boxBottom = boxTop - boxHeight;
				fillRect(boxX, boxBottom, boxWidth, boxHeight, palette.answerBg);
				fillRect(boxX, boxBottom, CALLOUT_BAR_WIDTH, boxHeight, palette.answerAccent);
				float cursorY = boxTop - CALLOUT_PAD_Y;
				for (int i = index; i < end; i++) {
					CalloutLine line = lines.get(i);
					float baseline = cursorY - line.size() * 0.85f;
					float textX = textBaseX;
					if (!line.prefix().isEmpty()) {
						drawText(line.prefix(), textBaseX, baseline, line.size(), line.prefixColor(), line.prefixBold());
						textX += textWidth(line.prefix(), line.size()) + 1.5f;
					}
					if (!line.styled().isEmpty()) {
						drawStyledLine(stream, line.styled(), textX, baseline, line.size(), line.textColor());
					}
					cursorY -= line.lineHeight();
				}
				y = boxBottom;
				index = end;
			}
		}

		private void drawAnswerKeyTable(List<Question> questions) throws IOException {
			if (questions.isEmpty()) return;
			String headingText = config.answerKeyTitle();
			boolean hasHeading = !isBlank(PdfRichText.stripTags(headingText, config.richText()));
			String prefixLabel = sanitizeSingleLine(config.questionPrefix());
			if (prefixLabel.isEmpty()) prefixLabel = "Câu";

			int rows = (int) Math.ceil((double) questions.size() / ANSWER_KEY_COLS);
			float headingHeight = hasHeading ? (12f + ANSWER_KEY_HEADING_SIZE + 8f) : 12f;
			float totalHeight = headingHeight + rows * ANSWER_KEY_CELL_HEIGHT;
			if (totalHeight <= usableHeight && y - totalHeight < marginBottom) newPage();
			else if (y - (headingHeight + ANSWER_KEY_CELL_HEIGHT) < marginBottom) newPage();

			y -= 12f;
			if (hasHeading) {
				List<StyledLine> headingLines = wrapStyled(headingText, ANSWER_KEY_HEADING_SIZE,
						contentWidth, contentWidth, true, false, false);
				for (StyledLine line : headingLines) {
					drawAlignedStyledLine(line, marginX, contentWidth, y - ANSWER_KEY_HEADING_SIZE * 0.85f,
							ANSWER_KEY_HEADING_SIZE, palette.accent, config.answerKeyAlign());
					y -= ANSWER_KEY_HEADING_SIZE + 4f;
				}
				y -= 4f;
			}

			float cellWidth = contentWidth / ANSWER_KEY_COLS;
			for (int row = 0; row < rows; row++) {
				if (y - ANSWER_KEY_CELL_HEIGHT < marginBottom) newPage();
				float cellTop = y;
				float cellBottom = cellTop - ANSWER_KEY_CELL_HEIGHT;
				Color rowBg = (row % 2 == 0) ? TABLE_HEADER_BG : Color.WHITE;
				for (int col = 0; col < ANSWER_KEY_COLS; col++) {
					int questionIdx = row * ANSWER_KEY_COLS + col;
					float cellX = marginX + col * cellWidth;
					fillRect(cellX, cellBottom, cellWidth, ANSWER_KEY_CELL_HEIGHT, rowBg);
					strokeRect(cellX, cellBottom, cellWidth, ANSWER_KEY_CELL_HEIGHT, BORDER, 0.5f);
					if (questionIdx < questions.size()) {
						String label = prefixLabel + " " + (questionIdx + 1) + ": ";
						String answer = safeTrim(questions.get(questionIdx).correctAnswer()).toUpperCase(Locale.ROOT);
						float totalTextWidth = textWidth(label, ANSWER_KEY_FONT_SIZE)
								+ textWidth(answer, ANSWER_KEY_FONT_SIZE);
						float startX = cellX + (cellWidth - totalTextWidth) / 2f;
						float baseline = cellBottom + (ANSWER_KEY_CELL_HEIGHT - ANSWER_KEY_FONT_SIZE * 0.72f) / 2f;
						drawText(label, startX, baseline, ANSWER_KEY_FONT_SIZE, INK, true);
						drawText(answer, startX + textWidth(label, ANSWER_KEY_FONT_SIZE), baseline,
								ANSWER_KEY_FONT_SIZE, palette.answerText, true);
					}
				}
				y = cellBottom;
			}
		}

		private void drawFooters() throws IOException {
			int totalPages = document.getNumberOfPages();
			String leftText;
			if (config.footerText() != null) {
				leftText = truncateToWidth(
						sanitizeSingleLine(PdfRichText.stripTags(config.footerText(), config.richText())),
						FOOTER_FONT_SIZE, FOOTER_TITLE_MAX_WIDTH);
			} else {
				String modeLabel = config.answerMode() ? "Đề kèm đáp án" : "Đề trắng";
				String cleanTitle = truncateToWidth(
						sanitizeSingleLine(PdfRichText.stripTags(config.title(), config.richText())),
						FOOTER_FONT_SIZE, FOOTER_TITLE_MAX_WIDTH);
				leftText = cleanTitle.isEmpty() ? modeLabel : cleanTitle + "  ·  " + modeLabel;
			}
			for (int i = 0; i < totalPages; i++) {
				PDPage target = document.getPage(i);
				try (PDPageContentStream footer = new PDPageContentStream(
						document, target, PDPageContentStream.AppendMode.APPEND, true, true)) {
					footer.setStrokingColor(DIVIDER);
					footer.setLineWidth(0.5f);
					footer.moveTo(marginX, FOOTER_LINE_Y);
					footer.lineTo(PAGE_WIDTH - marginX, FOOTER_LINE_Y);
					footer.stroke();
					if (!leftText.isEmpty()) {
						drawTextOn(footer, leftText, marginX, FOOTER_TEXT_Y, FOOTER_FONT_SIZE, MUTED, false, false);
					}
					String pageText = "Trang " + (i + 1) + " / " + totalPages;
					float pageTextWidth = textWidth(pageText, FOOTER_FONT_SIZE);
					drawTextOn(footer, pageText, PAGE_WIDTH - marginX - pageTextWidth, FOOTER_TEXT_Y,
							FOOTER_FONT_SIZE, MUTED, false, false);
				}
			}
		}

		private List<StyledLine> wrapStyled(String raw, float baseSize, float firstLineWidth, float otherLineWidth,
				boolean baseBold, boolean baseItalic, boolean baseUnderline) throws IOException {
			List<List<TextSpan>> paragraphs = PdfRichText.parseParagraphs(
					raw, config.richText(), baseBold, baseItalic, baseUnderline, this::sanitizeText);
			List<StyledLine> result = new ArrayList<>();
			for (List<TextSpan> paragraph : paragraphs) {
				if (paragraph.isEmpty()) {
					if (paragraphs.size() > 1) result.add(new StyledLine(List.of()));
					continue;
				}
				List<StyledChunk> chunks = tokenizeParagraph(paragraph);
				List<TextSpan> currentLine = new ArrayList<>();
				float currentWidth = 0f;
				for (StyledChunk chunk : chunks) {
					float activeMax = result.isEmpty() ? firstLineWidth : otherLineWidth;
					float chunkWidth = styledWidth(chunk.spans(), baseSize);
					if (chunk.whitespace()) {
						if (!currentLine.isEmpty()) {
							if (currentWidth + chunkWidth <= activeMax) {
								for (TextSpan s : chunk.spans()) PdfRichText.appendSpan(currentLine, s);
								currentWidth += chunkWidth;
							} else {
								result.add(new StyledLine(currentLine));
								currentLine = new ArrayList<>();
								currentWidth = 0f;
							}
						}
						continue;
					}
					if (!currentLine.isEmpty() && currentWidth + chunkWidth > activeMax) {
						result.add(new StyledLine(currentLine));
						currentLine = new ArrayList<>();
						currentWidth = 0f;
						activeMax = otherLineWidth;
					}
					if (currentLine.isEmpty() && result.isEmpty() && firstLineWidth < otherLineWidth
							&& chunkWidth > firstLineWidth && chunkWidth <= otherLineWidth) {
						result.add(new StyledLine(List.of()));
						activeMax = otherLineWidth;
					}
					if (chunkWidth <= activeMax) {
						for (TextSpan s : chunk.spans()) PdfRichText.appendSpan(currentLine, s);
						currentWidth += chunkWidth;
					} else {
						currentLine = appendOversizedCluster(chunk.spans(), currentLine, result, baseSize,
								firstLineWidth, otherLineWidth);
						currentWidth = styledWidth(currentLine, baseSize);
					}
				}
				if (!currentLine.isEmpty()) result.add(new StyledLine(currentLine));
			}
			return result;
		}

		private List<TextSpan> appendOversizedCluster(List<TextSpan> clusterSpans, List<TextSpan> currentLine,
				List<StyledLine> lines, float baseSize, float firstLineWidth, float otherLineWidth) throws IOException {
			float lineWidth = styledWidth(currentLine, baseSize);
			for (TextSpan span : clusterSpans) {
				float effSize = effectiveSize(baseSize, span.script());
				String text = span.text();
				int offset = 0;
				while (offset < text.length()) {
					float activeMax = lines.isEmpty() ? firstLineWidth : otherLineWidth;
					int codePoint = text.codePointAt(offset);
					String glyph = new String(Character.toChars(codePoint));
					float glyphWidth = textWidth(glyph, effSize);
					if (!currentLine.isEmpty() && lineWidth + glyphWidth > activeMax) {
						lines.add(new StyledLine(currentLine));
						currentLine = new ArrayList<>();
						lineWidth = 0f;
					}
					PdfRichText.appendSpan(currentLine,
							new TextSpan(glyph, span.bold(), span.italic(), span.underline(), span.script()));
					lineWidth += glyphWidth;
					offset += Character.charCount(codePoint);
				}
			}
			return currentLine;
		}

		private List<StyledChunk> tokenizeParagraph(List<TextSpan> paragraph) {
			List<StyledChunk> chunks = new ArrayList<>();
			for (TextSpan span : paragraph) {
				String text = span.text();
				int i = 0;
				while (i < text.length()) {
					boolean isWs = Character.isWhitespace(text.codePointAt(i));
					int start = i;
					while (i < text.length() && Character.isWhitespace(text.codePointAt(i)) == isWs) {
						i += Character.charCount(text.codePointAt(i));
					}
					String slice = text.substring(start, i);
					TextSpan part = new TextSpan(slice, span.bold(), span.italic(), span.underline(), span.script());
					if (!chunks.isEmpty() && chunks.get(chunks.size() - 1).whitespace() == isWs) {
						PdfRichText.appendSpan(chunks.get(chunks.size() - 1).spans(), part);
					} else {
						List<TextSpan> list = new ArrayList<>();
						list.add(part);
						chunks.add(new StyledChunk(isWs, list));
					}
				}
			}
			return chunks;
		}

		private void drawAlignedStyledLine(StyledLine line, float startX, float maxWidth, float baseline,
				float baseSize, Color color, TextAlign align) throws IOException {
			if (line.isEmpty()) return;
			float width = styledWidth(line.spans(), baseSize);
			float x = switch (align) {
				case CENTER -> startX + Math.max(0f, (maxWidth - width) / 2f);
				case RIGHT -> startX + Math.max(0f, maxWidth - width);
				case LEFT -> startX;
			};
			drawStyledLine(stream, line, x, baseline, baseSize, color);
		}

		private void drawStyledLine(PDPageContentStream target, StyledLine line, float x, float baseline,
				float baseSize, Color color) throws IOException {
			float cursorX = x;
			for (TextSpan span : line.spans()) {
				if (span.text().isEmpty()) continue;
				float effSize = effectiveSize(baseSize, span.script());
				float offsetY = switch (span.script()) {
					case SUPERSCRIPT -> baseSize * SUP_OFFSET_RATIO;
					case SUBSCRIPT -> baseSize * SUB_OFFSET_RATIO;
					case NORMAL -> 0f;
				};
				float spanBaseline = baseline + offsetY;
				float width = textWidth(span.text(), effSize);
				drawTextOn(target, span.text(), cursorX, spanBaseline, effSize, color, span.bold(), span.italic());
				if (span.underline()) {
					float lineY = spanBaseline - effSize * 0.14f;
					target.setStrokingColor(color);
					target.setLineWidth(Math.max(0.55f, effSize * 0.055f));
					target.moveTo(cursorX, lineY);
					target.lineTo(cursorX + width, lineY);
					target.stroke();
				}
				cursorX += width;
			}
		}

		private float effectiveSize(float baseSize, ScriptPosition script) {
			return script == ScriptPosition.NORMAL ? baseSize : baseSize * SCRIPT_SCALE;
		}

		private float styledWidth(List<TextSpan> spans, float baseSize) throws IOException {
			float total = 0f;
			for (TextSpan span : spans) {
				total += textWidth(span.text(), effectiveSize(baseSize, span.script()));
			}
			return total;
		}

		private String truncateToWidth(String text, float size, float maxWidth) throws IOException {
			if (text == null || text.isEmpty()) return "";
			if (textWidth(text, size) <= maxWidth) return text;
			String ellipsis = "...";
			float ellipsisWidth = textWidth(ellipsis, size);
			StringBuilder result = new StringBuilder();
			float width = 0f;
			for (int offset = 0; offset < text.length();) {
				int codePoint = text.codePointAt(offset);
				String ch = new String(Character.toChars(codePoint));
				float chWidth = textWidth(ch, size);
				if (width + chWidth + ellipsisWidth > maxWidth) break;
				result.append(ch);
				width += chWidth;
				offset += Character.charCount(codePoint);
			}
			return result.toString().trim() + ellipsis;
		}

		private String sanitizeSingleLine(String text) {
			if (text == null) return "";
			return sanitizeText(text).replaceAll("\\R+", " ").replaceAll("\\s{2,}", " ").trim();
		}

		private String sanitizeText(String text) {
			if (text == null || text.isEmpty()) return "";
			String normalized = Normalizer.normalize(text, Normalizer.Form.NFC);
			StringBuilder result = new StringBuilder(normalized.length());
			for (int offset = 0; offset < normalized.length();) {
				int codePoint = normalized.codePointAt(offset);
				offset += Character.charCount(codePoint);
				if (codePoint == '\n' || codePoint == '\r') {
					result.appendCodePoint(codePoint);
				} else if (codePoint == '\t') {
					result.append("    ");
				} else if (codePoint == '\u00A0' || codePoint == '\u202F' || codePoint == '\u2007') {
					result.append(' ');
				} else if (codePoint == '\u200B' || codePoint == '\u200C' || codePoint == '\u200D'
						|| codePoint == '\uFEFF' || codePoint == '\u00AD') {
					// Strip invisible formatting characters
				} else if (Character.isISOControl(codePoint)) {
					result.append(' ');
				} else if (supportsCodePoint(codePoint)) {
					result.appendCodePoint(codePoint);
				} else if (codePoint == '\u2260') {
					result.append("!=");
				} else if (codePoint == '\u2209') {
					result.append(" không thuộc ");
				} else {
					result.append('?');
				}
			}
			return result.toString();
		}

		private PDType0Font resolveFont(int codePoint) {
			if (fontLookupCache.containsKey(codePoint)) {
				return fontLookupCache.get(codePoint);
			}
			PDType0Font matched = null;
			for (PDType0Font candidate : fonts) {
				CmapLookup cmap = candidate.getCmapLookup();
				if (cmap != null && cmap.getGlyphId(codePoint) == 0) {
					continue;
				}
				try {
					candidate.encode(new String(Character.toChars(codePoint)));
					matched = candidate;
					break;
				} catch (IllegalArgumentException | IOException ignored) {
					// Try next fallback font
				}
			}
			fontLookupCache.put(codePoint, matched);
			return matched;
		}

		private boolean supportsCodePoint(int codePoint) {
			return glyphSupportCache.computeIfAbsent(codePoint, cp -> resolveFont(cp) != null);
		}

		private record FontRun(PDType0Font font, String text) { }

		private List<FontRun> splitByFont(String text) {
			List<FontRun> runs = new ArrayList<>();
			if (text == null || text.isEmpty()) {
				return runs;
			}
			PDType0Font currentFont = null;
			StringBuilder buf = new StringBuilder();
			for (int offset = 0; offset < text.length();) {
				int cp = text.codePointAt(offset);
				offset += Character.charCount(cp);
				PDType0Font f = resolveFont(cp);
				if (f == null) {
					f = primaryFont;
				}
				if (currentFont == null || currentFont != f) {
					if (!buf.isEmpty()) {
						runs.add(new FontRun(currentFont, buf.toString()));
						buf.setLength(0);
					}
					currentFont = f;
				}
				buf.appendCodePoint(cp);
			}
			if (!buf.isEmpty()) {
				runs.add(new FontRun(currentFont, buf.toString()));
			}
			return runs;
		}

		private float textWidth(String text, float size) throws IOException {
			if (text == null || text.isEmpty()) return 0f;
			float total = 0f;
			for (FontRun run : splitByFont(text)) {
				total += run.font().getStringWidth(run.text()) * size / 1000f;
			}
			return total;
		}

		private void drawText(String text, float x, float yPos, float size, Color color, boolean bold)
				throws IOException {
			drawTextOn(stream, text, x, yPos, size, color, bold, false);
		}

		private void drawTextOn(PDPageContentStream target, String text, float x, float yPos, float size,
				Color color, boolean bold, boolean italic) throws IOException {
			if (text == null || text.isEmpty()) return;
			float cursorX = x;
			for (FontRun run : splitByFont(text)) {
				PDType0Font runFont = run.font();
				float runWidth = runFont.getStringWidth(run.text()) * size / 1000f;
				target.beginText();
				target.setFont(runFont, size);
				target.setNonStrokingColor(color);
				if (bold) {
					target.setStrokingColor(color);
					target.setLineWidth(size * 0.026f);
					target.setLineJoinStyle(1);
					target.setRenderingMode(RenderingMode.FILL_STROKE);
				} else {
					target.setRenderingMode(RenderingMode.FILL);
				}
				if (italic) {
					target.setTextMatrix(new Matrix(1f, 0f, ITALIC_SHEAR, 1f, cursorX, yPos));
				} else {
					target.newLineAtOffset(cursorX, yPos);
				}
				target.showText(run.text());
				target.endText();
				if (bold) target.setRenderingMode(RenderingMode.FILL);
				cursorX += runWidth;
			}
		}

		private void fillRect(float x, float yBottom, float width, float height, Color color) throws IOException {
			stream.setNonStrokingColor(color);
			stream.addRect(x, yBottom, width, height);
			stream.fill();
		}

		private void strokeRect(float x, float yBottom, float width, float height, Color color, float lineWidth)
				throws IOException {
			stream.setStrokingColor(color);
			stream.setLineWidth(lineWidth);
			stream.addRect(x, yBottom, width, height);
			stream.stroke();
		}

		private void drawLine(float x1, float y1, float x2, float y2, Color color, float lineWidth) throws IOException {
			stream.setStrokingColor(color);
			stream.setLineWidth(lineWidth);
			stream.moveTo(x1, y1);
			stream.lineTo(x2, y2);
			stream.stroke();
		}

		private void newPage() throws IOException {
			closePage();
			page = new PDPage(PDRectangle.A4);
			document.addPage(page);
			stream = new PDPageContentStream(document, page);
			y = PAGE_HEIGHT - MARGIN_TOP;
		}

		private void closePage() throws IOException {
			if (stream != null) {
				stream.close();
				stream = null;
			}
		}
	}
}
