import { apiClient } from "@/lib/api-client";
import type { Attempt, AttemptAnswerSelection } from "@/types/attempt";

export interface AttemptHistoryItem {
  attempt_id: string;
  quiz_id: string;
  quiz_title: string;
  subject_id: string;
  subject_name: string;
  status: Attempt["status"];
  attempt_type: "NORMAL" | "WRONG_ANSWER_REVIEW";
  started_at: string;
  completed_at: string | null;
  score: number | null;
  correct_count: number | null;
  total_questions: number;
  duration_seconds: number | null;
}

export interface AttemptHistoryPage {
  content: AttemptHistoryItem[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export async function startAttempt(quizId: string, shuffleQuestions = false): Promise<Attempt> {
  const response = await apiClient.post<Attempt>(`/quizzes/${quizId}/start`, { shuffle_questions: shuffleQuestions });
  return response.data;
}

export async function fetchAttempt(id: string): Promise<Attempt> {
  const response = await apiClient.get<Attempt>(`/attempts/${id}`);
  return response.data;
}

export async function fetchAttemptResult(id: string): Promise<Attempt> {
  const response = await apiClient.get<Attempt>(`/attempts/${id}/result`);
  return response.data;
}

export async function fetchAttemptHistory(params: {
  page?: number;
  size?: number;
  subjectId?: string;
  quizId?: string;
  from?: string;
  to?: string;
  attemptType?: string;
}): Promise<AttemptHistoryPage> {
  const query: Record<string, unknown> = {};
  if (params.page !== undefined) query["page"] = params.page;
  if (params.size !== undefined) query["size"] = params.size;
  if (params.subjectId) query["subjectId"] = params.subjectId;
  if (params.quizId) query["quizId"] = params.quizId;
  if (params.from) query["from"] = new Date(params.from).toISOString();
  if (params.to) query["to"] = new Date(params.to).toISOString();
  if (params.attemptType) query["attemptType"] = params.attemptType;
  const response = await apiClient.get<AttemptHistoryPage>("/attempts", { params: query });
  return response.data;
}

export async function saveAttemptAnswers(id: string, answers: AttemptAnswerSelection[]): Promise<void> {
  await apiClient.put(`/attempts/${id}/answers`, { answers });
}

export async function submitAttempt(id: string): Promise<Attempt> {
  const response = await apiClient.post<Attempt>(`/attempts/${id}/submit`);
  return response.data;
}

export async function createWrongAnswerReview(id: string): Promise<Attempt> {
  const response = await apiClient.post<Attempt>(`/attempts/${id}/review-wrong-answers`);
  return response.data;
}
