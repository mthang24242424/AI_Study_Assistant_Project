import type { ChangeEvent, Dispatch, DragEvent, RefObject, SetStateAction } from "react";
import { Cloud, FileText, Image as ImageIcon, LoaderCircle, Sparkles, Upload, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  ACCEPTED_DOCUMENT_EXTENSIONS,
  formatFileSize,
  isImageFile,
  MAX_UPLOAD_BATCH_FILES,
} from "@/lib/document-helpers";
import type { SubjectDetectionResult } from "@/lib/subject-detect";
import type { DocumentStorageProvider, GoogleDriveStatus } from "@/types/document";
import type { Subject } from "@/types/subject";

export function QuizSourceUploadPanel({
  subjects,
  subjectId,
  setSubjectId,
  subjectLoading,
  selectClass,
  selectedFiles,
  onRemoveFile,
  fileInputRef,
  draggingFile,
  setDraggingFile,
  onFilesSelected,
  onFilesDrop,
  storageProvider,
  onChangeStorageProvider,
  driveStatus,
  onConnectDrive,
  onOpenDrivePicker,
  generating,
  detectingSubject,
  detectedSubject,
  creatingSuggestedSubject,
  onCreateSuggestedSubject,
}: {
  subjects: Subject[];
  subjectId: string;
  setSubjectId: Dispatch<SetStateAction<string>>;
  subjectLoading: boolean;
  selectClass: string;
  selectedFiles: File[];
  onRemoveFile: (index: number) => void;
  fileInputRef: RefObject<HTMLInputElement | null>;
  draggingFile: boolean;
  setDraggingFile: Dispatch<SetStateAction<boolean>>;
  onFilesSelected: (event: ChangeEvent<HTMLInputElement>) => void | Promise<void>;
  onFilesDrop: (event: DragEvent<HTMLButtonElement>) => void;
  storageProvider: DocumentStorageProvider;
  onChangeStorageProvider: (provider: DocumentStorageProvider) => void;
  driveStatus: GoogleDriveStatus | null;
  onConnectDrive: () => void;
  onOpenDrivePicker: () => void;
  generating: boolean;
  detectingSubject: boolean;
  detectedSubject: SubjectDetectionResult | null;
  creatingSuggestedSubject: boolean;
  onCreateSuggestedSubject: () => void;
}) {
  return (
    <div className="mt-5 space-y-4">
      <input
        ref={fileInputRef}
        type="file"
        multiple
        accept={ACCEPTED_DOCUMENT_EXTENSIONS}
        aria-label="Chọn tệp PDF, TXT hoặc ảnh"
        className="sr-only"
        onChange={(event) => {
          void onFilesSelected(event);
        }}
      />
      <button
        type="button"
        onClick={() => fileInputRef.current?.click()}
        onDragOver={(event) => {
          event.preventDefault();
          if (!generating) setDraggingFile(true);
        }}
        onDragLeave={() => setDraggingFile(false)}
        onDrop={onFilesDrop}
        disabled={generating}
        className={`flex w-full flex-col items-center justify-center gap-2 rounded-2xl border-2 border-dashed px-4 py-7 text-center transition ${
          draggingFile
            ? "border-primary bg-accent/50"
            : "border-border bg-muted/30 hover:border-primary/50 hover:bg-accent/30"
        }`}
      >
        <Upload className="size-7 text-primary" />
        <span className="text-sm font-semibold text-ink">
          {draggingFile
            ? "Thả tệp vào đây…"
            : "Kéo thả PDF, TXT, ảnh vào đây, nhấn để chọn hoặc dán ảnh (Ctrl+V)"}
        </span>
        <span className="text-xs text-muted-foreground">
          Tối đa {MAX_UPLOAD_BATCH_FILES} tệp/lần · mỗi tệp ≤ 50 MB · AI đọc trực tiếp chữ, sơ đồ & công thức trên ảnh.
        </span>
      </button>

      {selectedFiles.length > 0 && (
        <div className="max-h-44 space-y-1.5 overflow-y-auto pr-1">
          {selectedFiles.map((file, idx) => (
            <div
              key={`${file.name}-${file.size}-${idx}`}
              className="flex items-center gap-2.5 rounded-xl border bg-background px-3 py-2 text-xs"
            >
              <span className="grid size-8 shrink-0 place-items-center rounded-lg bg-accent text-primary">
                {isImageFile(file) ? <ImageIcon className="size-4" /> : <FileText className="size-4" />}
              </span>
              <div className="min-w-0 flex-1">
                <p className="truncate font-medium text-ink">{file.name}</p>
                <p className="text-muted-foreground">{formatFileSize(file.size)}</p>
              </div>
              <button
                type="button"
                disabled={generating}
                aria-label={`Bỏ chọn ${file.name}`}
                onClick={() => onRemoveFile(idx)}
                className="rounded p-1 text-muted-foreground hover:bg-muted hover:text-ink"
              >
                <X className="size-3.5" />
              </button>
            </div>
          ))}
        </div>
      )}

      {driveStatus?.configured && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border bg-muted/20 px-3 py-2 text-xs">
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-medium text-ink">Nơi lưu:</span>
            <button
              type="button"
              disabled={generating}
              onClick={() => onChangeStorageProvider("LOCAL")}
              className={`rounded-full border px-2.5 py-1 transition ${
                storageProvider === "LOCAL"
                  ? "border-primary bg-accent font-medium text-primary"
                  : "border-border text-muted-foreground hover:text-ink"
              }`}
            >
              Máy chủ
            </button>
            <button
              type="button"
              disabled={generating}
              onClick={() => {
                if (driveStatus.connected) {
                  onChangeStorageProvider("GOOGLE_DRIVE");
                } else {
                  onConnectDrive();
                }
              }}
              className={`inline-flex items-center gap-1 rounded-full border px-2.5 py-1 transition ${
                storageProvider === "GOOGLE_DRIVE"
                  ? "border-primary bg-accent font-medium text-primary"
                  : "border-border text-muted-foreground hover:text-ink"
              }`}
            >
              <Cloud className="size-3" />
              {driveStatus.connected ? "Google Drive" : "Kết nối Drive"}
            </button>
          </div>
          {driveStatus.connected && (
            <button
              type="button"
              disabled={generating}
              onClick={onOpenDrivePicker}
              className="font-medium text-primary hover:underline"
            >
              + Nhập từ Google Drive
            </button>
          )}
        </div>
      )}

      {detectingSubject && (
        <p className="flex items-center gap-2 text-xs text-muted-foreground">
          <LoaderCircle className="size-3.5 animate-spin text-primary" />
          AI đang đọc tài liệu để nhận diện môn học & lĩnh vực…
        </p>
      )}
      {detectedSubject && !detectingSubject && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-primary/20 bg-accent/40 p-3 text-xs">
          <div className="min-w-0">
            <p className="font-semibold text-ink">
              <Sparkles className="mr-1 inline size-3.5 text-primary" />
              Nhận diện: {detectedSubject.suggested_subject_name} · Lĩnh vực: {detectedSubject.field}
            </p>
            <p className="mt-0.5 text-muted-foreground">{detectedSubject.reason}</p>
          </div>
          {!detectedSubject.matched_subject_id && (
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={creatingSuggestedSubject}
              onClick={onCreateSuggestedSubject}
            >
              {creatingSuggestedSubject ? "Đang tạo…" : "Tạo & chọn môn này"}
            </Button>
          )}
        </div>
      )}
      <label className="block space-y-2 text-sm font-medium text-ink">
        Môn học lưu tài liệu{" "}
        <span className="text-xs font-normal text-muted-foreground">
          (tùy chọn — để trống AI tự tạo)
        </span>
        <select
          className={selectClass}
          value={subjectId}
          onChange={(event) => setSubjectId(event.target.value)}
          disabled={subjectLoading}
        >
          <option value="">
            {detectedSubject && !detectedSubject.matched_subject_id
              ? `Tự động tạo môn: ${detectedSubject.suggested_subject_name}`
              : "Tự động nhận diện & lưu môn bằng AI"}
          </option>
          {subjects.map((subject) => (
            <option key={subject.id} value={subject.id}>
              {subject.name}
            </option>
          ))}
        </select>
      </label>
    </div>
  );
}
