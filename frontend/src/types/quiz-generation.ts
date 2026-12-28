export type QuizDifficulty = "EASY" | "MEDIUM" | "HARD";

export interface GeneratedQuestion {
  question_text: string;
  options: Record<"A" | "B" | "C" | "D", string>;
  correct_answer: "A" | "B" | "C" | "D";
  explanation: string;
  source_reference: string | null;
}

export interface GenerateQuizPayload {
  subjectId: string;
  sourceText?: string;
  documentId?: string;
  focus?: string;
  numberOfQuestions: number;
  difficulty: QuizDifficulty;
}

export interface AppendQuestionsGeneratePayload {
  sourceText?: string;
  documentId?: string;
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
