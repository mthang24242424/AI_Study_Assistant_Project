package vn.studyassistant.export.dto;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record PdfExportRequest(
		@NotBlank String mode,
		@Size(max = 500) String title,
		@Size(max = 500) String subtitle,
		@Size(max = 100) String subjectName,
		@Min(1) @Max(600) Integer durationMinutes,
		Boolean showStudentInfo,
		@Pattern(regexp = "AUTO|SINGLE|TWO_COLUMN") String optionLayout,
		@Pattern(regexp = "SMALL|MEDIUM|LARGE") String fontScale,
		@Pattern(regexp = "INDIGO|EMERALD|MONOCHROME") String accentTheme,
		Boolean showExplanation,
		Boolean showSourceReference,
		Boolean showAnswerKeyTable,
		Boolean showFooter,
		@Size(max = 200) String headerKicker,
		@Size(max = 500) String metaLine,
		@Size(max = 500) String studentInfoText,
		@Size(max = 30) String questionPrefix,
		@Size(max = 120) String answerKeyTitle,
		@Size(max = 200) String footerText,
		@Size(max = 200) List<@Valid QuestionOverride> questions,
		Boolean richText,
		@DecimalMin("8.0") @DecimalMax("16.0") Float bodyFontSize,
		@DecimalMin("1.1") @DecimalMax("2.0") Float lineSpacing,
		@Pattern(regexp = "LEFT|CENTER|RIGHT") String headerAlign,
		@Pattern(regexp = "NARROW|NORMAL|WIDE") String pageMargin,
		@Pattern(regexp = "CARD|UNDERLINE|PLAIN|OFFICIAL|SCHOOL_FORM") String headerStyle,
		Boolean boldQuestions,
		Boolean showQuestionDivider,
		@Pattern(regexp = "LEFT|CENTER|RIGHT") String headerKickerAlign,
		@Pattern(regexp = "LEFT|CENTER|RIGHT") String titleAlign,
		@Pattern(regexp = "LEFT|CENTER|RIGHT") String subtitleAlign,
		@Pattern(regexp = "LEFT|CENTER|RIGHT") String metaAlign,
		@Pattern(regexp = "LEFT|CENTER|RIGHT") String studentInfoAlign,
		@Pattern(regexp = "LEFT|CENTER|RIGHT") String answerKeyAlign,
		@Valid ExamHeaderOptions examHeader) {

	public PdfExportRequest(
			String mode, String title, String subtitle, String subjectName, Integer durationMinutes,
			Boolean showStudentInfo, String optionLayout, String fontScale, String accentTheme,
			Boolean showExplanation, Boolean showSourceReference, Boolean showAnswerKeyTable,
			Boolean showFooter, String headerKicker, String metaLine, String studentInfoText,
			String questionPrefix, String answerKeyTitle, String footerText,
			List<QuestionOverride> questions, Boolean richText, Float bodyFontSize, Float lineSpacing,
			String headerAlign, String pageMargin, String headerStyle, Boolean boldQuestions,
			Boolean showQuestionDivider, String headerKickerAlign, String titleAlign,
			String subtitleAlign, String metaAlign, String studentInfoAlign, String answerKeyAlign) {
		this(mode, title, subtitle, subjectName, durationMinutes, showStudentInfo, optionLayout, fontScale,
				accentTheme, showExplanation, showSourceReference, showAnswerKeyTable, showFooter,
				headerKicker, metaLine, studentInfoText, questionPrefix, answerKeyTitle, footerText,
				questions, richText, bodyFontSize, lineSpacing, headerAlign, pageMargin, headerStyle,
				boldQuestions, showQuestionDivider, headerKickerAlign, titleAlign, subtitleAlign,
				metaAlign, studentInfoAlign, answerKeyAlign, null);
	}

	public static PdfExportRequest defaults(String mode) {
		return new PdfExportRequest(
				mode, null, null, null, null, null, null, null, null, null, null, null, null,
				null, null, null, null, null, null, null,
				null, null, null, null, null, null, null, null,
				null, null, null, null, null, null, null);
	}

	public record ExamHeaderOptions(
			@Size(max = 500) String leftOrg,
			@Size(max = 120) String leftBadge,
			@Pattern(regexp = "BOXED|UNDERLINE") String leftBadgeStyle,
			@Size(max = 200) String leftNote,
			Boolean rightDivider,
			@Pattern(regexp = "STRIP|PLAIN_EXAM|SCORE_TABLE") String studentInfoStyle,
			@Size(max = 80) String examCode,
			@Size(max = 120) String scoreLeftHeader,
			@Size(max = 80) String scoreMidHeader,
			@Size(max = 120) String scoreRightHeader) { }

	public record QuestionOverride(
			@NotBlank @Size(max = 10000) String content,
			@NotNull Map<String, String> options,
			@NotBlank @Pattern(regexp = "[A-Da-d]") String correctAnswer,
			@Size(max = 10000) String explanation,
			@Size(max = 2000) String sourceReference,
			@Pattern(regexp = "LEFT|CENTER|RIGHT") String align,
			JsonNode figure) {

		public QuestionOverride(String content, Map<String, String> options, String correctAnswer,
				String explanation, String sourceReference) {
			this(content, options, correctAnswer, explanation, sourceReference, null, null);
		}

		public QuestionOverride(String content, Map<String, String> options, String correctAnswer,
				String explanation, String sourceReference, String align) {
			this(content, options, correctAnswer, explanation, sourceReference, align, null);
		}
	}
}
