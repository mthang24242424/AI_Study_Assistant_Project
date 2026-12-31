import { isAxiosError } from "axios";
import { extractApiError } from "@/lib/api-client";
import {
  plainTextToRichHtml,
  richHtmlToPlainText,
  sanitizeLatexForPlainText,
} from "@/lib/pdf-rich-text";
import { OPTION_KEYS, type DraftQuestion } from "@/components/pages/PdfExportEditorPanels";
import type { WordFormatState } from "@/components/pages/PdfWordToolbar";
import type {
  PdfAccentTheme,
  PdfExamHeaderOptions,
  PdfExportMode,
  PdfExportPayload,
  PdfFontScale,
  PdfHeaderAlign,
  PdfOptionLayout,
  QuizDetail,
} from "@/types/quiz";

export type AlignTarget =
  | "kicker"
  | "title"
  | "subtitle"
  | "meta"
  | "studentInfo"
  | "answerKey"
  | `question:${string}`;

export interface BlockAligns {
  kicker: PdfHeaderAlign;
  title: PdfHeaderAlign;
  subtitle: PdfHeaderAlign;
  meta: PdfHeaderAlign;
  studentInfo: PdfHeaderAlign;
  answerKey: PdfHeaderAlign;
}

export const DEFAULT_BLOCK_ALIGNS: BlockAligns = {
  kicker: "LEFT",
  title: "LEFT",
  subtitle: "LEFT",
  meta: "LEFT",
  studentInfo: "LEFT",
  answerKey: "LEFT",
};

export const DIFFICULTY_LABELS: Record<QuizDetail["difficulty"], string> = {
  EASY: "Dễ",
  MEDIUM: "Trung bình",
  HARD: "Khó",
};

export const DEFAULT_WORD_FORMAT: WordFormatState = {
  bodyFontSize: 10.5,
  lineSpacing: 1.4,
  pageMargin: "NORMAL",
  headerStyle: "CARD",
  boldQuestions: true,
  showQuestionDivider: true,
};

export const DEFAULT_EXAM_HEADER: Required<PdfExamHeaderOptions> = {
  leftOrg: "",
  leftBadge: "",
  leftBadgeStyle: "UNDERLINE",
  leftNote: "",
  rightDivider: false,
  studentInfoStyle: "STRIP",
  examCode: "",
  scoreLeftHeader: "Họ và tên, lớp",
  scoreMidHeader: "Điểm",
  scoreRightHeader: "Nhận xét của giáo viên",
};

export const DEFAULT_STUDENT_INFO_TEXT =
  "Họ và tên: ..................................................    Ngày làm bài: ..../..../........    Điểm: ............";
export const DEFAULT_QUESTION_PREFIX = "Câu";
export const DEFAULT_ANSWER_KEY_TITLE = "Bảng đáp án nhanh";

export function buildDefaultHeaderKicker(mode: PdfExportMode): string {
  const plain =
    mode === "answer"
      ? "ĐỀ KIỂM TRA TRẮC NGHIỆM · ĐÁP ÁN & GIẢI THÍCH"
      : "ĐỀ KIỂM TRA TRẮC NGHIỆM · ĐỀ TRẮNG";
  return plainTextToRichHtml(plain);
}

export function buildDefaultMetaLine(
  subjectName: string,
  difficultyLabel: string,
  questionCount: number,
  durationMinutes: string,
  mode: PdfExportMode,
): string {
  const parts: string[] = [];
  if (subjectName.trim()) {
    parts.push(`Môn học: ${subjectName.trim()}`);
  }
  if (difficultyLabel.trim()) {
    parts.push(`Độ khó: ${difficultyLabel.trim()}`);
  }
  parts.push(`Số câu: ${questionCount} câu`);
  const parsedDuration = Number.parseInt(durationMinutes, 10);
  const safeDuration =
    Number.isFinite(parsedDuration) && parsedDuration >= 1 && parsedDuration <= 600
      ? parsedDuration
      : Math.max(1, questionCount);
  parts.push(`Thời gian gợi ý: ${safeDuration} phút`);
  parts.push(`Chế độ: ${mode === "answer" ? "Đề kèm đáp án" : "Đề trắng"}`);
  return plainTextToRichHtml(parts.join(" · "));
}

export function buildDefaultFooterText(title: string, mode: PdfExportMode): string {
  const modeLabel = mode === "answer" ? "Đề kèm đáp án" : "Đề trắng";
  const cleanTitle = richHtmlToPlainText(title).trim();
  return plainTextToRichHtml(cleanTitle ? `${cleanTitle} · ${modeLabel}` : modeLabel);
}

