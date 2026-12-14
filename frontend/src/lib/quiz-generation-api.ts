import { apiClient } from "@/lib/api-client";
import type {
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
