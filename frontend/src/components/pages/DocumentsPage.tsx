import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import {
  CalendarDays,
  Eye,
  FileText,
  FolderOpen,
  LoaderCircle,
  Plus,
  Search,
  Sparkles,
  Trash2,
  Upload,
} from "lucide-react";
import { Link } from "@tanstack/react-router";
import { Button } from "@/components/ui/button";
import { PageLayout, SectionCard, StatCard } from "@/components/layout/PageLayout";
import {
  DocumentDeleteDialog,
  DocumentPreviewDialog,
  DocumentUploadDialog,
  type DocumentWithSubject,
} from "@/components/pages/DocumentDialogs";
import { extractApiError } from "@/lib/api-client";
import {
  deleteDocument,
  fetchDocumentContent,
  fetchSubjectDocuments,
  uploadSubjectDocument,
} from "@/lib/document-api";
import {
  formatDocumentUploadError,
  formatFileSize,
  validateDocumentFileSize,
} from "@/lib/document-helpers";
import { extractDocxText } from "@/lib/docx-extractor";
import { detectSubjectFromFile, type SubjectDetectionResult } from "@/lib/subject-detect";
import { createSubject, deleteSubject, fetchSubjects } from "@/lib/subject-api";
import type { Subject } from "@/types/subject";

type FileTypeFilter = "" | "PDF" | "TXT";

function parseFileTypeFilter(value: string): FileTypeFilter {
  if (value === "PDF" || value === "TXT") return value;
  return "";
}

