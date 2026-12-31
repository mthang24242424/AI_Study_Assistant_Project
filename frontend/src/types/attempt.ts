import type { QuestionFigure } from "@/types/figure";

export interface AttemptQuestion {
  attempt_answer_id: string;
  question_id: string | null;
  question_text: string;
  options: Record<"A" | "B" | "C" | "D", string>;
  selected_option: "A" | "B" | "C" | "D" | null;
  correct_answer: "A" | "B" | "C" | "D" | null;
  explanation: string | null;
  order_index: number;
  figure?: QuestionFigure | null;
}

export interface Attempt {
  attempt_id: string;
  status: "IN_PROGRESS" | "COMPLETED" | "TIMEOUT";
  started_at: string;
  deadline_at: string;
  completed_at: string | null;
  score: number | null;
  correct_count: number | null;
  total_questions: number;
  duration_seconds: number | null;
  questions: AttemptQuestion[];
}

export interface AttemptAnswerSelection {
  attempt_answer_id: string;
  question_id: string | null;
  selected_option: "A" | "B" | "C" | "D" | null;
}

export interface AttemptCache {
  attempt: Attempt;
  answers: Record<string, "A" | "B" | "C" | "D" | null>;
  currentIndex: number;
  dirty: boolean;
}
