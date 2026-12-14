export interface User {
  id: string;
  email: string;
  full_name: string;
  created_at: string;
  updated_at: string;
}

export interface LoginPayload {
  email: string;
  password: string;
}

export interface RegisterPayload {
  full_name: string;
  email: string;
  password: string;
}

export interface UpdateProfilePayload {
  full_name: string;
}

export interface CsrfResponse {
  token: string;
}

export interface ApiErrorResponse {
  timestamp?: string;
  status?: number;
  code?: string;
  message?: string;
  field_errors?: Record<string, string>;
}

export interface ParsedApiError {
  status: number | null;
  code: string | null;
  message: string;
  fieldErrors: Record<string, string>;
}