export function DocumentsPage() {
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [documents, setDocuments] = useState<DocumentWithSubject[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [search, setSearch] = useState("");
  const [subjectFilter, setSubjectFilter] = useState("");
  const [typeFilter, setTypeFilter] = useState<FileTypeFilter>("");

  const [uploadOpen, setUploadOpen] = useState(false);
  const [uploadSubjectId, setUploadSubjectId] = useState("");
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState("");
  const [lastUploaded, setLastUploaded] = useState<DocumentWithSubject | null>(null);

  const [creatingSubject, setCreatingSubject] = useState(false);
  const [newSubjectName, setNewSubjectName] = useState("");
  const [creatingSubjectBusy, setCreatingSubjectBusy] = useState(false);
  const [detectingSubject, setDetectingSubject] = useState(false);
  const [detectedSubject, setDetectedSubject] = useState<SubjectDetectionResult | null>(null);

  const [previewing, setPreviewing] = useState<DocumentWithSubject | null>(null);
  const [previewOpen, setPreviewOpen] = useState(false);
  const [content, setContent] = useState("");
  const [contentLoading, setContentLoading] = useState(false);
  const [contentError, setContentError] = useState("");

  const [deleting, setDeleting] = useState<DocumentWithSubject | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [deleteError, setDeleteError] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const subjectList = await fetchSubjects();
      setSubjects(subjectList);
      setUploadSubjectId((current) =>
        current && subjectList.some((item) => item.id === current)
          ? current
          : "",
      );
      const docLists = await Promise.all(
        subjectList.map(async (subject) => {
          const items = await fetchSubjectDocuments(subject.id);
          return items.map((doc) => ({ ...doc, subject_name: subject.name }));
        }),
      );
      const merged = docLists
        .flat()
        .toSorted(
          (left, right) =>
            new Date(right.created_at).getTime() - new Date(left.created_at).getTime(),
        );
      setDocuments(merged);
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const filtered = useMemo(() => {
    const keyword = search.trim().toLowerCase();
    return documents.filter((doc) => {
      if (subjectFilter && doc.subject_id !== subjectFilter) return false;
      if (typeFilter && doc.file_type !== typeFilter) return false;
      if (!keyword) return true;
      return (
        doc.title.toLowerCase().includes(keyword) ||
        doc.file_name.toLowerCase().includes(keyword) ||
        doc.subject_name.toLowerCase().includes(keyword)
      );
    });
  }, [documents, search, subjectFilter, typeFilter]);

  const pdfCount = useMemo(
    () => documents.filter((doc) => doc.file_type === "PDF").length,
    [documents],
  );
  const txtCount = useMemo(
    () => documents.filter((doc) => doc.file_type === "TXT").length,
    [documents],
  );

  function openUploadDialog() {
    setUploadError("");
    setSelectedFile(null);
    setDetectedSubject(null);
    setCreatingSubject(false);
    setNewSubjectName("");
    setUploadSubjectId(subjectFilter || "");
    setUploadOpen(true);
  }

  async function handleSelectUploadFile(file: File | null) {
    setUploadError("");
    setSelectedFile(file);
    setDetectedSubject(null);
    if (!file) return;
    if (!file.name.toLowerCase().endsWith(".docx")) {
      const sizeError = validateDocumentFileSize(file);
      if (sizeError) {
        setUploadError(sizeError);
      }
    }
    setDetectingSubject(true);
    try {
      const { detection } = await detectSubjectFromFile(file, subjects);
      setDetectedSubject(detection);
      if (detection.matched_subject_id) {
        setUploadSubjectId(detection.matched_subject_id);
      } else if (!subjectFilter) {
        setUploadSubjectId("");
      }
      setNewSubjectName(detection.suggested_subject_name);
    } catch (cause) {
      if (cause instanceof Error && file.name.toLowerCase().endsWith(".docx")) {
        setUploadError(cause.message);
      }
    } finally {
      setDetectingSubject(false);
    }
  }

  async function handleCreateInlineSubject(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const trimmed = newSubjectName.trim();
    if (!trimmed) return;
    setCreatingSubjectBusy(true);
    setUploadError("");
    try {
      const created = await createSubject({ name: trimmed, description: null });
      setSubjects((current) => [created, ...current]);
      setUploadSubjectId(created.id);
      setNewSubjectName("");
      setCreatingSubject(false);
    } catch (cause) {
      setUploadError(extractApiError(cause).message);
    } finally {
      setCreatingSubjectBusy(false);
    }
  }

  async function handleUploadSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!selectedFile) {
      setUploadError("Vui lòng chọn tệp PDF, DOCX hoặc TXT để tải lên.");
      return;
    }
    const lowerName = selectedFile.name.toLowerCase();
    if (!lowerName.endsWith(".pdf") && !lowerName.endsWith(".docx") && !lowerName.endsWith(".txt")) {
      setUploadError("Chỉ hỗ trợ tệp PDF, DOCX hoặc TXT.");
      return;
    }
    if (!lowerName.endsWith(".docx")) {
      const sizeError = validateDocumentFileSize(selectedFile);
      if (sizeError) {
        setUploadError(sizeError);
        return;
      }
    }
    setUploadError("");
    setUploading(true);
    let autoCreatedSubjectId: string | null = null;
    try {
      let fileToUpload: File = selectedFile;
      if (lowerName.endsWith(".docx")) {
        const docxText = await extractDocxText(selectedFile);
        const txtName = `${selectedFile.name.replace(/\.docx$/i, "").trim() || "tai-lieu"}.txt`;
        fileToUpload = new File([docxText], txtName, { type: "text/plain" });
      }

      let targetSubjectId = uploadSubjectId;
      let subjectName = subjects.find((item) => item.id === targetSubjectId)?.name ?? "";

      if (!targetSubjectId) {
        const detection =
          detectedSubject ?? (await detectSubjectFromFile(selectedFile, subjects)).detection;
        if (detection.matched_subject_id) {
          targetSubjectId = detection.matched_subject_id;
          subjectName =
            subjects.find((item) => item.id === targetSubjectId)?.name ??
            detection.suggested_subject_name;
        } else {
          const created = await createSubject({
            name: detection.suggested_subject_name,
            description: `Lĩnh vực: ${detection.field}`,
          });
          targetSubjectId = created.id;
          subjectName = created.name;
          autoCreatedSubjectId = created.id;
        }
      }

      const uploaded = await uploadSubjectDocument(targetSubjectId, fileToUpload);
      setLastUploaded({ ...uploaded, subject_name: subjectName || "Môn học" });
      setUploadOpen(false);
      setSelectedFile(null);
      await load();
    } catch (cause) {
      if (autoCreatedSubjectId) {
        await deleteSubject(autoCreatedSubjectId).catch(() => {});
      }
      if (cause instanceof Error && !(cause as { isAxiosError?: unknown }).isAxiosError) {
        setUploadError(cause.message);
      } else {
        setUploadError(formatDocumentUploadError(cause));
      }
    } finally {
      setUploading(false);
    }
  }

  async function showContent(doc: DocumentWithSubject) {
    setPreviewing(doc);
    setPreviewOpen(true);
    setContent("");
    setContentError("");
    setContentLoading(true);
    try {
      setContent(await fetchDocumentContent(doc.id));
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
      if (lastUploaded?.id === deleting.id) setLastUploaded(null);
      setDeleting(null);
      await load();
    } catch (cause) {
      setDeleteError(extractApiError(cause).message);
    } finally {
      setDeleteBusy(false);
    }
  }

  return (
    <PageLayout
      title="Tài liệu học tập"
      description="Tải lên giáo trình PDF/TXT, xem nội dung trích xuất và tạo bộ đề ôn tập bằng AI."
      action={
        <>
          <Button asChild variant="outline">
            <Link to="/quiz-generator">
              <Sparkles /> Tạo đề AI
            </Link>
          </Button>
          <Button onClick={openUploadDialog}>
            <Upload /> Tải tài liệu
          </Button>
        </>
      }
    >
      <div className="grid gap-4 sm:grid-cols-3">
        <StatCard label="Tổng tài liệu" value={String(documents.length)} note={`Trên ${subjects.length} môn học`} icon={FolderOpen} />
        <StatCard label="Tài liệu PDF" value={String(pdfCount)} note="Giáo trình, slide, đề cương" icon={FileText} tone="info" />
        <StatCard label="Ghi chú TXT" value={String(txtCount)} note="Văn bản thuần UTF-8" icon={CalendarDays} tone="success" />
      </div>

      {lastUploaded && (
        <SectionCard className="flex flex-wrap items-center justify-between gap-4 border border-primary/20 bg-accent/40">
          <div className="min-w-0">
            <p className="text-sm font-semibold text-ink">
              Đã tải lên “{lastUploaded.title}” ({lastUploaded.subject_name})
            </p>
            <p className="mt-1 text-xs text-muted-foreground">
              Hệ thống đã trích xuất văn bản. Bạn có thể tạo ngay bộ câu hỏi ôn tập từ tài liệu này.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <Button variant="outline" size="sm" onClick={() => void showContent(lastUploaded)}>
              <Eye /> Xem nội dung
            </Button>
            <Button asChild size="sm">
              <Link
                to="/quiz-generator"
                search={{ subjectId: lastUploaded.subject_id, documentId: lastUploaded.id }}
              >
                <Sparkles /> Tạo đề AI từ tài liệu này
              </Link>
            </Button>
          </div>
        </SectionCard>
      )}

      <SectionCard>
        <div className="mb-5 flex flex-wrap items-center justify-between gap-3">
          <label className="flex min-w-0 flex-1 items-center gap-2 rounded-xl border bg-background px-3 py-2 text-sm sm:max-w-sm">
            <Search className="size-4 shrink-0 text-muted-foreground" />
            <input
              aria-label="Tìm tài liệu"
              value={search}
              onChange={(event) => setSearch(event.target.value)}
              placeholder="Tìm tên tài liệu, tệp hoặc môn học…"
              className="w-full bg-transparent text-sm text-ink outline-none"
            />
          </label>
          <div className="flex flex-wrap gap-2">
            <select
              aria-label="Lọc theo môn học"
              value={subjectFilter}
              onChange={(event) => setSubjectFilter(event.target.value)}
              className="h-10 rounded-xl border bg-background px-3 text-sm text-ink"
            >
              <option value="">Tất cả môn học</option>
              {subjects.map((subject) => (
                <option key={subject.id} value={subject.id}>
                  {subject.name}
                </option>
              ))}
            </select>
            <select
              aria-label="Lọc theo định dạng"
              value={typeFilter}
              onChange={(event) => setTypeFilter(parseFileTypeFilter(event.target.value))}
              className="h-10 rounded-xl border bg-background px-3 text-sm text-ink"
            >
              <option value="">Mọi định dạng</option>
              <option value="PDF">PDF</option>
              <option value="TXT">TXT</option>
            </select>
          </div>
        </div>

        {error && (
          <div role="alert" className="mb-4 flex items-center justify-between gap-3 rounded-xl bg-destructive/10 p-3 text-sm text-destructive">
            <span>{error}</span>
            <Button variant="outline" size="sm" onClick={() => void load()}>
              Thử lại
            </Button>
          </div>
        )}

        {loading ? (
          <div className="flex items-center justify-center gap-2 py-12 text-sm text-muted-foreground">
            <LoaderCircle className="size-4 animate-spin" /> Đang tải tài liệu…
          </div>
        ) : subjects.length === 0 ? (
          <div className="rounded-2xl border border-dashed p-10 text-center">
            <FileText className="mx-auto size-9 text-muted-foreground" />
            <h2 className="mt-3 font-semibold text-ink">Chưa có tài liệu nào</h2>
            <p className="mt-1 text-sm text-muted-foreground">
              Tải lên tệp PDF hoặc TXT (tối đa 50 MB). AI sẽ tự nhận diện và tạo môn học phù hợp nếu bạn chưa có.
            </p>
            <div className="mt-4 flex flex-wrap justify-center gap-2">
              <Button onClick={openUploadDialog}>
                <Plus /> Tải tài liệu đầu tiên
              </Button>
              <Button asChild variant="outline">
                <Link to="/subjects">Quản lý môn học</Link>
              </Button>
            </div>
          </div>
        ) : filtered.length === 0 ? (
          <div className="rounded-2xl border border-dashed p-10 text-center">
            <FileText className="mx-auto size-9 text-muted-foreground" />
            <h2 className="mt-3 font-semibold text-ink">
              {documents.length === 0
                ? "Chưa có tài liệu nào được tải lên"
                : "Không tìm thấy tài liệu phù hợp"}
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              {documents.length === 0
                ? "Tải lên tệp PDF, DOCX hoặc TXT (tối đa 50 MB) để trích xuất nội dung và tạo đề thi AI."
                : "Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc môn học."}
            </p>
            {documents.length === 0 && (
              <Button className="mt-4" onClick={openUploadDialog}>
                <Upload /> Tải tài liệu đầu tiên
              </Button>
            )}
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[780px] text-left text-sm">
              <thead>
                <tr className="border-b text-xs text-muted-foreground">
                  <th className="px-3 py-3 font-medium">Tài liệu</th>
                  <th className="px-3 py-3 font-medium">Môn học</th>
                  <th className="px-3 py-3 font-medium">Định dạng</th>
                  <th className="px-3 py-3 font-medium">Dung lượng</th>
                  <th className="px-3 py-3 font-medium">Ngày tải</th>
                  <th className="px-3 py-3 text-right font-medium">Thao tác</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {filtered.map((doc) => (
                  <tr key={doc.id}>
                    <td className="px-3 py-4">
                      <div className="flex items-center gap-3">
                        <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-accent text-primary">
                          <FileText className="size-4" />
                        </span>
                        <div className="min-w-0">
                          <p className="max-w-64 truncate font-medium text-ink" title={doc.file_name}>
                            {doc.title}
                          </p>
                          <p className="max-w-64 truncate text-xs text-muted-foreground">
                            {doc.file_name}
                          </p>
                        </div>
                      </div>
                    </td>
                    <td className="px-3 py-4">
                      <Link
                        to="/subjects/$id"
                        params={{ id: doc.subject_id }}
                        className="text-xs font-medium text-primary hover:underline"
                      >
                        {doc.subject_name}
                      </Link>
                    </td>
                    <td className="px-3 py-4">
                      <span className="rounded-full bg-muted px-2.5 py-1 text-xs font-medium">
                        {doc.file_type}
                      </span>
                    </td>
                    <td className="px-3 py-4 text-muted-foreground">
                      {formatFileSize(doc.file_size)}
                    </td>
                    <td className="px-3 py-4 text-muted-foreground">
                      {new Date(doc.created_at).toLocaleDateString("vi-VN")}
                    </td>
                    <td className="px-3 py-4">
                      <div className="flex justify-end gap-1">
                        <Button asChild size="sm" variant="outline">
                          <Link
                            to="/quiz-generator"
                            search={{ subjectId: doc.subject_id, documentId: doc.id }}
                          >
                            <Sparkles /> Tạo đề AI
                          </Link>
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={`Xem nội dung ${doc.title}`}
                          title="Xem nội dung trích xuất"
                          onClick={() => void showContent(doc)}
                        >
                          <Eye />
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={`Xóa ${doc.title}`}
                          title="Xóa tài liệu"
                          onClick={() => {
                            setDeleteError("");
                            setDeleting(doc);
                          }}
                        >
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
      </SectionCard>

      <DocumentUploadDialog
        open={uploadOpen}
        onOpenChange={setUploadOpen}
        subjects={subjects}
        uploadSubjectId={uploadSubjectId}
        onChangeSubjectId={setUploadSubjectId}
        selectedFile={selectedFile}
        onSelectFile={(file) => {
          void handleSelectUploadFile(file);
        }}
        uploading={uploading}
        uploadError={uploadError}
        onSubmitUpload={(event) => void handleUploadSubmit(event)}
        creatingSubject={creatingSubject}
        onToggleCreatingSubject={(next) => {
          setUploadError("");
          setCreatingSubject(next);
        }}
        newSubjectName={newSubjectName}
        onChangeNewSubjectName={setNewSubjectName}
        creatingSubjectBusy={creatingSubjectBusy}
        onSubmitNewSubject={(event) => void handleCreateInlineSubject(event)}
        detectingSubject={detectingSubject}
        detectedSubject={detectedSubject}
      />

      <DocumentPreviewDialog
        open={previewOpen}
        onOpenChange={setPreviewOpen}
        previewing={previewing}
        content={content}
        contentLoading={contentLoading}
        contentError={contentError}
      />

      <DocumentDeleteDialog
        deleting={deleting}
        deleteBusy={deleteBusy}
        deleteError={deleteError}
        onCancel={() => setDeleting(null)}
        onConfirm={() => void confirmDelete()}
      />
    </PageLayout>
  );
}
