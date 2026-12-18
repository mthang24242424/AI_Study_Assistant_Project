import { ArrowLeft, ArrowRight, Eye, FileText, GraduationCap, LoaderCircle, Sparkles, Trash2, Upload } from "lucide-react";
import { Link } from "@tanstack/react-router";
import { useCallback, useEffect, useRef, useState, type ChangeEvent, type DragEvent } from "react";
import { AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle } from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { PageLayout, SectionCard, StatCard } from "@/components/layout/PageLayout";
import { deleteDocument, fetchDocumentContent, fetchSubjectDocuments, uploadSubjectDocument } from "@/lib/document-api";
import {
  formatDocumentUploadError,
  formatFileSize,
  validateDocumentFileSize,
} from "@/lib/document-helpers";
import { extractDocxText } from "@/lib/docx-extractor";
import { extractApiError } from "@/lib/api-client";
import { fetchSubjectQuizzes } from "@/lib/quiz-api";
import { fetchSubject } from "@/lib/subject-api";
import type { StudyDocument } from "@/types/document";
import type { QuizSummary } from "@/types/quiz";
import type { Subject } from "@/types/subject";

const difficultyLabels: Record<string, string> = {
  EASY: "Dễ",
  MEDIUM: "Trung bình",
  HARD: "Khó",
};

