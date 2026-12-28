import type { WordFormatState } from "@/components/pages/PdfWordToolbar";
import {
  DEFAULT_ANSWER_KEY_TITLE,
  DEFAULT_BLOCK_ALIGNS,
  DEFAULT_EXAM_HEADER,
  DEFAULT_QUESTION_PREFIX,
  DEFAULT_STUDENT_INFO_TEXT,
  DIFFICULTY_LABELS,
  buildDefaultFooterText,
  buildDefaultHeaderKicker,
  buildDefaultMetaLine,
  type BlockAligns,
  type CustomPdfTexts,
} from "@/lib/pdf-export-helpers";
import { escapeHtml, plainTextToRichHtml, richHtmlToPlainText } from "@/lib/pdf-rich-text";
import type {
  PdfAccentTheme,
  PdfExamHeaderOptions,
  PdfExportMode,
  PdfFontScale,
  PdfOptionLayout,
  QuizDetail,
} from "@/types/quiz";

export type PdfTemplateId =
  | "official-tuyensinh"
  | "official-bogddt"
  | "official-thpt-made"
  | "official-hocky"
  | "school-score-table"
  | "modern-indigo";

export type PdfTemplateLayoutKind =
  | "official-boxed"
  | "official-underline"
  | "official-made"
  | "official-hocky"
  | "school-score-table"
  | "modern-card";

export interface PdfTemplateDefinition {
  id: PdfTemplateId;
  name: string;
  description: string;
  tags: string[];
  preview: {
    layoutKind: PdfTemplateLayoutKind;
    accentColor: string;
    headerBg: string;
  };
}

export interface AppliedPdfTemplate {
  accentTheme: PdfAccentTheme;
  optionLayout: PdfOptionLayout;
  fontScale: PdfFontScale;
  showStudentInfo: boolean;
  wordFormat: WordFormatState;
  blockAligns: BlockAligns;
  customTexts: CustomPdfTexts;
  titleHtml: string;
  subtitle: string;
  examHeader: Required<PdfExamHeaderOptions>;
}

export const PDF_TEMPLATES: PdfTemplateDefinition[] = [
  {
    id: "official-tuyensinh",
    name: "Đề thi Sở GD&ĐT – Tuyển sinh",
    description:
      "Header 2 cột chuẩn tuyển sinh lớp 10: tên Sở, khung [ ĐỀ CHÍNH THỨC ], số trang và lịch thi bên phải.",
    tags: ["2 cột", "Đóng khung"],
    preview: {
      layoutKind: "official-boxed",
      accentColor: "#111827",
      headerBg: "#ffffff",
    },
  },
  {
    id: "official-bogddt",
    name: "Đề thi Bộ GD&ĐT – Tối giản",
    description:
      "Bố cục 2 cột tối giản với đường gạch ngang ngắn dưới tên Bộ và dưới dòng thời gian làm bài.",
    tags: ["2 cột", "Gạch ngang"],
    preview: {
      layoutKind: "official-underline",
      accentColor: "#111827",
      headerBg: "#ffffff",
    },
  },
  {
    id: "official-thpt-made",
    name: "Đề thi THPT có Mã đề",
    description:
      "Chuẩn thi thử tốt nghiệp THPT với 2 dòng Họ tên/Số báo danh và ô đóng khung Mã đề ở góc phải.",
    tags: ["Mã đề", "Chuẩn THPT"],
    preview: {
      layoutKind: "official-made",
      accentColor: "#111827",
      headerBg: "#ffffff",
    },
  },
  {
    id: "official-hocky",
    name: "Đề kiểm tra Học kỳ",
    description:
      "2 cột trang trọng với khung [ ĐỀ CHÍNH THỨC ], số trang và 1 dòng Họ tên học sinh / Số báo danh.",
    tags: ["Học kỳ", "Đóng khung"],
    preview: {
      layoutKind: "official-hocky",
      accentColor: "#111827",
      headerBg: "#ffffff",
    },
  },
  {
    id: "school-score-table",
    name: "Đề kiểm tra có Bảng điểm & Lời phê",
    description:
      "Tiêu đề đề kiểm tra gọn rõ kèm bảng 3 cột: Họ và tên, lớp · Điểm · Nhận xét của giáo viên.",
    tags: ["Bảng điểm", "Lời phê"],
    preview: {
      layoutKind: "school-score-table",
      accentColor: "#111827",
      headerBg: "#ffffff",
    },
  },
  {
    id: "modern-indigo",
    name: "Đề ôn tập Hiện đại",
    description:
      "Thẻ tiêu đề xanh dương nổi bật, phân tách câu hỏi rõ ràng, phù hợp in màu và xem trên máy.",
    tags: ["Hiện đại", "Tự động cột"],
    preview: {
      layoutKind: "modern-card",
      accentColor: "#1e3a8a",
      headerBg: "#f8fafc",
    },
  },
];