export function syncOfficialPageNote(leftNote: string, pageCount: number): string {
  if (!leftNote) return leftNote;
  const padded = String(Math.max(1, pageCount)).padStart(2, "0");
  return leftNote.replace(/(\(Đề (?:thi|kiểm tra) (?:gồm|có) )\d+( trang\))/, `$1${padded}$2`);
}

export interface CustomPdfTexts {
  headerKicker: string;
  headerKickerTouched: boolean;
  metaLine: string;
  metaLineTouched: boolean;
  studentInfoText: string;
  questionPrefix: string;
  answerKeyTitle: string;
  footerText: string;
  footerTextTouched: boolean;
}

export function createDefaultCustomTexts(
  quiz: QuizDetail,
  mode: PdfExportMode,
  questionCount: number,
  durationMinutes: string,
): CustomPdfTexts {
  return {
    headerKicker: buildDefaultHeaderKicker(mode),
    headerKickerTouched: false,
    metaLine: buildDefaultMetaLine(
      quiz.subjectName,
      DIFFICULTY_LABELS[quiz.difficulty],
      questionCount,
      durationMinutes,
      mode,
    ),
    metaLineTouched: false,
    studentInfoText: plainTextToRichHtml(DEFAULT_STUDENT_INFO_TEXT),
    questionPrefix: DEFAULT_QUESTION_PREFIX,
    answerKeyTitle: plainTextToRichHtml(DEFAULT_ANSWER_KEY_TITLE),
    footerText: buildDefaultFooterText(quiz.title, mode),
    footerTextTouched: false,
  };
}

export interface PdfPayloadInput {
  mode: PdfExportMode;
  title: string;
  subtitle: string;
  subjectName: string;
  durationMinutes: string;
  showStudentInfo: boolean;
  optionLayout: PdfOptionLayout;
  fontScale: PdfFontScale;
  accentTheme: PdfAccentTheme;
  wordFormat: WordFormatState;
  blockAligns: BlockAligns;
  showExplanation: boolean;
  showSourceReference: boolean;
  showAnswerKeyTable: boolean;
  showFooter: boolean;
  headerKicker: string;
  metaLine: string;
  studentInfoText: string;
  questionPrefix: string;
  answerKeyTitle: string;
  footerText: string;
  examHeader: Required<PdfExamHeaderOptions>;
  selectedQuestions: DraftQuestion[];
}

export function validatePdfDraft(
  selectedQuestions: DraftQuestion[],
  durationMinutes: string,
): string {
  if (selectedQuestions.length === 0) {
    return "Vui lòng chọn ít nhất một câu hỏi để xuất PDF.";
  }
  const parsedDuration = Number.parseInt(durationMinutes, 10);
  if (
    durationMinutes.trim() &&
    (!Number.isFinite(parsedDuration) || parsedDuration < 1 || parsedDuration > 600)
  ) {
    return "Thời gian gợi ý phải từ 1 đến 600 phút.";
  }
  for (let index = 0; index < selectedQuestions.length; index++) {
    const question = selectedQuestions[index];
    if (!richHtmlToPlainText(question.content).trim()) {
      return `Câu ${index + 1} đang để trống nội dung.`;
    }
    for (const key of OPTION_KEYS) {
      if (!richHtmlToPlainText(question.options[key]).trim()) {
        return `Câu ${index + 1} đang thiếu nội dung phương án ${key}.`;
      }
    }
  }
  return "";
}

