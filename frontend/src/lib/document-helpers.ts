import { extractApiError } from "@/lib/api-client";

export const MAX_DOCUMENT_FILE_SIZE = 10 * 1024 * 1024;

export function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function validateDocumentFileSize(file: File): string | null {
  if (file.size > MAX_DOCUMENT_FILE_SIZE) {
    return `Tệp “${file.name}” nặng ${formatFileSize(file.size)}, vượt quá giới hạn 10 MB. Hãy chọn tệp nhỏ hơn.`;
  }
  return null;
}

export function validateDocumentFile(file: File): string | null {
  if (!/\.(pdf|txt)$/i.test(file.name)) {
    return "Chỉ chấp nhận tệp PDF hoặc TXT hợp lệ.";
  }
  return validateDocumentFileSize(file);
}

export function formatDocumentUploadError(cause: unknown): string {
  const apiError = extractApiError(cause);
  if (apiError.status === 413 || apiError.code === "FILE_TOO_LARGE") {
    return "Tệp vượt quá 10 MB. Hãy chọn tệp nhỏ hơn.";
  }
  if (apiError.status === 415 || apiError.code === "UNSUPPORTED_FILE_TYPE") {
    return "Tệp không đúng định dạng. Chỉ chấp nhận PDF hoặc TXT hợp lệ.";
  }
  return apiError.message;
}
