import type { QuestionFigure } from "@/types/figure";

export type QuizDifficulty = "EASY" | "MEDIUM" | "HARD";

export interface QuizSummary {
  id: string;
  subjectId: string;
  subjectName: string;
  title: string;
  difficulty: QuizDifficulty;
  questionCount: number;
  createdAt: string;
  attemptCount: number;
  averageScore: number | null;
}

export interface QuizPage {
  content: QuizSummary[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface QuizQuestion {
  id: string;
  question_text: string;
  options: Record<"A" | "B" | "C" | "D", string>;
  correct_answer: "A" | "B" | "C" | "D";
  explanation: string;
  source_reference: string | null;
  order_index: number;
  figure?: QuestionFigure | null;
}

export interface QuizDetail extends QuizSummary {
  updatedAt: string;
  questions: QuizQuestion[];
}

export interface QuizUpdatePayload {
  title: string;
  difficulty: QuizDifficulty;
}

export type QuizQuestionUpdatePayload = Omit<QuizQuestion, "id" | "order_index">;

export type PdfExportMode = "blank" | "answer";
export type PdfOptionLayout = "AUTO" | "SINGLE" | "TWO_COLUMN";
export type PdfFontScale = "SMALL" | "MEDIUM" | "LARGE";
export type PdfAccentTheme = "INDIGO" | "EMERALD" | "MONOCHROME";
export type PdfHeaderAlign = "LEFT" | "CENTER" | "RIGHT";
export type PdfPageMargin = "NARROW" | "NORMAL" | "WIDE";
export type PdfHeaderStyle = "CARD" | "UNDERLINE" | "PLAIN" | "OFFICIAL" | "SCHOOL_FORM";
export type PdfOfficialBadgeStyle = "BOXED" | "UNDERLINE";
export type PdfStudentInfoStyle = "STRIP" | "PLAIN_EXAM" | "SCORE_TABLE";

export interface PdfExamHeaderOptions {
  leftOrg?: string;
  leftBadge?: string;
  leftBadgeStyle?: PdfOfficialBadgeStyle;
  leftNote?: string;
  rightDivider?: boolean;
  studentInfoStyle?: PdfStudentInfoStyle;
  examCode?: string;
  scoreLeftHeader?: string;
  scoreMidHeader?: string;
  scoreRightHeader?: string;
}

export interface PdfExportQuestionOverride {
  content: string;
  options: Record<"A" | "B" | "C" | "D", string>;
  correctAnswer: "A" | "B" | "C" | "D";
  explanation: string;
  sourceReference: string | null;
  align?: PdfHeaderAlign;
  figure?: QuestionFigure | null;
}

export interface PdfExportPayload {
  mode: PdfExportMode;
  title?: string;
  subtitle?: string;
  subjectName?: string;
  durationMinutes?: number;
  showStudentInfo?: boolean;
  optionLayout?: PdfOptionLayout;
  fontScale?: PdfFontScale;
  accentTheme?: PdfAccentTheme;
  showExplanation?: boolean;
  showSourceReference?: boolean;
  showAnswerKeyTable?: boolean;
  showFooter?: boolean;
  headerKicker?: string;
  metaLine?: string;
  studentInfoText?: string;
  questionPrefix?: string;
  answerKeyTitle?: string;
  footerText?: string;
  richText?: boolean;
  bodyFontSize?: number;
  lineSpacing?: number;
  headerAlign?: PdfHeaderAlign;
  pageMargin?: PdfPageMargin;
  headerStyle?: PdfHeaderStyle;
  boldQuestions?: boolean;
  showQuestionDivider?: boolean;
  headerKickerAlign?: PdfHeaderAlign;
  titleAlign?: PdfHeaderAlign;
  subtitleAlign?: PdfHeaderAlign;
  metaAlign?: PdfHeaderAlign;
  studentInfoAlign?: PdfHeaderAlign;
  answerKeyAlign?: PdfHeaderAlign;
  examHeader?: PdfExamHeaderOptions;
  questions?: PdfExportQuestionOverride[];
}
