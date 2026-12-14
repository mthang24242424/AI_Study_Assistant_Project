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
