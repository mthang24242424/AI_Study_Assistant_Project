import { extractApiError } from "@/lib/api-client";
import type { DocumentFileType } from "@/types/document";

export const MAX_DOCUMENT_FILE_SIZE = 50 * 1024 * 1024;
export const MAX_UPLOAD_BATCH_FILES = 20;
export const MAX_CHAT_IMAGE_BYTES = 5 * 1024 * 1024;
export const ACCEPTED_DOCUMENT_EXTENSIONS =
  ".pdf,.txt,.png,.jpg,.jpeg,.webp,application/pdf,text/plain,image/png,image/jpeg,image/webp";
export const ACCEPTED_IMAGE_EXTENSIONS =
  ".png,.jpg,.jpeg,.webp,image/png,image/jpeg,image/webp";

const DOCUMENT_EXT_REGEX = /\.(pdf|txt|png|jpg|jpeg|webp)$/i;
const IMAGE_TYPES = new Set<string>(["PNG", "JPG", "WEBP"]);

export function isImageFileType(fileType: string | undefined | null): boolean {
  if (!fileType) return false;
  return IMAGE_TYPES.has(fileType.toUpperCase());
}

export function isImageFile(file: File): boolean {
  if (file.type && /^image\/(png|jpeg|jpg|webp)$/i.test(file.type)) {
    return true;
  }
  return /\.(png|jpg|jpeg|webp)$/i.test(file.name);
}

export function inferDocumentFileType(fileName: string): DocumentFileType | null {
  const lower = fileName.toLowerCase();
  if (lower.endsWith(".pdf")) return "PDF";
  if (lower.endsWith(".txt")) return "TXT";
  if (lower.endsWith(".png")) return "PNG";
  if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "JPG";
  if (lower.endsWith(".webp")) return "WEBP";
  return null;
}

export function stripDocumentExtension(fileName: string): string {
  return fileName.replace(DOCUMENT_EXT_REGEX, "").trim();
}

export function formatFileSize(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function validateDocumentFileSize(file: File): string | null {
  if (file.size > MAX_DOCUMENT_FILE_SIZE) {
    return `Tệp “${file.name}” nặng ${formatFileSize(file.size)}, vượt quá giới hạn 50 MB. Hãy chọn tệp nhỏ hơn.`;
  }
  return null;
}

export function validateDocumentFile(file: File): string | null {
  if (!DOCUMENT_EXT_REGEX.test(file.name)) {
    return "Chỉ chấp nhận tệp PDF, TXT hoặc ảnh PNG/JPG/WEBP hợp lệ.";
  }
  return validateDocumentFileSize(file);
}

export function validateDocumentBatch(files: File[]): string | null {
  if (files.length > MAX_UPLOAD_BATCH_FILES) {
    return `Chỉ có thể chọn tối đa ${MAX_UPLOAD_BATCH_FILES} tệp mỗi lần tải lên.`;
  }
  for (const file of files) {
    const error = validateDocumentFile(file);
    if (error) return error;
  }
  return null;
}

export function extractPastedFiles(clipboardData: DataTransfer | null): File[] {
  if (!clipboardData) return [];
  const extracted: File[] = [];
  const stamp = Date.now();
  let imageIndex = 0;

  if (clipboardData.items && clipboardData.items.length > 0) {
    for (const item of Array.from(clipboardData.items)) {
      if (item.kind !== "file") continue;
      const raw = item.getAsFile();
      if (!raw) continue;
      if (raw.name && DOCUMENT_EXT_REGEX.test(raw.name)) {
        extracted.push(raw);
      } else if (/^image\/(png|jpeg|jpg|webp)$/i.test(raw.type)) {
        imageIndex += 1;
        const ext = raw.type.includes("jpeg") || raw.type.includes("jpg")
          ? "jpg"
          : raw.type.includes("webp")
            ? "webp"
            : "png";
        const fileName = `anh-dan-${stamp}-${imageIndex}.${ext}`;
        extracted.push(new File([raw], fileName, { type: raw.type || "image/png" }));
      }
    }
  } else if (clipboardData.files && clipboardData.files.length > 0) {
    for (const raw of Array.from(clipboardData.files)) {
      if (DOCUMENT_EXT_REGEX.test(raw.name)) {
        extracted.push(raw);
      }
    }
  }

  return extracted;
}

export function fileToBase64(file: File): Promise<{ base64: string; mimeType: string; dataUrl: string }> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.addEventListener("load", () => {
      const result = typeof reader.result === "string" ? reader.result : "";
      const comma = result.indexOf(",");
      const base64 = comma >= 0 ? result.slice(comma + 1) : result;
      const mimeType = file.type && /^image\/(png|jpeg|jpg|webp)$/i.test(file.type)
        ? (file.type.toLowerCase() === "image/jpg" ? "image/jpeg" : file.type.toLowerCase())
        : "image/png";
      resolve({ base64, mimeType, dataUrl: result });
    });
    reader.addEventListener("error", () => reject(new Error("Không thể đọc ảnh đính kèm.")));
    reader.readAsDataURL(file);
  });
}

export function formatDocumentUploadError(cause: unknown): string {
  const apiError = extractApiError(cause);
  if (apiError.status === 413 || apiError.code === "FILE_TOO_LARGE") {
    return "Tệp vượt quá 50 MB. Hãy chọn tệp nhỏ hơn.";
  }
  if (apiError.status === 415 || apiError.code === "UNSUPPORTED_FILE_TYPE") {
    return "Tệp không đúng định dạng. Chỉ chấp nhận PDF, TXT hoặc ảnh PNG/JPG/WEBP hợp lệ.";
  }
  return apiError.message;
}
