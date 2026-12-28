import { apiClient } from "@/lib/api-client";
import type {
  PdfExportPayload,
  QuizDetail,
  QuizPage,
  QuizQuestion,
  QuizQuestionUpdatePayload,
  QuizUpdatePayload,
} from "@/types/quiz";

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

export async function downloadQuizPdf(id: string, mode: "blank" | "answer"): Promise<Blob> {
  const response = await apiClient.get<Blob>(`/quizzes/${id}/export`, {
    params: { mode },
    responseType: "blob",
  });
  return response.data;
}

export async function exportQuizPdf(
  id: string,
  payload: PdfExportPayload,
  signal?: AbortSignal,
): Promise<Blob> {
  const response = await apiClient.post<Blob>(`/quizzes/${id}/export`, payload, {
    responseType: "blob",
    signal,
  });
  return response.data;
}

export async function duplicateQuiz(id: string): Promise<QuizDetail> {
  const response = await apiClient.post<QuizDetail>(`/quizzes/${id}/duplicate`);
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

export async function updateQuestion(id: string, payload: QuizQuestionUpdatePayload): Promise<QuizQuestion> {
  const response = await apiClient.put<QuizQuestion>("/questions/" + id, payload);
  return response.data;
}

export async function deleteQuestion(id: string): Promise<void> {
  await apiClient.delete("/questions/" + id);
}
