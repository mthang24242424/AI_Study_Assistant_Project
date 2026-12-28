import { apiClient } from "@/lib/api-client";
import type { StudyDocument } from "@/types/document";

export async function fetchSubjectDocuments(subjectId: string): Promise<StudyDocument[]> {
  const response = await apiClient.get<StudyDocument[]>(`/subjects/${subjectId}/documents`);
  return response.data;
}

export async function uploadSubjectDocument(subjectId: string, file: File): Promise<StudyDocument> {
  const form = new FormData();
  form.append("file", file);
  const response = await apiClient.post<StudyDocument>(`/subjects/${subjectId}/documents`, form, {
    headers: { "Content-Type": "multipart/form-data" },
  });
  return response.data;
}

export async function fetchDocumentContent(id: string): Promise<string> {
  const response = await apiClient.get<string>(`/documents/${id}/content`, {
    responseType: "text",
    transformResponse: [(data: string) => data],
  });
  return response.data;
}

export function getDocumentFileUrl(id: string, download = false): string {
  return `/api/documents/${id}/file${download ? "?download=true" : ""}`;
}

export interface DocumentChatMessage {
  role: "user" | "assistant";
  content: string;
}

export interface DocumentAskResponse {
  answer: string;
}

export async function askDocumentAi(
  id: string,
  payload: {
    selected_text?: string;
    question: string;
    page_number?: number;
    page_image_base64?: string;
    history?: DocumentChatMessage[];
  },
): Promise<DocumentAskResponse> {
  const response = await apiClient.post<DocumentAskResponse>(`/documents/${id}/ask`, payload);
  return response.data;
}

export async function deleteDocument(id: string): Promise<void> {
  await apiClient.delete(`/documents/${id}`);
}
