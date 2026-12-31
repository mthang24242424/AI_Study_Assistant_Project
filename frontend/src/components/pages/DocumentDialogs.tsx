import { useEffect, useRef, useState, type ChangeEvent, type ClipboardEvent, type DragEvent, type FormEvent } from "react";
import {
  CheckCircle2,
  Cloud,
  FileText,
  HardDrive,
  Image as ImageIcon,
  LoaderCircle,
  Sparkles,
  Upload,
  X,
} from "lucide-react";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  ACCEPTED_DOCUMENT_EXTENSIONS,
  extractPastedFiles,
  formatFileSize,
  isImageFile,
  MAX_UPLOAD_BATCH_FILES,
} from "@/lib/document-helpers";
import type { SubjectDetectionResult } from "@/lib/subject-detect";
import type { DocumentStorageProvider, GoogleDriveStatus, StudyDocument } from "@/types/document";
import type { Subject } from "@/types/subject";

export { DocumentPreviewDialog } from "@/components/pages/DocumentPreviewDialog";
export { DocumentMoveSubjectDialog } from "@/components/pages/DocumentMoveSubjectDialog";

export interface DocumentWithSubject extends StudyDocument {
  subject_name: string;
}

export interface UploadProgressItem {
  name: string;
  progress: number;
  status: "pending" | "uploading" | "done" | "error";
  error?: string;
}

function FileThumb({ file }: { file: File }) {
  const [url, setUrl] = useState<string | null>(null);
  const img = isImageFile(file);

  useEffect(() => {
    if (!img || typeof URL.createObjectURL !== "function") {
      setUrl(null);
      return;
    }
    const created = URL.createObjectURL(file);
    setUrl(created);
    return () => URL.revokeObjectURL(created);
  }, [file, img]);

  if (img && url) {
    return <img src={url} alt={file.name} className="size-9 shrink-0 rounded-lg object-cover" />;
  }
  return (
    <span className="grid size-9 shrink-0 place-items-center rounded-lg bg-accent text-primary">
      {img ? <ImageIcon className="size-4" /> : <FileText className="size-4" />}
    </span>
  );
}

