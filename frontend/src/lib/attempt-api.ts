import { apiClient } from "@/lib/api-client";
import type { Attempt, AttemptAnswerSelection } from "@/types/attempt";

export async function startAttempt(quizId: string, shuffleQuestions = false): Promise<Attempt> {
  const response = await apiClient.post<Attempt>(`/quizzes/${quizId}/start`, { shuffle_questions: shuffleQuestions });
  return response.data;
}

export async function fetchAttempt(id: string): Promise<Attempt> {
  const response = await apiClient.get<Attempt>(`/attempts/${id}`);
  return response.data;
}

export async function saveAttemptAnswers(id: string, answers: AttemptAnswerSelection[]): Promise<void> {
  await apiClient.put(`/attempts/${id}/answers`, { answers });
}

export async function submitAttempt(id: string): Promise<Attempt> {
  const response = await apiClient.post<Attempt>(`/attempts/${id}/submit`);
  return response.data;
}
