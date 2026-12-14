import { apiClient } from "@/lib/api-client";
import type { QuizDetail, QuizPage, QuizUpdatePayload } from "@/types/quiz";

export async function fetchSubjectQuizzes(
  subjectId: string,
  page = 0,
  size = 10,
): Promise<QuizPage> {
  const response = await apiClient.get<QuizPage>(
    "/subjects/" + subjectId + "/quizzes",
    { params: { page, size } },
  );
  return response.data;
}

export async function fetchQuiz(id: string): Promise<QuizDetail> {
  const response = await apiClient.get<QuizDetail>("/quizzes/" + id);
  return response.data;
}

export async function updateQuiz(
  id: string,
  payload: QuizUpdatePayload,
): Promise<QuizDetail> {
  const response = await apiClient.put<QuizDetail>("/quizzes/" + id, payload);
  return response.data;
}

export async function deleteQuiz(id: string): Promise<void> {
  await apiClient.delete("/quizzes/" + id);
}
