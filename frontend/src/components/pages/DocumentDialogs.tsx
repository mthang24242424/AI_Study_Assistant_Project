import { useEffect, useRef, useState, type ChangeEvent, type DragEvent, type FormEvent } from "react";
import { Download, ExternalLink, LoaderCircle, MessageSquareText, Sparkles, Upload } from "lucide-react";
import { Link } from "@tanstack/react-router";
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
import { DocumentAiChatPanel } from "@/components/pages/DocumentAiChatPanel";
import { PdfSelectionViewer } from "@/components/pages/PdfSelectionViewer";
import { getDocumentFileUrl } from "@/lib/document-api";
import { formatFileSize } from "@/lib/document-helpers";
import type { SubjectDetectionResult } from "@/lib/subject-detect";
import type { StudyDocument } from "@/types/document";
import type { Subject } from "@/types/subject";

export interface DocumentWithSubject extends StudyDocument {
  subject_name: string;
}

export function DocumentUploadDialog({
  open,
  onOpenChange,
  subjects,
  uploadSubjectId,
  onChangeSubjectId,
  selectedFile,
  onSelectFile,
  uploading,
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
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  subjects: Subject[];
  uploadSubjectId: string;
  onChangeSubjectId: (value: string) => void;
  selectedFile: File | null;
  onSelectFile: (file: File | null) => void;
  uploading: boolean;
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
}) {
  const fileInput = useRef<HTMLInputElement>(null);
  const [dragging, setDragging] = useState(false);

  function handleFileChange(event: ChangeEvent<HTMLInputElement>) {
    const file = event.currentTarget.files?.[0] ?? null;
    event.currentTarget.value = "";
    onSelectFile(file);
  }

  function handleDrop(event: DragEvent<HTMLButtonElement>) {
    event.preventDefault();
    setDragging(false);
    if (uploading) return;
    const file = event.dataTransfer.files?.[0] ?? null;
    if (file) onSelectFile(file);
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!uploading && !creatingSubjectBusy) onOpenChange(next);
      }}
    >
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Tải tài liệu học tập</DialogTitle>
          <DialogDescription>
            Hỗ trợ PDF (có lớp chữ) hoặc TXT UTF-8 tối đa 10 MB. Không cần chọn môn học nếu muốn AI tự phân loại.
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
              <p className="text-sm font-medium text-ink">1. Chọn hoặc kéo thả tệp PDF hoặc TXT</p>
              <input
                ref={fileInput}
                type="file"
                accept=".pdf,.txt,application/pdf,text/plain"
                aria-label="Chọn tệp PDF hoặc TXT"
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
                {selectedFile ? (
                  <>
                    <span className="text-sm font-medium text-ink">{selectedFile.name}</span>
                    <span className="text-xs text-muted-foreground">
                      {formatFileSize(selectedFile.size)} · Nhấn hoặc kéo thả tệp khác để đổi
                    </span>
                  </>
                ) : (
                  <>
                    <span className="text-sm font-medium text-ink">
                      {dragging ? "Thả tệp vào đây…" : "Kéo thả tệp vào đây hoặc nhấn để chọn"}
                    </span>
                    <span className="text-xs text-muted-foreground">PDF hoặc TXT, tối đa 10 MB</span>
                  </>
                )}
              </button>
            </div>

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
                  2. Môn học <span className="text-xs font-normal text-muted-foreground">(tùy chọn)</span>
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
              <Button type="submit" disabled={uploading || detectingSubject || !selectedFile}>
                {uploading ? <LoaderCircle className="animate-spin" /> : <Upload />}
                {uploading ? "Đang tải lên…" : "Tải lên"}
              </Button>
            </DialogFooter>
          </form>
        )}
      </DialogContent>
    </Dialog>
  );
}