export function DocumentUploadDialog({
  open,
  onOpenChange,
  subjects,
  uploadSubjectId,
  onChangeSubjectId,
  selectedFiles,
  onAddFiles,
  onRemoveFile,
  uploading,
  uploadProgress = [],
  uploadError,
  onSubmitUpload,
  creatingSubject,
  onToggleCreatingSubject,
  newSubjectName,
  onChangeNewSubjectName,
  creatingSubjectBusy,
  onSubmitNewSubject,
  detectingSubject = false,
  detectedSubject = null,
  storageProvider = "LOCAL",
  onChangeStorageProvider,
  driveStatus = null,
  onConnectDrive,
  onOpenDrivePicker,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  subjects: Subject[];
  uploadSubjectId: string;
  onChangeSubjectId: (value: string) => void;
  selectedFiles: File[];
  onAddFiles: (files: File[]) => void;
  onRemoveFile: (index: number) => void;
  uploading: boolean;
  uploadProgress?: UploadProgressItem[];
  uploadError: string;
  onSubmitUpload: (event: FormEvent<HTMLFormElement>) => void;
  creatingSubject: boolean;
  onToggleCreatingSubject: (next: boolean) => void;
  newSubjectName: string;
  onChangeNewSubjectName: (value: string) => void;
  creatingSubjectBusy: boolean;
  onSubmitNewSubject: (event: FormEvent<HTMLFormElement>) => void;
  detectingSubject?: boolean;
  detectedSubject?: SubjectDetectionResult | null;
  storageProvider?: DocumentStorageProvider;
  onChangeStorageProvider?: (provider: DocumentStorageProvider) => void;
  driveStatus?: GoogleDriveStatus | null;
  onConnectDrive?: () => void;
  onOpenDrivePicker?: () => void;
}) {
  const fileInput = useRef<HTMLInputElement>(null);
  const [dragging, setDragging] = useState(false);

  function handleFileChange(event: ChangeEvent<HTMLInputElement>) {
    const picked = Array.from(event.currentTarget.files ?? []);
    event.currentTarget.value = "";
    if (picked.length > 0) onAddFiles(picked);
  }

  function handleDrop(event: DragEvent<HTMLButtonElement>) {
    event.preventDefault();
    setDragging(false);
    if (uploading) return;
    const dropped = Array.from(event.dataTransfer.files ?? []);
    if (dropped.length > 0) onAddFiles(dropped);
  }

  function handlePaste(event: ClipboardEvent<HTMLDivElement>) {
    if (uploading || creatingSubject) return;
    const pasted = extractPastedFiles(event.clipboardData);
    if (pasted.length > 0) {
      event.preventDefault();
      onAddFiles(pasted);
    }
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!uploading && !creatingSubjectBusy) onOpenChange(next);
      }}
    >
      <DialogContent className="max-h-[92vh] overflow-y-auto sm:max-w-xl" onPaste={handlePaste}>
        <DialogHeader>
          <DialogTitle>Tải tài liệu học tập</DialogTitle>
          <DialogDescription>
            Hỗ trợ PDF, TXT và ảnh PNG/JPG/WEBP. Tối đa {MAX_UPLOAD_BATCH_FILES} tệp/lần, mỗi tệp ≤ 50 MB. Có thể kéo thả hoặc dán ảnh (Ctrl+V).
          </DialogDescription>
        </DialogHeader>

        {creatingSubject ? (
          <form onSubmit={onSubmitNewSubject} className="space-y-4">
            <label className="block text-sm font-medium text-ink">
              Tên môn học mới
              <input
                required
                maxLength={100}
                value={newSubjectName}
                onChange={(event) => onChangeNewSubjectName(event.target.value)}
                placeholder="Ví dụ: Cơ sở dữ liệu"
                className="mt-2 w-full rounded-md border bg-background px-3 py-2 text-sm font-normal"
              />
            </label>
            {detectingSubject && (
              <p className="flex items-center gap-2 text-xs text-muted-foreground">
                <LoaderCircle className="size-3.5 animate-spin text-primary" />
                AI đang đọc tài liệu để tự nhận diện môn học…
              </p>
            )}
            {detectedSubject && !detectingSubject && (
              <div className="rounded-xl border border-primary/20 bg-accent/40 p-3 text-xs">
                <p className="font-semibold text-ink">
                  <Sparkles className="mr-1 inline size-3.5 text-primary" />
                  Nhận diện: {detectedSubject.suggested_subject_name} · Lĩnh vực: {detectedSubject.field}
                </p>
                <p className="mt-0.5 text-muted-foreground">{detectedSubject.reason}</p>
              </div>
            )}

            {uploadError && (
              <p role="alert" className="text-sm text-destructive">
                {uploadError}
              </p>
            )}
            <DialogFooter>
              {subjects.length > 0 && (
                <Button
                  type="button"
                  variant="outline"
                  disabled={creatingSubjectBusy}
                  onClick={() => onToggleCreatingSubject(false)}
                >
                  Quay lại chọn môn
                </Button>
              )}
              <Button type="submit" disabled={creatingSubjectBusy || !newSubjectName.trim()}>
                {creatingSubjectBusy ? "Đang tạo…" : "Tạo môn học"}
              </Button>
            </DialogFooter>
          </form>
        ) : (
          <form onSubmit={onSubmitUpload} className="space-y-4">
            <div>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <p className="text-sm font-medium text-ink">1. Chọn, kéo thả hoặc dán tệp (Ctrl+V)</p>
                {driveStatus?.configured && onOpenDrivePicker && driveStatus.connected && (
                  <button
                    type="button"
                    onClick={onOpenDrivePicker}
                    className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline"
                  >
                    <Cloud className="size-3.5" /> Chọn từ Google Drive
                  </button>
                )}
              </div>
              <input
                ref={fileInput}
                type="file"
                multiple
                accept={ACCEPTED_DOCUMENT_EXTENSIONS}
                aria-label="Chọn tệp PDF, TXT hoặc ảnh"
                className="sr-only"
                onChange={handleFileChange}
              />
              <button
                type="button"
                onClick={() => fileInput.current?.click()}
                onDragOver={(event) => {
                  event.preventDefault();
                  if (!uploading) setDragging(true);
                }}
                onDragLeave={() => setDragging(false)}
                onDrop={handleDrop}
                disabled={uploading}
                className={`mt-2 flex w-full flex-col items-center justify-center gap-2 rounded-2xl border-2 border-dashed px-4 py-6 text-center transition ${
                  dragging
                    ? "border-primary bg-accent/50"
                    : "border-border bg-muted/30 hover:border-primary/50 hover:bg-accent/30"
                }`}
              >
                <Upload className="size-6 text-primary" />
                <span className="text-sm font-medium text-ink">
                  {dragging ? "Thả tệp vào đây…" : "Kéo thả tệp, nhấn để chọn hoặc dán ảnh (Ctrl+V)"}
                </span>
                <span className="text-xs text-muted-foreground">
                  PDF, TXT, PNG, JPG, WEBP · tối đa {MAX_UPLOAD_BATCH_FILES} tệp · mỗi tệp ≤ 50 MB
                </span>
              </button>

              {selectedFiles.length > 0 && (
                <div className="mt-3 max-h-44 space-y-1.5 overflow-y-auto pr-1">
                  {selectedFiles.map((file, index) => {
                    const progressItem = uploadProgress[index];
                    return (
                      <div
                        key={`${file.name}-${file.size}-${index}`}
                        className="flex items-center gap-2.5 rounded-xl border bg-background p-2 text-xs"
                      >
                        <FileThumb file={file} />
                        <div className="min-w-0 flex-1">
                          <p className="truncate font-medium text-ink">{file.name}</p>
                          <p className="text-muted-foreground">
                            {formatFileSize(file.size)}
                            {progressItem?.status === "uploading" && ` · Đang tải ${progressItem.progress}%`}
                            {progressItem?.status === "done" && " · Hoàn tất"}
                            {progressItem?.status === "error" && (
                              <span className="text-destructive"> · {progressItem.error ?? "Lỗi"}</span>
                            )}
                          </p>
                          {progressItem?.status === "uploading" && (
                            <div className="mt-1 h-1 w-full overflow-hidden rounded-full bg-muted">
                              <div
                                className="h-full bg-primary transition-all"
                                style={{ width: `${progressItem.progress}%` }}
                              />
                            </div>
                          )}
                        </div>
                        {progressItem?.status === "done" ? (
                          <CheckCircle2 className="size-4 shrink-0 text-success" />
                        ) : (
                          <button
                            type="button"
                            disabled={uploading}
                            aria-label={`Bỏ chọn ${file.name}`}
                            onClick={() => onRemoveFile(index)}
                            className="rounded p-1 text-muted-foreground hover:bg-muted hover:text-ink disabled:opacity-50"
                          >
                            <X className="size-3.5" />
                          </button>
                        )}
                      </div>
                    );
                  })}
                </div>
              )}
            </div>

            {onChangeStorageProvider && (
              <div className="space-y-2">
                <p className="text-sm font-medium text-ink">2. Nơi lưu trữ</p>
                <div className="grid gap-2 sm:grid-cols-2">
                  <button
                    type="button"
                    disabled={uploading}
                    aria-pressed={storageProvider === "LOCAL"}
                    onClick={() => onChangeStorageProvider("LOCAL")}
                    className={`flex items-center gap-2 rounded-xl border-2 px-3 py-2 text-left text-xs transition ${
                      storageProvider === "LOCAL"
                        ? "border-primary bg-accent/40 text-ink"
                        : "border-border text-muted-foreground hover:border-primary/40"
                    }`}
                  >
                    <HardDrive className="size-4 shrink-0 text-primary" />
                    <span>
                      <span className="block font-semibold text-ink">Máy chủ hệ thống</span>
                      <span>Lưu trữ cục bộ (≤ 50 MB)</span>
                    </span>
                  </button>
                  <button
                    type="button"
                    disabled={uploading || !driveStatus?.configured}
                    aria-pressed={storageProvider === "GOOGLE_DRIVE"}
                    onClick={() => {
                      if (driveStatus?.connected) {
                        onChangeStorageProvider("GOOGLE_DRIVE");
                      } else if (onConnectDrive) {
                        onConnectDrive();
                      }
                    }}
                    className={`flex items-center gap-2 rounded-xl border-2 px-3 py-2 text-left text-xs transition disabled:cursor-not-allowed disabled:opacity-60 ${
                      storageProvider === "GOOGLE_DRIVE"
                        ? "border-primary bg-accent/40 text-ink"
                        : "border-border text-muted-foreground hover:border-primary/40"
                    }`}
                  >
                    <Cloud className="size-4 shrink-0 text-primary" />
                    <span>
                      <span className="block font-semibold text-ink">Google Drive của tôi</span>
                      <span>
                        {!driveStatus?.configured
                          ? "Chưa cấu hình OAuth"
                          : driveStatus.connected
                            ? (driveStatus.google_email ?? "Đã kết nối")
                            : "Nhấn để kết nối Drive"}
                      </span>
                    </span>
                  </button>
                </div>
              </div>
            )}

            {detectingSubject && (
              <p className="flex items-center gap-2 text-xs text-muted-foreground">
                <LoaderCircle className="size-3.5 animate-spin text-primary" />
                AI đang đọc tài liệu để tự nhận diện môn học…
              </p>
            )}
            {detectedSubject && !detectingSubject && (
              <div className="rounded-xl border border-primary/20 bg-accent/40 p-3 text-xs">
                <p className="font-semibold text-ink">
                  <Sparkles className="mr-1 inline size-3.5 text-primary" />
                  Nhận diện: {detectedSubject.suggested_subject_name} · Lĩnh vực: {detectedSubject.field}
                </p>
                <p className="mt-0.5 text-muted-foreground">{detectedSubject.reason}</p>
              </div>
            )}

            <div>
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="upload-subject-select" className="text-sm font-medium text-ink">
                  {onChangeStorageProvider ? "3." : "2."} Môn học{" "}
                  <span className="text-xs font-normal text-muted-foreground">(tùy chọn)</span>
                </label>
                <button
                  type="button"
                  onClick={() => onToggleCreatingSubject(true)}
                  className="text-xs font-medium text-primary hover:underline"
                >
                  + Tạo môn thủ công
                </button>
              </div>
              <select
                id="upload-subject-select"
                value={uploadSubjectId}
                onChange={(event) => onChangeSubjectId(event.target.value)}
                className="mt-2 w-full rounded-md border bg-background px-3 py-2 text-sm text-ink"
              >
                <option value="">
                  {detectedSubject && !detectedSubject.matched_subject_id
                    ? `Tự động tạo môn: ${detectedSubject.suggested_subject_name}`
                    : "Tự động phân loại & tạo môn bằng AI"}
                </option>
                {subjects.map((subject) => (
                  <option key={subject.id} value={subject.id}>
                    {subject.name}
                  </option>
                ))}
              </select>
            </div>

            {uploadError && (
              <p role="alert" className="rounded-xl bg-destructive/10 p-3 text-sm text-destructive">
                {uploadError}
              </p>
            )}

            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                disabled={uploading}
                onClick={() => onOpenChange(false)}
              >
                Hủy
              </Button>
              <Button type="submit" disabled={uploading || detectingSubject || selectedFiles.length === 0}>
                {uploading ? <LoaderCircle className="animate-spin" /> : <Upload />}
                {uploading
                  ? "Đang tải lên…"
                  : selectedFiles.length > 1
                    ? `Tải lên ${selectedFiles.length} tệp`
                    : "Tải lên"}
              </Button>
            </DialogFooter>
          </form>
        )}
      </DialogContent>
    </Dialog>
  );
}