export function findPdfTemplate(templateId: PdfTemplateId): PdfTemplateDefinition {
  return PDF_TEMPLATES.find((item) => item.id === templateId) ?? PDF_TEMPLATES[0];
}

export function applyPdfTemplate(
  templateId: PdfTemplateId,
  params: {
    quiz: QuizDetail;
    mode: PdfExportMode;
    titleHtml: string;
    subjectName: string;
    questionCount: number;
    durationMinutes: string;
  },
): AppliedPdfTemplate {
  const { quiz, mode, titleHtml, subjectName, questionCount, durationMinutes } = params;
  const parsedDuration = Number.parseInt(durationMinutes, 10);
  const safeDuration =
    Number.isFinite(parsedDuration) && parsedDuration >= 1 && parsedDuration <= 600
      ? parsedDuration
      : Math.max(1, questionCount);
  const cleanTitle = richHtmlToPlainText(titleHtml).trim() || quiz.title;
  const cleanSubject = subjectName.trim() || quiz.subjectName;
  const escapedUpperSubject = escapeHtml(cleanSubject.toUpperCase());
  const estimatedPages = String(Math.max(1, Math.ceil(questionCount / 8))).padStart(2, "0");
  const blankMode = mode === "blank";

  switch (templateId) {
    case "official-tuyensinh":
      return {
        accentTheme: "MONOCHROME",
        optionLayout: "AUTO",
        fontScale: "MEDIUM",
        showStudentInfo: false,
        titleHtml:
          "KÌ THI TUYỂN SINH LỚP 10 THPT NĂM HỌC 2026 – 2027<br>KHÓA NGÀY ... THÁNG ... NĂM 2026",
        subtitle: plainTextToRichHtml(`Môn thi: ${cleanSubject}`),
        wordFormat: {
          bodyFontSize: 10.5,
          lineSpacing: 1.35,
          pageMargin: "NORMAL",
          headerStyle: "OFFICIAL",
          boldQuestions: true,
          showQuestionDivider: false,
        },
        blockAligns: {
          ...DEFAULT_BLOCK_ALIGNS,
          kicker: "CENTER",
          title: "CENTER",
          subtitle: "CENTER",
          meta: "CENTER",
          studentInfo: "LEFT",
          answerKey: "CENTER",
        },
        customTexts: {
          headerKicker: "",
          headerKickerTouched: true,
          metaLine: `<b>Ngày thi: ..../..../........</b><br><b>Thời gian làm bài: ${safeDuration} phút</b> <i>(Không kể thời gian phát đề)</i>`,
          metaLineTouched: true,
          studentInfoText: plainTextToRichHtml(
            "Họ và tên thí sinh: ...........................................    Số báo danh: .......................",
          ),
          questionPrefix: DEFAULT_QUESTION_PREFIX,
          answerKeyTitle: plainTextToRichHtml("BẢNG ĐÁP ÁN CHÍNH THỨC"),
          footerText: buildDefaultFooterText(cleanTitle, mode),
          footerTextTouched: false,
        },
        examHeader: {
          ...DEFAULT_EXAM_HEADER,
          leftOrg: "SỞ GIÁO DỤC VÀ ĐÀO TẠO<br>THÀNH PHỐ HỒ CHÍ MINH",
          leftBadge: "ĐỀ CHÍNH THỨC",
          leftBadgeStyle: "BOXED",
          leftNote: `(Đề thi gồm ${estimatedPages} trang)`,
          rightDivider: false,
          studentInfoStyle: "PLAIN_EXAM",
          examCode: "",
        },
      };
    case "official-bogddt":
      return {
        accentTheme: "MONOCHROME",
        optionLayout: "AUTO",
        fontScale: "MEDIUM",
        showStudentInfo: false,
        titleHtml: plainTextToRichHtml("KÌ THI TRUNG HỌC PHỔ THÔNG NĂM 2026"),
        subtitle: `Môn thi: ${escapedUpperSubject}`,
        wordFormat: {
          bodyFontSize: 10.5,
          lineSpacing: 1.35,
          pageMargin: "NORMAL",
          headerStyle: "OFFICIAL",
          boldQuestions: true,
          showQuestionDivider: false,
        },
        blockAligns: {
          ...DEFAULT_BLOCK_ALIGNS,
          kicker: "CENTER",
          title: "CENTER",
          subtitle: "CENTER",
          meta: "CENTER",
          studentInfo: "LEFT",
          answerKey: "CENTER",
        },
        customTexts: {
          headerKicker: "",
          headerKickerTouched: true,
          metaLine: `<i>Thời gian làm bài: ${safeDuration} phút, không kể thời gian phát đề</i>`,
          metaLineTouched: true,
          studentInfoText: plainTextToRichHtml(
            "Họ và tên thí sinh: ...........................................    Số báo danh: .......................",
          ),
          questionPrefix: DEFAULT_QUESTION_PREFIX,
          answerKeyTitle: plainTextToRichHtml("BẢNG ĐÁP ÁN"),
          footerText: buildDefaultFooterText(cleanTitle, mode),
          footerTextTouched: false,
        },
        examHeader: {
          ...DEFAULT_EXAM_HEADER,
          leftOrg: "<b>BỘ GIÁO DỤC VÀ ĐÀO TẠO</b>",
          leftBadge: "ĐỀ THI CHÍNH THỨC",
          leftBadgeStyle: "UNDERLINE",
          leftNote: "",
          rightDivider: true,
          studentInfoStyle: "PLAIN_EXAM",
          examCode: "",
        },
      };
    case "official-thpt-made":
      return {
        accentTheme: "MONOCHROME",
        optionLayout: "AUTO",
        fontScale: "MEDIUM",
        showStudentInfo: blankMode,
        titleHtml: plainTextToRichHtml("KỲ THI THỬ TỐT NGHIỆP TRUNG HỌC PHỔ THÔNG NĂM 2026"),
        subtitle: `Môn thi: ${escapedUpperSubject}`,
        wordFormat: {
          bodyFontSize: 10.5,
          lineSpacing: 1.35,
          pageMargin: "NORMAL",
          headerStyle: "OFFICIAL",
          boldQuestions: true,
          showQuestionDivider: false,
        },
        blockAligns: {
          ...DEFAULT_BLOCK_ALIGNS,
          kicker: "CENTER",
          title: "CENTER",
          subtitle: "CENTER",
          meta: "CENTER",
          studentInfo: "LEFT",
          answerKey: "CENTER",
        },
        customTexts: {
          headerKicker: "",
          headerKickerTouched: true,
          metaLine: `<i>Thời gian làm bài: ${safeDuration} phút, không kể thời gian phát đề</i>`,
          metaLineTouched: true,
          studentInfoText:
            "<b>Họ, tên thí sinh:</b> ....................................................................<br><b>Số báo danh:</b> ........................................................................",
          questionPrefix: DEFAULT_QUESTION_PREFIX,
          answerKeyTitle: plainTextToRichHtml("BẢNG ĐÁP ÁN"),
          footerText: buildDefaultFooterText(cleanTitle, mode),
          footerTextTouched: false,
        },
        examHeader: {
          ...DEFAULT_EXAM_HEADER,
          leftOrg: "<b>UBND TỈNH ...</b><br><b>SỞ GIÁO DỤC VÀ ĐÀO TẠO</b>",
          leftBadge: "ĐỀ THI CHÍNH THỨC",
          leftBadgeStyle: "UNDERLINE",
          leftNote: `(Đề thi có ${estimatedPages} trang)`,
          rightDivider: true,
          studentInfoStyle: "PLAIN_EXAM",
          examCode: "Mã đề: 101",
        },
      };
    case "official-hocky":
      return {
        accentTheme: "MONOCHROME",
        optionLayout: "AUTO",
        fontScale: "MEDIUM",
        showStudentInfo: blankMode,
        titleHtml: plainTextToRichHtml("ĐỀ KIỂM TRA CUỐI HỌC KỲ I NĂM HỌC 2026 - 2027"),
        subtitle: `MÔN: ${escapedUpperSubject}`,
        wordFormat: {
          bodyFontSize: 10.5,
          lineSpacing: 1.35,
          pageMargin: "NORMAL",
          headerStyle: "OFFICIAL",
          boldQuestions: true,
          showQuestionDivider: false,
        },
        blockAligns: {
          ...DEFAULT_BLOCK_ALIGNS,
          kicker: "CENTER",
          title: "CENTER",
          subtitle: "CENTER",
          meta: "CENTER",
          studentInfo: "LEFT",
          answerKey: "CENTER",
        },
        customTexts: {
          headerKicker: "",
          headerKickerTouched: true,
          metaLine: `<i>Thời gian làm bài: ${safeDuration} phút, không kể thời gian giao đề</i>`,
          metaLineTouched: true,
          studentInfoText: plainTextToRichHtml(
            "Họ và tên học sinh: ...........................................    Số báo danh: ......................",
          ),
          questionPrefix: DEFAULT_QUESTION_PREFIX,
          answerKeyTitle: plainTextToRichHtml("BẢNG ĐÁP ÁN"),
          footerText: buildDefaultFooterText(cleanTitle, mode),
          footerTextTouched: false,
        },
        examHeader: {
          ...DEFAULT_EXAM_HEADER,
          leftOrg: "<b>SỞ GD&amp;ĐT TỈNH ...</b>",
          leftBadge: "ĐỀ CHÍNH THỨC",
          leftBadgeStyle: "BOXED",
          leftNote: `(Đề kiểm tra có ${estimatedPages} trang)`,
          rightDivider: true,
          studentInfoStyle: "PLAIN_EXAM",
          examCode: "",
        },
      };
    case "school-score-table":
      return {
        accentTheme: "MONOCHROME",
        optionLayout: "AUTO",
        fontScale: "MEDIUM",
        showStudentInfo: blankMode,
        titleHtml: `ĐỀ KIỂM TRA CUỐI HỌC KÌ I – ${escapedUpperSubject}`,
        subtitle: plainTextToRichHtml(
          "Trường: ....................................................................................",
        ),
        wordFormat: {
          bodyFontSize: 10.5,
          lineSpacing: 1.35,
          pageMargin: "NORMAL",
          headerStyle: "SCHOOL_FORM",
          boldQuestions: true,
          showQuestionDivider: false,
        },
        blockAligns: {
          ...DEFAULT_BLOCK_ALIGNS,
          kicker: "LEFT",
          subtitle: "LEFT",
          title: "CENTER",
          meta: "CENTER",
          studentInfo: "LEFT",
          answerKey: "CENTER",
        },
        customTexts: {
          headerKicker: `ĐỀ KIỂM TRA SỐ 1 – MÔN ${escapedUpperSubject}`,
          headerKickerTouched: true,
          metaLine: "",
          metaLineTouched: true,
          studentInfoText: plainTextToRichHtml(
            "Họ và tên: ..............................\nLớp: ...............",
          ),
          questionPrefix: DEFAULT_QUESTION_PREFIX,
          answerKeyTitle: plainTextToRichHtml("ĐÁP ÁN ĐỀ KIỂM TRA"),
          footerText: plainTextToRichHtml(
            `Đề kiểm tra ${cleanSubject} · ${mode === "answer" ? "Đề kèm đáp án" : "Đề trắng"}`,
          ),
          footerTextTouched: true,
        },
        examHeader: {
          ...DEFAULT_EXAM_HEADER,
          studentInfoStyle: "SCORE_TABLE",
          scoreLeftHeader: "Họ và tên, lớp",
          scoreMidHeader: "Điểm",
          scoreRightHeader: "Nhận xét của giáo viên",
        },
      };
    case "modern-indigo":
    default:
      return {
        accentTheme: "INDIGO",
        optionLayout: "AUTO",
        fontScale: "MEDIUM",
        showStudentInfo: blankMode,
        titleHtml: plainTextToRichHtml(quiz.title),
        subtitle: "",
        wordFormat: {
          bodyFontSize: 10.5,
          lineSpacing: 1.4,
          pageMargin: "NORMAL",
          headerStyle: "CARD",
          boldQuestions: true,
          showQuestionDivider: true,
        },
        blockAligns: { ...DEFAULT_BLOCK_ALIGNS },
        customTexts: {
          headerKicker: buildDefaultHeaderKicker(mode),
          headerKickerTouched: false,
          metaLine: buildDefaultMetaLine(
            cleanSubject,
            DIFFICULTY_LABELS[quiz.difficulty],
            questionCount,
            String(safeDuration),
            mode,
          ),
          metaLineTouched: false,
          studentInfoText: plainTextToRichHtml(DEFAULT_STUDENT_INFO_TEXT),
          questionPrefix: DEFAULT_QUESTION_PREFIX,
          answerKeyTitle: plainTextToRichHtml(DEFAULT_ANSWER_KEY_TITLE),
          footerText: buildDefaultFooterText(cleanTitle, mode),
          footerTextTouched: false,
        },
        examHeader: { ...DEFAULT_EXAM_HEADER },
      };
  }
}
