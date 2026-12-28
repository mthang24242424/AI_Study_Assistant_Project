import { apiClient } from "@/lib/api-client";
import type { QuizDetail } from "@/types/quiz";
import type {
  AppendQuestionsGeneratePayload,
  ConfirmAppendQuestionsPayload,
  ConfirmQuizPayload,
  GenerateQuizPayload,
  QuizPreview,
  SavedQuiz,
} from "@/types/quiz-generation";

export async function generateQuizPreview(
  payload: GenerateQuizPayload,
): Promise<QuizPreview> {
  const response = await apiClient.post<QuizPreview>("/quizzes/generate", payload);
  return response.data;
}

export async function confirmQuizPreview(
  subjectId: string,
  payload: ConfirmQuizPayload,
): Promise<SavedQuiz> {
  const response = await apiClient.post<SavedQuiz>(
    "/subjects/" + subjectId + "/quizzes",
    payload,
  );
  return response.data;
}

export async function generateAdditionalQuestions(
  quizId: string,
  payload: AppendQuestionsGeneratePayload,
): Promise<QuizPreview> {
  const response = await apiClient.post<QuizPreview>(
    `/quizzes/${quizId}/questions/generate`,
    payload,
  );
  return response.data;
}

export async function confirmAppendQuestions(
  quizId: string,
  payload: ConfirmAppendQuestionsPayload,
): Promise<QuizDetail> {
  const response = await apiClient.post<QuizDetail>(
    `/quizzes/${quizId}/questions/append`,
    payload,
  );
  return response.data;
}
