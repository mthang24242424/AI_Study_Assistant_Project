import type { QuestionFigure } from "@/types/figure";

export type QuizDifficulty = "EASY" | "MEDIUM" | "HARD";

export type QuizGenerationStage =
  | "PREPARING"
  | "SLICING_PDF"
  | "UPLOADING_FILES"
  | "GENERATING"
  | "VERIFYING"
  | "TOPPING_UP"
  | "FINALIZING"
  | "COMPLETED";

export type QuizGenerationBatchStatus =
  | "PENDING"
  | "GENERATING"
  | "RETRYING"
  | "VERIFYING"
  | "DONE"
  | "FAILED";

export interface QuizGenerationProgressEvent {
  stage: QuizGenerationStage;
  message: string;
  percent?: number | undefined;
  completedQuestions?: number | undefined;
  targetQuestions?: number | undefined;
  batchIndex?: number | undefined;
  totalBatches?: number | undefined;
  batchStatus?: QuizGenerationBatchStatus | undefined;
  batchLabel?: string | undefined;
  batchQuestions?: number | undefined;
  batchTargetQuestions?: number | undefined;
  verifiedFixed?: number | undefined;
  verifiedRejected?: number | undefined;
  sampleQuestion?: string | undefined;
  timestamp?: string | undefined;
}

export interface BatchProgressItem {
  index: number;
  totalBatches: number;
  label: string;
  status: QuizGenerationBatchStatus;
  completedQuestions: number;
  targetQuestions: number;
  verifiedFixed: number;
  verifiedRejected: number;
  sampleQuestion?: string | undefined;
  lastMessage?: string | undefined;
}

export interface GenerationActivityLog {
  id: string;
  elapsedSec: number;
  stage: QuizGenerationStage;
  message: string;
}

export interface QuizGenerationProgressState {
  title: string;
  difficulty: QuizDifficulty;
  sourceSummary: string;
  stage: QuizGenerationStage;
  percent: number;
  currentMessage: string;
  completedQuestions: number;
  targetQuestions: number;
  totalBatches: number;
  startedAt: number;
  lastUpdatedAt: number;
  batches: BatchProgressItem[];
  logs: GenerationActivityLog[];
}

export interface GeneratedQuestion {
  question_text: string;
  options: Record<"A" | "B" | "C" | "D", string>;
  correct_answer: "A" | "B" | "C" | "D";
  explanation: string;
  source_reference: string | null;
  figure?: QuestionFigure | null;
}

export interface GenerateQuizPayload {
  subjectId: string;
  sourceText?: string;
  documentId?: string;
  documentIds?: string[];
  focus?: string;
  numberOfQuestions: number;
  difficulty: QuizDifficulty;
}

export interface AppendQuestionsGeneratePayload {
  sourceText?: string;
  documentId?: string;
  documentIds?: string[];
  focus?: string;
  numberOfQuestions: number;
  difficulty: QuizDifficulty;
}

export interface ConfirmAppendQuestionsPayload {
  previewId: string;
  questions: GeneratedQuestion[];
}

export interface QuizPreview {
  previewId: string;
  expiresAt: string;
  questions: GeneratedQuestion[];
}

export interface ConfirmQuizPayload {
  previewId: string;
  title: string;
  difficulty: QuizDifficulty;
  questions: GeneratedQuestion[];
}

export interface SavedQuiz {
  id: string;
  subjectId: string;
  title: string;
  difficulty: QuizDifficulty;
  questionCount: number;
  createdAt: string;
}
