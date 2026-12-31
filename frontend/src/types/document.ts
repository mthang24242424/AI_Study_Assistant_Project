export type DocumentFileType = "PDF" | "TXT" | "PNG" | "JPG" | "WEBP";
export type DocumentStorageProvider = "LOCAL" | "GOOGLE_DRIVE";

export interface StudyDocument {
  id: string;
  subject_id: string;
  title: string;
  file_name: string;
  file_type: DocumentFileType;
  file_size: number;
  storage_provider?: DocumentStorageProvider;
  drive_file_id?: string | null;
  drive_web_view_link?: string | null;
  created_at: string;
  updated_at: string;
}

export interface GoogleDriveStatus {
  configured: boolean;
  connected: boolean;
  google_email: string | null;
  picker_enabled: boolean;
  client_id: string | null;
  api_key: string | null;
  app_id: string | null;
  folder_id: string | null;
}

export interface GoogleDriveFileItem {
  id: string;
  name: string;
  mime_type: string;
  file_type: DocumentFileType;
  size: number;
  web_view_link: string | null;
  modified_time: string | null;
}

export interface GoogleDriveImportItem {
  drive_file_id: string;
  title?: string;
}
