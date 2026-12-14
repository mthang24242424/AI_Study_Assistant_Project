export interface Subject {
  id: string;
  name: string;
  description: string | null;
  document_count: number;
  quiz_count: number;
  created_at: string;
  updated_at: string;
}

export interface SubjectPayload {
  name: string;
  description: string | null;
}
