export interface StudyDocument {
  id: string;
  subject_id: string;
  title: string;
  file_name: string;
  file_type: "PDF" | "TXT";
  file_size: number;
  created_at: string;
  updated_at: string;
}