export function SubjectDocumentsPage({ subjectId }: { subjectId: string }) {
  const fileInput = useRef<HTMLInputElement>(null);
  const [subject, setSubject] = useState<Subject | null>(null);
  const [documents, setDocuments] = useState<StudyDocument[]>([]);
  const [quizzes, setQuizzes] = useState<QuizSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [uploading, setUploading] = useState(false);
  const [dragging, setDragging] = useState(false);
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

  async function upload(file: File) {
    const lowerName = file.name.toLowerCase();
    if (!lowerName.endsWith(".docx")) {
      const sizeError = validateDocumentFileSize(file);
      if (sizeError) {
        setUploadError(sizeError);
        return;
      }
    }
    setUploadError("");
    setUploading(true);
    try {
      let fileToUpload = file;
      if (lowerName.endsWith(".docx")) {
        const docxText = await extractDocxText(file);
        const txtName = `${file.name.replace(/\.docx$/i, "").trim() || "tai-lieu"}.txt`;
        fileToUpload = new File([docxText], txtName, { type: "text/plain" });
      }
      await uploadSubjectDocument(subjectId, fileToUpload);
      await load();
    } catch (cause) {
      if (cause instanceof Error && !(cause as { isAxiosError?: unknown }).isAxiosError) {
        setUploadError(cause.message);
      } else {
        setUploadError(formatDocumentUploadError(cause));
      }
    } finally {
      setUploading(false);
    }
  }

  async function showContent(document: StudyDocument) {
    setPreviewing(document);
    setPreviewOpen(true);
    setContent("");
    setContentError("");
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
    const file = event.currentTarget.files?.[0];
    event.currentTarget.value = "";
    if (file) void upload(file);
  }

  function onFileDrop(event: DragEvent<HTMLElement>) {
    event.preventDefault();
    setDragging(false);
    if (uploading) return;
    const file = event.dataTransfer.files?.[0];
    if (file) void upload(file);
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
          <Button asChild variant="outline">
            <Link to="/quiz-generator" search={{ subjectId }}>
              <Sparkles /> Tạo đề AI
            </Link>
          </Button>
          <input
            ref={fileInput}
            type="file"
            accept=".pdf,.docx,.txt,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,text/plain"
            className="sr-only"
            aria-label="Chọn tệp PDF hoặc TXT"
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
              className={`rounded-2xl transition ${dragging ? "ring-2 ring-primary bg-accent/20 p-2" : ""}`}
            >
              <div className="mb-5">
                <h2 className="font-semibold text-ink">Tài liệu môn học</h2>
                <p className="mt-1 text-sm text-muted-foreground">Hỗ trợ PDF, DOCX, TXT (tối đa 50 MB). Bạn có thể kéo thả tệp trực tiếp vào khu vực này.</p>
              </div>
            {uploadError && <p role="alert" className="mb-4 rounded-xl bg-destructive/10 p-3 text-sm text-destructive">{uploadError}</p>}
            {loading ? (
              <p className="py-10 text-center text-sm text-muted-foreground">Đang tải dữ liệu…</p>
            ) : documents.length === 0 ? (
              <div className="rounded-2xl border border-dashed p-8 text-center">
                <FileText className="mx-auto size-8 text-muted-foreground" />
                <p className="mt-3 font-medium text-ink">Chưa có tài liệu</p>
                <p className="mt-1 text-sm text-muted-foreground">Tải PDF hoặc TXT để lưu, xem nội dung trích xuất và tạo bộ đề AI.</p>
                <Button className="mt-4" onClick={() => fileInput.current?.click()} disabled={uploading}>
                  <Upload /> Chọn tệp
                </Button>
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full min-w-[680px] text-left text-sm">
                  <thead>
                    <tr className="border-b text-xs text-muted-foreground">
                      <th className="px-3 py-3 font-medium">Tài liệu</th>
                      <th className="px-3 py-3 font-medium">Định dạng</th>
                      <th className="px-3 py-3 font-medium">Dung lượng</th>
                      <th className="px-3 py-3 font-medium">Ngày tải</th>
                      <th className="px-3 py-3 text-right font-medium">Thao tác</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y">
                    {documents.map((document) => (
                      <tr key={document.id}>
                        <td className="px-3 py-4">
                          <div className="flex items-center gap-3">
                            <span className="grid size-9 place-items-center rounded-xl bg-accent text-primary">
                              <FileText className="size-4" />
                            </span>
                            <div className="min-w-0">
                              <p className="max-w-64 truncate font-medium text-ink" title={document.file_name}>{document.title}</p>
                              <p className="max-w-64 truncate text-xs text-muted-foreground">{document.file_name}</p>
                            </div>
                          </div>
                        </td>
                        <td className="px-3 py-4">
                          <span className="rounded-full bg-muted px-2.5 py-1 text-xs font-medium">{document.file_type}</span>
                        </td>
                        <td className="px-3 py-4 text-muted-foreground">{formatFileSize(document.file_size)}</td>
                        <td className="px-3 py-4 text-muted-foreground">{new Date(document.created_at).toLocaleDateString("vi-VN")}</td>
                        <td className="px-3 py-4">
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
                    ))}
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

      <Dialog open={previewOpen} onOpenChange={setPreviewOpen}>
        <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-3xl">
          <DialogHeader>
            <DialogTitle>Nội dung trích xuất</DialogTitle>
            <DialogDescription>{previewing?.file_name}</DialogDescription>
          </DialogHeader>
          {contentLoading ? (
            <div className="flex items-center gap-2 py-8 text-sm text-muted-foreground">
              <LoaderCircle className="size-4 animate-spin" /> Đang tải nội dung…
            </div>
          ) : contentError ? (
            <p role="alert" className="text-sm text-destructive">{contentError}</p>
          ) : (
            <pre className="max-h-[60vh] overflow-auto whitespace-pre-wrap break-words rounded-xl bg-muted/50 p-4 text-sm leading-6 text-ink">
              {content}
            </pre>
          )}
          {previewing && (
            <DialogFooter>
              <Button asChild>
                <Link to="/quiz-generator" search={{ subjectId, documentId: previewing.id }} onClick={() => setPreviewOpen(false)}>
                  <Sparkles /> Tạo đề AI từ tài liệu này
                </Link>
              </Button>
            </DialogFooter>
          )}
        </DialogContent>
      </Dialog>

      <AlertDialog open={Boolean(deleting)} onOpenChange={(open) => { if (!open && !deleteBusy) setDeleting(null); }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Xóa tài liệu này?</AlertDialogTitle>
            <AlertDialogDescription>Tệp và nội dung trích xuất sẽ bị xóa. Các bộ đề đã tạo trước đó vẫn được giữ.</AlertDialogDescription>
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