export function DocumentPreviewDialog({
  open,
  onOpenChange,
  previewing,
  content,
  contentLoading,
  contentError,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  previewing: (StudyDocument & { subject_name?: string }) | null;
  content: string;
  contentLoading: boolean;
  contentError: string;
}) {
  const [chatOpen, setChatOpen] = useState(false);
  const [selectedText, setSelectedText] = useState("");
  const [selectedPage, setSelectedPage] = useState<number | null>(null);
  const [currentPdfPage, setCurrentPdfPage] = useState<number>(1);
  const [textFloatingAsk, setTextFloatingAsk] = useState<{ text: string; top: number; left: number } | null>(null);
  const textContainerRef = useRef<HTMLDivElement>(null);
  const capturePageImageRef = useRef<(() => string | null) | null>(null);
  const isPdf = previewing?.file_type === "PDF";

  useEffect(() => {
    if (open) {
      setChatOpen(false);
      setSelectedText("");
      setSelectedPage(null);
      setCurrentPdfPage(1);
      setTextFloatingAsk(null);
    }
  }, [open, previewing?.id]);

  function handleAskSelection(text: string, pageNumber: number | null) {
    setSelectedText(text);
    setSelectedPage(pageNumber);
    setChatOpen(true);
  }

  function handleTextMouseUp() {
    const container = textContainerRef.current;
    if (!container) return;
    const selection = window.getSelection();
    const picked = selection?.toString().trim() ?? "";
    if (!selection || selection.rangeCount === 0 || picked.length < 2) {
      setTextFloatingAsk(null);
      return;
    }
    const range = selection.getRangeAt(0);
    if (!container.contains(range.commonAncestorContainer)) {
      setTextFloatingAsk(null);
      return;
    }
    const rect = range.getBoundingClientRect();
    const containerRect = container.getBoundingClientRect();
    setTextFloatingAsk({
      text: picked,
      top: Math.max(8, rect.top - containerRect.top + container.scrollTop - 40),
      left: Math.max(8, rect.left - containerRect.left + container.scrollLeft + rect.width / 2 - 44),
    });
  }

  const fileUrl = previewing ? getDocumentFileUrl(previewing.id) : "";
  const downloadUrl = previewing ? getDocumentFileUrl(previewing.id, true) : "";

  const renderTextView = () =>
    contentLoading ? (
      <div className="flex items-center gap-2 py-8 text-sm text-muted-foreground">
        <LoaderCircle className="size-4 animate-spin" /> Đang tải nội dung…
      </div>
    ) : contentError ? (
      <p role="alert" className="text-sm text-destructive">
        {contentError}
      </p>
    ) : (
      <div ref={textContainerRef} onMouseUp={handleTextMouseUp} className="relative">
        <pre className="h-[60vh] overflow-auto whitespace-pre-wrap break-words rounded-xl bg-muted/50 p-4 text-sm leading-6 text-ink">
          {content}
        </pre>
        {textFloatingAsk && (
          <button
            type="button"
            style={{ top: textFloatingAsk.top, left: textFloatingAsk.left }}
            onMouseDown={(event) => {
              event.preventDefault();
              event.stopPropagation();
            }}
            onClick={() => {
              const picked = textFloatingAsk.text;
              setTextFloatingAsk(null);
              window.getSelection()?.removeAllRanges();
              handleAskSelection(picked, null);
            }}
            className="absolute z-20 inline-flex items-center gap-1.5 rounded-full bg-primary px-3 py-1.5 text-xs font-semibold text-primary-foreground shadow-lg transition hover:bg-primary/90"
          >
            <Sparkles className="size-3.5" />
            Hỏi AI
          </button>
        )}
      </div>
    );

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent
        className={`max-h-[92vh] overflow-y-auto ${chatOpen ? "sm:max-w-6xl" : "sm:max-w-4xl"}`}
      >
        <DialogHeader>
          <DialogTitle>{previewing?.title ?? "Xem tài liệu"}</DialogTitle>
          <DialogDescription>
            {previewing?.file_name}
            {previewing?.subject_name ? ` · ${previewing.subject_name}` : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="flex flex-wrap items-center justify-between gap-2 border-b pb-3">
          <p className="text-xs text-muted-foreground">
            {isPdf
              ? "Bôi đen đoạn văn trên PDF để hỏi AI, hoặc bấm nút Hỏi AI để đặt câu hỏi bất kỳ."
              : "Bôi đen nội dung văn bản để hỏi AI, hoặc bấm nút Hỏi AI."}
          </p>
          <Button
            type="button"
            variant={chatOpen ? "default" : "outline"}
            size="sm"
            onClick={() => setChatOpen((prev) => !prev)}
          >
            <MessageSquareText />
            {chatOpen ? "Ẩn chat AI" : "Hỏi AI"}
          </Button>
        </div>

        <div className={`grid gap-4 ${chatOpen ? "lg:grid-cols-[minmax(0,1fr)_360px]" : ""}`}>
          <div className="min-w-0">
            {previewing && isPdf ? (
              <PdfSelectionViewer
                fileUrl={fileUrl}
                fileName={previewing.file_name}
                onAskSelection={(text, pageNumber) => handleAskSelection(text, pageNumber)}
                onPageChange={setCurrentPdfPage}
                capturePageImageRef={capturePageImageRef}
              />
            ) : (
              renderTextView()
            )}
          </div>
          {chatOpen && previewing && (
            <DocumentAiChatPanel
              documentId={previewing.id}
              documentTitle={previewing.title}
              selectedText={selectedText}
              selectedPage={selectedPage}
              currentPage={isPdf ? currentPdfPage : null}
              {...(isPdf
                ? { getPageImage: () => capturePageImageRef.current?.() ?? null }
                : {})}
              onClearSelectedText={() => {
                setSelectedText("");
                setSelectedPage(null);
              }}
              onClose={() => setChatOpen(false)}
            />
          )}
        </div>

        {previewing && (
          <DialogFooter className="flex-wrap gap-2 sm:justify-between">
            <div className="flex flex-wrap gap-2">
              <Button asChild variant="outline">
                <a href={fileUrl} target="_blank" rel="noreferrer">
                  <ExternalLink /> Mở tab mới
                </a>
              </Button>
              <Button asChild variant="outline">
                <a href={downloadUrl} download={previewing.file_name}>
                  <Download /> Tải file gốc
                </a>
              </Button>
            </div>
            <Button asChild>
              <Link
                to="/quiz-generator"
                search={{ subjectId: previewing.subject_id, documentId: previewing.id }}
                onClick={() => onOpenChange(false)}
              >
                <Sparkles /> Tạo đề AI từ tài liệu này
              </Link>
            </Button>
          </DialogFooter>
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
            Tệp và nội dung trích xuất sẽ bị xóa. Các bộ đề đã tạo trước đó vẫn được giữ.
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
