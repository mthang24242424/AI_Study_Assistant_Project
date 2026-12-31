import { isAxiosError } from "axios";
import { ArrowLeft, ArrowRight, Cloud, Eye, FileText, GraduationCap, Image as ImageIcon, LoaderCircle, Sparkles, Trash2, Upload } from "lucide-react";
import { Link } from "@tanstack/react-router";
import { useCallback, useEffect, useRef, useState, type ChangeEvent, type ClipboardEvent, type DragEvent } from "react";
import { AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { DocumentPreviewDialog } from "@/components/pages/DocumentDialogs";
import { GoogleDrivePickerDialog, useGoogleDriveStatus } from "@/components/pages/GoogleDrivePickerDialog";
import { PageLayout, SectionCard, StatCard } from "@/components/layout/PageLayout";
import {
  deleteDocument,
  fetchDocumentContent,
  fetchSubjectDocuments,
  importGoogleDriveDocuments,
  uploadSubjectDocument,
} from "@/lib/document-api";
import {
  ACCEPTED_DOCUMENT_EXTENSIONS,
  extractPastedFiles,
  formatDocumentUploadError,
  formatFileSize,
  isImageFileType,
  MAX_UPLOAD_BATCH_FILES,
  validateDocumentBatch,
} from "@/lib/document-helpers";
import { extractApiError } from "@/lib/api-client";
import { fetchSubjectQuizzes } from "@/lib/quiz-api";
import { fetchSubject } from "@/lib/subject-api";
import type { GoogleDriveImportItem, StudyDocument } from "@/types/document";
import type { QuizSummary } from "@/types/quiz";
import type { Subject } from "@/types/subject";

const difficultyLabels: Record<string, string> = {
  EASY: "Dễ",
  MEDIUM: "Trung bình",
  HARD: "Khó",
};

export function SubjectDocumentsPage({ subjectId }: { subjectId: string }) {
  const drive = useGoogleDriveStatus();
  const fileInput = useRef<HTMLInputElement>(null);
  const [subject, setSubject] = useState<Subject | null>(null);
  const [documents, setDocuments] = useState<StudyDocument[]>([]);
  const [quizzes, setQuizzes] = useState<QuizSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [uploading, setUploading] = useState(false);
  const [dragging, setDragging] = useState(false);
  const [drivePickerOpen, setDrivePickerOpen] = useState(false);
  const [driveImporting, setDriveImporting] = useState(false);
  const [error, setError] = useState("");
  const [uploadError, setUploadError] = useState("");
  const [deleting, setDeleting] = useState<StudyDocument | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [deleteError, setDeleteError] = useState("");
  const [previewing, setPreviewing] = useState<StudyDocument | null>(null);
  const [previewOpen, setPreviewOpen] = useState(false);
  const [content, setContent] = useState("");
  const [contentLoading, setContentLoading] = useState(false);
  const [contentError, setContentError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const [subjectResult, documentResults, quizResults] = await Promise.all([
        fetchSubject(subjectId),
        fetchSubjectDocuments(subjectId),
        fetchSubjectQuizzes(subjectId, 0, 10).catch(() => null),
      ]);
      setSubject(subjectResult);
      setDocuments(documentResults);
      setQuizzes(quizResults?.content ?? []);
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, [subjectId]);

  useEffect(() => {
    void load();
  }, [load]);

  async function uploadMany(files: File[]) {
    if (files.length === 0) return;
    const batchError = validateDocumentBatch(files);
    if (batchError) {
      setUploadError(batchError);
      return;
    }
    setUploadError("");
    setUploading(true);
    const errors: string[] = [];
    try {
      for (const file of files) {
        try {
          await uploadSubjectDocument(subjectId, file);
        } catch (cause) {
          const msg = isAxiosError(cause)
            ? formatDocumentUploadError(cause)
            : cause instanceof Error
              ? cause.message
              : "Không thể tải tài liệu lên.";
          errors.push(files.length > 1 ? `${file.name}: ${msg}` : msg);
        }
      }
      await load();
      if (errors.length > 0) {
        setUploadError(errors.join(" · "));
      }
    } finally {
      setUploading(false);
    }
  }

  async function handleImportFromDrive(items: GoogleDriveImportItem[]) {
    if (items.length === 0) return;
    setDriveImporting(true);
    setUploadError("");
    try {
      await importGoogleDriveDocuments(subjectId, items);
      setDrivePickerOpen(false);
      await load();
    } catch (cause) {
      setUploadError(extractApiError(cause).message);
    } finally {
      setDriveImporting(false);
    }
  }

  async function showContent(document: StudyDocument) {
    setPreviewing(document);
    setPreviewOpen(true);
    setContent("");
    setContentError("");
    if (isImageFileType(document.file_type) || document.file_type === "PDF") {
      setContentLoading(false);
      return;
    }
    setContentLoading(true);
    try {
      setContent(await fetchDocumentContent(document.id));
    } catch (cause) {
      setContentError(extractApiError(cause).message);
    } finally {
      setContentLoading(false);
    }
  }

  async function confirmDelete() {
    if (!deleting) return;
    setDeleteError("");
    setDeleteBusy(true);
    try {
      await deleteDocument(deleting.id);
      setDeleting(null);
      await load();
    } catch (cause) {
      setDeleteError(extractApiError(cause).message);
    } finally {
      setDeleteBusy(false);
    }
  }

  function onFileSelected(event: ChangeEvent<HTMLInputElement>) {
    const files = Array.from(event.currentTarget.files ?? []);
    event.currentTarget.value = "";
    if (files.length > 0) void uploadMany(files);
  }

  function onFileDrop(event: DragEvent<HTMLElement>) {
    event.preventDefault();
    setDragging(false);
    if (uploading) return;
    const files = Array.from(event.dataTransfer.files ?? []);
    if (files.length > 0) void uploadMany(files);
  }

  function onPasteFiles(event: ClipboardEvent<HTMLElement>) {
    if (uploading) return;
    const pasted = extractPastedFiles(event.clipboardData);
    if (pasted.length > 0) {
      event.preventDefault();
      void uploadMany(pasted);
    }
  }

  return (
    <PageLayout
      title={subject?.name ?? "Chi tiết môn học"}
      description={subject?.description || "Tài liệu và nội dung học tập của môn học này."}
      action={
        <>
          <Link to="/subjects" className="inline-flex items-center gap-2 rounded-xl border px-3 py-2 text-sm font-medium">
            <ArrowLeft className="size-4" /> Danh sách môn
          </Link>
          {drive.status?.configured && drive.status.connected && (
            <Button variant="outline" disabled={loading || uploading} onClick={() => setDrivePickerOpen(true)}>
              <Cloud /> Chọn từ Drive
            </Button>
          )}
          <Button asChild variant="outline">
            <Link to="/quiz-generator" search={{ subjectId }}>
              <Sparkles /> Tạo đề AI
            </Link>
          </Button>
          <input
            ref={fileInput}
            type="file"
            multiple
            accept={ACCEPTED_DOCUMENT_EXTENSIONS}
            className="sr-only"
            aria-label="Chọn tệp PDF, TXT hoặc ảnh"
            onChange={onFileSelected}
          />
          <Button disabled={uploading || loading} onClick={() => fileInput.current?.click()}>
            {uploading ? <LoaderCircle className="animate-spin" /> : <Upload />} {uploading ? "Đang tải lên…" : "Tải tài liệu"}
          </Button>
        </>
      }
    >
      {error && (
        <SectionCard>
          <p role="alert" className="text-sm text-destructive">{error}</p>
          <Button variant="outline" className="mt-3" onClick={() => void load()}>Thử lại</Button>
        </SectionCard>
      )}
      {!error && (
        <>
          {subject && (
            <div className="grid gap-4 sm:grid-cols-3">
              <StatCard label="Tài liệu" value={`${documents.length}`} note="Trong môn học này" icon={FileText} tone="info" />
              <StatCard label="Bộ đề" value={`${subject.quiz_count}`} note="Đang hoạt động" icon={GraduationCap} tone="success" />
              <StatCard label="Ngày tạo" value={new Date(subject.created_at).toLocaleDateString("vi-VN")} note="Môn học" icon={FileText} />
            </div>
          )}
          <SectionCard>
            <div
              onDragOver={(event) => {
                event.preventDefault();
                if (!uploading) setDragging(true);
              }}
              onDragLeave={() => setDragging(false)}
              onDrop={onFileDrop}
              onPaste={onPasteFiles}
              className={`rounded-2xl transition ${dragging ? "bg-accent/20 p-2 ring-2 ring-primary" : ""}`}
            >
              <div className="mb-5">
                <h2 className="font-semibold text-ink">Tài liệu môn học</h2>
                <p className="mt-1 text-sm text-muted-foreground">
                  Hỗ trợ PDF, TXT và ảnh PNG/JPG/WEBP (tối đa {MAX_UPLOAD_BATCH_FILES} tệp/lần, 50 MB/tệp). Kéo thả hoặc dán ảnh (Ctrl+V) trực tiếp vào đây.
                </p>
              </div>
              {uploadError && <p role="alert" className="mb-4 rounded-xl bg-destructive/10 p-3 text-sm text-destructive">{uploadError}</p>}
              {loading ? (
                <p className="py-10 text-center text-sm text-muted-foreground">Đang tải dữ liệu…</p>
              ) : documents.length === 0 ? (
                <div className="rounded-2xl border border-dashed p-8 text-center">
                  <FileText className="mx-auto size-8 text-muted-foreground" />
                  <p className="mt-3 font-medium text-ink">Chưa có tài liệu</p>
                  <p className="mt-1 text-sm text-muted-foreground">Tải PDF, TXT hoặc ảnh để lưu, hỏi AI trực tiếp và tạo bộ đề.</p>
                  <Button className="mt-4" onClick={() => fileInput.current?.click()} disabled={uploading}>
                    <Upload /> Chọn tệp
                  </Button>
                </div>
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-sm">
                    <thead>
                      <tr className="border-b text-xs text-muted-foreground">
                        <th className="px-2 py-3 font-medium">Tài liệu</th>
                        <th className="hidden px-2 py-3 font-medium sm:table-cell">Định dạng</th>
                        <th className="hidden px-2 py-3 font-medium lg:table-cell">Dung lượng</th>
                        <th className="hidden px-2 py-3 font-medium xl:table-cell">Ngày tải</th>
                        <th className="px-2 py-3 text-right font-medium">Thao tác</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y">
                      {documents.map((document) => {
                        const isImg = isImageFileType(document.file_type);
                        const isDrive = document.storage_provider === "GOOGLE_DRIVE";
                        return (
                          <tr key={document.id}>
                            <td className="max-w-[200px] px-2 py-4 xl:max-w-72">
                              <div className="flex items-center gap-2.5">
                                <span className="grid size-9 shrink-0 place-items-center rounded-xl bg-accent text-primary">
                                  {isImg ? <ImageIcon className="size-4" /> : <FileText className="size-4" />}
                                </span>
                                <div className="min-w-0">
                                  <p className="truncate font-medium text-ink" title={document.file_name}>{document.title}</p>
                                  <p className="flex items-center gap-1.5 truncate text-xs text-muted-foreground">
                                    <span className="truncate">{document.file_name}</span>
                                    {isDrive && (
                                      <span className="inline-flex shrink-0 items-center gap-0.5 rounded bg-accent px-1.5 py-0.5 text-[10px] font-medium text-primary">
                                        <Cloud className="size-2.5" /> Drive
                                      </span>
                                    )}
                                  </p>
                                  <p className="mt-0.5 text-[11px] text-muted-foreground lg:hidden">
                                    {document.file_type} · {formatFileSize(document.file_size)}
                                  </p>
                                </div>
                              </div>
                            </td>
                            <td className="hidden whitespace-nowrap px-2 py-4 sm:table-cell">
                              <span className="rounded-full bg-muted px-2.5 py-1 text-xs font-medium">{document.file_type}</span>
                            </td>
                            <td className="hidden whitespace-nowrap px-2 py-4 text-muted-foreground lg:table-cell">{formatFileSize(document.file_size)}</td>
                            <td className="hidden whitespace-nowrap px-2 py-4 text-muted-foreground xl:table-cell">{new Date(document.created_at).toLocaleDateString("vi-VN")}</td>
                            <td className="whitespace-nowrap px-2 py-4">
                              <div className="flex justify-end gap-1">
                                <Button asChild variant="outline" size="sm">
                                  <Link to="/quiz-generator" search={{ subjectId, documentId: document.id }}>
                                    <Sparkles /> Tạo đề AI
                                  </Link>
                                </Button>
                                <Button variant="ghost" size="icon" aria-label={`Xem nội dung ${document.title}`} onClick={() => void showContent(document)}>
                                  <Eye />
                                </Button>
                                <Button variant="ghost" size="icon" aria-label={`Xóa ${document.title}`} onClick={() => { setDeleteError(""); setDeleting(document); }}>
                                  <Trash2 className="text-destructive" />
                                </Button>
                              </div>
                            </td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </SectionCard>

          <SectionCard>
            <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 className="font-semibold text-ink">Bộ đề của môn học</h2>
                <p className="mt-1 text-sm text-muted-foreground">Các bộ đề ôn tập và luyện thi đã tạo trong môn học này.</p>
              </div>
              <Link to="/quizzes" className="inline-flex items-center gap-1 text-sm font-medium text-primary hover:underline">
                Xem thư viện bộ đề <ArrowRight className="size-4" />
              </Link>
            </div>
            {quizzes.length === 0 ? (
              <div className="rounded-2xl border border-dashed p-8 text-center">
                <GraduationCap className="mx-auto size-8 text-muted-foreground" />
                <p className="mt-3 font-medium text-ink">Chưa có bộ đề nào</p>
                <p className="mt-1 text-sm text-muted-foreground">Dùng tài liệu đã tải hoặc dán nội dung để AI sinh bộ đề trắc nghiệm.</p>
                <Button asChild className="mt-4">
                  <Link to="/quiz-generator" search={{ subjectId }}>
                    <Sparkles /> Tạo bộ đề bằng AI
                  </Link>
                </Button>
              </div>
            ) : (
              <div className="grid gap-3 sm:grid-cols-2">
                {quizzes.map((quiz) => (
                  <Link
                    key={quiz.id}
                    to="/quizzes/$id"
                    params={{ id: quiz.id }}
                    className="flex items-center gap-3 rounded-2xl border p-4 transition hover:border-primary/40"
                  >
                    <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent text-primary">
                      <GraduationCap className="size-5" />
                    </span>
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-semibold text-ink">{quiz.title}</p>
                      <p className="mt-1 text-xs text-muted-foreground">
                        {quiz.questionCount} câu · {difficultyLabels[quiz.difficulty] ?? quiz.difficulty}
                        {quiz.attemptCount ? ` · ${quiz.attemptCount} lượt thi` : ""}
                      </p>
                    </div>
                    <ArrowRight className="size-4 shrink-0 text-muted-foreground" />
                  </Link>
                ))}
              </div>
            )}
          </SectionCard>
        </>
      )}

      <GoogleDrivePickerDialog
        open={drivePickerOpen}
        onOpenChange={setDrivePickerOpen}
        driveStatus={drive.status}
        busy={driveImporting}
        onConfirm={(items) => void handleImportFromDrive(items)}
      />

      <DocumentPreviewDialog
        open={previewOpen}
        onOpenChange={setPreviewOpen}
        previewing={previewing}
        content={content}
        contentLoading={contentLoading}
        contentError={contentError}
      />

      <AlertDialog open={Boolean(deleting)} onOpenChange={(open) => { if (!open && !deleteBusy) setDeleting(null); }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Xóa tài liệu này?</AlertDialogTitle>
            <AlertDialogDescription>
              {deleting?.storage_provider === "GOOGLE_DRIVE"
                ? "Tài liệu sẽ được gỡ khỏi AI Study Assistant. Tệp gốc trên Google Drive của bạn vẫn được giữ nguyên."
                : "Tệp và nội dung trích xuất sẽ bị xóa. Các bộ đề đã tạo trước đó vẫn được giữ."}
            </AlertDialogDescription>
          </AlertDialogHeader>
          {deleteError && <p role="alert" className="text-sm text-destructive">{deleteError}</p>}
          <AlertDialogFooter>
            <AlertDialogCancel disabled={deleteBusy}>Hủy</AlertDialogCancel>
            <AlertDialogAction disabled={deleteBusy} onClick={(event) => { event.preventDefault(); void confirmDelete(); }} className="bg-destructive text-destructive-foreground hover:bg-destructive/90">
              {deleteBusy ? "Đang xóa…" : "Xóa tài liệu"}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </PageLayout>
  );
}