export function DocumentDeleteDialog({
  deleting,
  deleteBusy,
  deleteError,
  onCancel,
  onConfirm,
}: {
  deleting: DocumentWithSubject | null;
  deleteBusy: boolean;
  deleteError: string;
  onCancel: () => void;
  onConfirm: () => void;
}) {
  const isDrive = deleting?.storage_provider === "GOOGLE_DRIVE";
  return (
    <AlertDialog
      open={Boolean(deleting)}
      onOpenChange={(open) => {
        if (!open && !deleteBusy) onCancel();
      }}
    >
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Xóa tài liệu này?</AlertDialogTitle>
          <AlertDialogDescription>
            {isDrive
              ? "Tài liệu sẽ được gỡ khỏi AI Study Assistant. Tệp gốc trên Google Drive của bạn vẫn được giữ nguyên."
              : "Tệp và nội dung trích xuất sẽ bị xóa. Các bộ đề đã tạo trước đó vẫn được giữ."}
          </AlertDialogDescription>
        </AlertDialogHeader>
        {deleteError && (
          <p role="alert" className="text-sm text-destructive">
            {deleteError}
          </p>
        )}
        <AlertDialogFooter>
          <AlertDialogCancel disabled={deleteBusy}>Hủy</AlertDialogCancel>
          <AlertDialogAction
            disabled={deleteBusy}
            onClick={(event) => {
              event.preventDefault();
              onConfirm();
            }}
            className="bg-destructive text-destructive-foreground hover:bg-destructive/90"
          >
            {deleteBusy ? "Đang xóa…" : "Xóa tài liệu"}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
