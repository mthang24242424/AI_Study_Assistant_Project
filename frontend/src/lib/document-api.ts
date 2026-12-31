import { apiClient } from "@/lib/api-client";
import type {
  DocumentStorageProvider,
  GoogleDriveImportItem,
  StudyDocument,
} from "@/types/document";

export interface UploadDocumentOptions {
  title?: string;
  storage?: DocumentStorageProvider;
  onProgress?: (percent: number) => void;
}

export async function fetchSubjectDocuments(subjectId: string): Promise<StudyDocument[]> {
  const response = await apiClient.get<StudyDocument[]>(`/subjects/${subjectId}/documents`);
  return response.data;
}

export async function uploadSubjectDocument(
  subjectId: string,
  file: File,
  options?: UploadDocumentOptions,
): Promise<StudyDocument> {
  const form = new FormData();
  form.append("file", file);
  if (options?.title) {
    form.append("title", options.title);
  }
  if (options?.storage) {
    form.append("storage", options.storage);
  }
  const response = await apiClient.post<StudyDocument>(`/subjects/${subjectId}/documents`, form, {
    headers: { "Content-Type": "multipart/form-data" },
    ...(options?.onProgress
      ? {
          onUploadProgress: (event) => {
            const total = event.total ?? file.size;
            if (total > 0) {
              options.onProgress?.(Math.min(100, Math.round((event.loaded / total) * 100)));
            }
          },
        }
      : {}),
  });
  return response.data;
}

export async function importGoogleDriveDocuments(
  subjectId: string,
  items: GoogleDriveImportItem[],
): Promise<StudyDocument[]> {
  const response = await apiClient.post<StudyDocument[]>(
    `/subjects/${subjectId}/documents/google-drive/import`,
    { items },
  );
  return response.data;
}

export async function importGoogleDriveDocumentsAuto(
  items: GoogleDriveImportItem[],
): Promise<StudyDocument[]> {
  const response = await apiClient.post<StudyDocument[]>(
    "/documents/google-drive/import",
    { items },
  );
  return response.data;
}

export async function updateDocumentSubject(
  documentId: string,
  subjectId: string,
): Promise<StudyDocument> {
  const response = await apiClient.patch<StudyDocument>(
    `/documents/${documentId}/subject`,
    { subject_id: subjectId },
  );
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
    attached_image_base64?: string;
    attached_image_mime_type?: string;
    history?: DocumentChatMessage[];
  },
): Promise<DocumentAskResponse> {
  const response = await apiClient.post<DocumentAskResponse>(`/documents/${id}/ask`, payload);
  return response.data;
}

export async function deleteDocument(id: string): Promise<void> {
  await apiClient.delete(`/documents/${id}`);
}
