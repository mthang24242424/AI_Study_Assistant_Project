import { apiClient } from "@/lib/api-client";

export interface AnalyticsOverview {
  subject_count: number;
  quiz_count: number;
  completed_attempt_count: number;
  average_score: number | null;
  normal_attempt_count: number;
  normal_average_score: number | null;
  review_attempt_count: number;
  review_average_score: number | null;
}

export interface AnalyticsProgressPoint {
  attempt_id: string;
  subject_id: string;
  subject_name: string;
  attempt_type: "NORMAL" | "WRONG_ANSWER_REVIEW";
  date: string;
  score: number;
}

export interface AnalyticsSubject {
  subject_id: string;
  subject_name: string;
  attempt_count: number;
  average_score: number | null;
  correct_rate: number | null;
  by_attempt_type: {
    attempt_type: "NORMAL" | "WRONG_ANSWER_REVIEW";
    attempt_count: number;
    average_score: number | null;
    correct_rate: number | null;
  }[];
}

export interface CommonMistake {
  question_id: string;
  question_text: string;
  topic: string;
  answer_count: number;
  wrong_count: number;
  wrong_rate: number;
}

export async function fetchAnalyticsOverview(): Promise<AnalyticsOverview> {
  return (await apiClient.get<AnalyticsOverview>("/analytics/overview")).data;
}

export async function fetchAnalyticsProgress(filters: { subjectId?: string; attemptType?: string }): Promise<AnalyticsProgressPoint[]> {
  const params: Record<string, string> = {};
  if (filters.subjectId) params["subjectId"] = filters.subjectId;
  if (filters.attemptType) params["attemptType"] = filters.attemptType;
  return (await apiClient.get<AnalyticsProgressPoint[]>("/analytics/progress", { params })).data;
}

export async function fetchSubjectAnalytics(id: string): Promise<AnalyticsSubject> {
  return (await apiClient.get<AnalyticsSubject>(`/analytics/subjects/${id}`)).data;
}

export async function fetchCommonMistakes(): Promise<CommonMistake[]> {
  return (await apiClient.get<CommonMistake[]>("/analytics/common-mistakes")).data;
}