export function buildPdfExportPayload(input: PdfPayloadInput): PdfExportPayload {
  const parsedDuration = Number.parseInt(input.durationMinutes, 10);
  const validDuration =
    Number.isFinite(parsedDuration) && parsedDuration >= 1 && parsedDuration <= 600
      ? parsedDuration
      : undefined;

  return {
    mode: input.mode,
    title: richHtmlToPlainText(input.title).trim() ? input.title.trim() : undefined,
    subtitle: richHtmlToPlainText(input.subtitle).trim() ? input.subtitle.trim() : undefined,
    subjectName: input.subjectName.trim() || undefined,
    durationMinutes: validDuration,
    showStudentInfo: input.showStudentInfo,
    optionLayout: input.optionLayout,
    fontScale: input.fontScale,
    accentTheme: input.accentTheme,
    richText: true,
    bodyFontSize: input.wordFormat.bodyFontSize,
    lineSpacing: input.wordFormat.lineSpacing,
    headerKickerAlign: input.blockAligns.kicker,
    titleAlign: input.blockAligns.title,
    subtitleAlign: input.blockAligns.subtitle,
    metaAlign: input.blockAligns.meta,
    studentInfoAlign: input.blockAligns.studentInfo,
    answerKeyAlign: input.blockAligns.answerKey,
    pageMargin: input.wordFormat.pageMargin,
    headerStyle: input.wordFormat.headerStyle,
    boldQuestions: input.wordFormat.boldQuestions,
    showQuestionDivider: input.wordFormat.showQuestionDivider,
    showExplanation: input.showExplanation,
    showSourceReference: input.showSourceReference,
    showAnswerKeyTable: input.showAnswerKeyTable,
    showFooter: input.showFooter,
    headerKicker: input.headerKicker,
    metaLine: input.metaLine,
    studentInfoText: input.studentInfoText,
    questionPrefix: input.questionPrefix.trim() || DEFAULT_QUESTION_PREFIX,
    answerKeyTitle: input.answerKeyTitle,
    footerText: input.footerText,
    examHeader: {
      leftOrg: input.examHeader.leftOrg,
      leftBadge: input.examHeader.leftBadge,
      leftBadgeStyle: input.examHeader.leftBadgeStyle,
      leftNote: input.examHeader.leftNote,
      rightDivider: input.examHeader.rightDivider,
      studentInfoStyle: input.examHeader.studentInfoStyle,
      examCode: input.examHeader.examCode,
      scoreLeftHeader: input.examHeader.scoreLeftHeader,
      scoreMidHeader: input.examHeader.scoreMidHeader,
      scoreRightHeader: input.examHeader.scoreRightHeader,
    },
    questions: input.selectedQuestions.map((question) => ({
      content: question.content,
      options: {
        A: question.options.A,
        B: question.options.B,
        C: question.options.C,
        D: question.options.D,
      },
      correctAnswer: question.correctAnswer,
      explanation: question.explanation,
      sourceReference: richHtmlToPlainText(question.sourceReference).trim()
        ? question.sourceReference.trim()
        : null,
      align: question.align,
      figure: question.figure ?? null,
    })),
  };
}

export function buildDefaultFileName(title: string, mode: PdfExportMode): string {
  const sanitized = richHtmlToPlainText(title)
    .trim()
    .replace(/[\\/:*?"<>|]/g, "-")
    .replace(/\s+/g, " ");
  const base = sanitized || "bo-de-on-tap";
  const suffix = mode === "answer" ? "-kem-dap-an" : "-de-trang";
  return `${base}${suffix}.pdf`;
}

export function normalizeDownloadFileName(
  raw: string,
  fallbackTitle: string,
  mode: PdfExportMode,
): string {
  const cleaned = raw
    .trim()
    .replace(/[\\/:*?"<>|]/g, "-")
    .replace(/\s+/g, " ");
  if (!cleaned) {
    return buildDefaultFileName(fallbackTitle, mode);
  }
  return cleaned.toLowerCase().endsWith(".pdf") ? cleaned : `${cleaned}.pdf`;
}

export function cloneDraftQuestions(quiz: QuizDetail): DraftQuestion[] {
  return quiz.questions.map((question) => ({
    id: question.id,
    selected: true,
    align: "LEFT",
    content: plainTextToRichHtml(sanitizeLatexForPlainText(question.question_text)),
    options: {
      A: plainTextToRichHtml(sanitizeLatexForPlainText(question.options.A)),
      B: plainTextToRichHtml(sanitizeLatexForPlainText(question.options.B)),
      C: plainTextToRichHtml(sanitizeLatexForPlainText(question.options.C)),
      D: plainTextToRichHtml(sanitizeLatexForPlainText(question.options.D)),
    },
    correctAnswer: question.correct_answer,
    explanation: plainTextToRichHtml(sanitizeLatexForPlainText(question.explanation)),
    sourceReference: plainTextToRichHtml(
      sanitizeLatexForPlainText(question.source_reference ?? ""),
    ),
    figure: question.figure ?? null,
  }));
}

export function isAbortError(error: unknown): boolean {
  if (isAxiosError(error) && error.code === "ERR_CANCELED") {
    return true;
  }
  return error instanceof DOMException && error.name === "AbortError";
}

function extractMessageFromJson(value: unknown): string | null {
  if (typeof value === "object" && value !== null && "message" in value) {
    const message = value.message;
    if (typeof message === "string" && message.trim()) {
      return message.trim();
    }
  }
  return null;
}

export async function parseExportError(error: unknown): Promise<string> {
  if (isAxiosError(error) && error.response?.data instanceof Blob) {
    try {
      const text = await error.response.data.text();
      if (text.trim()) {
        const parsed: unknown = JSON.parse(text);
        const message = extractMessageFromJson(parsed);
        if (message) {
          return message;
        }
      }
    } catch {
      // Fall back to standard API error parsing
    }
  }
  return extractApiError(error).message;
}

export function triggerBlobDownload(blob: Blob, fileName: string): void {
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement("a");
  anchor.href = url;
  anchor.download = fileName;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
