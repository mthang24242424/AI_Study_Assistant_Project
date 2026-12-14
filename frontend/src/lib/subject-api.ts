import { apiClient } from "@/lib/api-client";
import type { Subject, SubjectPayload } from "@/types/subject";

export async function fetchSubjects(search = ""): Promise<Subject[]> {
  const response = await apiClient.get<Subject[]>("/subjects", {
    params: search.trim() ? { search: search.trim() } : undefined,
  });
  return response.data;
}

export async function fetchSubject(id: string): Promise<Subject> {
  const response = await apiClient.get<Subject>(`/subjects/${id}`);
  return response.data;
}

export async function createSubject(payload: SubjectPayload): Promise<Subject> {
  const response = await apiClient.post<Subject>("/subjects", payload);
  return response.data;
}

export async function updateSubject(id: string, payload: SubjectPayload): Promise<Subject> {
  const response = await apiClient.put<Subject>(`/subjects/${id}`, payload);
  return response.data;
}

export async function deleteSubject(id: string): Promise<void> {
  await apiClient.delete(`/subjects/${id}`);
}
