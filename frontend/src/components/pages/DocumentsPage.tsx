import { isAxiosError } from "axios";
import { useCallback, useEffect, useMemo, useState, type FormEvent } from "react";
import {
  Cloud,
  Eye,
  FileText,
  FolderOpen,
  Image as ImageIcon,
  LoaderCircle,
  Plus,
  Search,
  Sparkles,
  Upload,
} from "lucide-react";
import { Link } from "@tanstack/react-router";
import { Button } from "@/components/ui/button";
import { PageLayout, SectionCard, StatCard } from "@/components/layout/PageLayout";
import {
  DocumentDeleteDialog,
  DocumentMoveSubjectDialog,
  DocumentPreviewDialog,
  DocumentUploadDialog,
  type DocumentWithSubject,
  type UploadProgressItem,
} from "@/components/pages/DocumentDialogs";
import { DocumentsTable } from "@/components/pages/DocumentsTable";
import {
  GoogleDrivePickerDialog,
  useGoogleDriveStatus,
} from "@/components/pages/GoogleDrivePickerDialog";
import { extractApiError } from "@/lib/api-client";
import {
  deleteDocument,
  fetchDocumentContent,
  fetchSubjectDocuments,
  importGoogleDriveDocuments,
  importGoogleDriveDocumentsAuto,
  updateDocumentSubject,
  uploadSubjectDocument,
} from "@/lib/document-api";
import {
  formatDocumentUploadError,
  isImageFileType,
  MAX_UPLOAD_BATCH_FILES,
  validateDocumentBatch,
  validateDocumentFile,
} from "@/lib/document-helpers";
import { detectSubjectFromFile, type SubjectDetectionResult } from "@/lib/subject-detect";
import { createSubject, deleteSubject, fetchSubjects } from "@/lib/subject-api";
import type { DocumentStorageProvider, GoogleDriveImportItem } from "@/types/document";
import type { Subject } from "@/types/subject";

type FileTypeFilter = "" | "PDF" | "TXT" | "IMAGE";

function parseFileTypeFilter(value: string): FileTypeFilter {
  if (value === "PDF" || value === "TXT" || value === "IMAGE") return value;
  return "";
}

export function DocumentsPage() {
  const drive = useGoogleDriveStatus();
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [documents, setDocuments] = useState<DocumentWithSubject[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [driveBanner, setDriveBanner] = useState<{ tone: "success" | "error"; message: string } | null>(null);
  const [search, setSearch] = useState("");
  const [subjectFilter, setSubjectFilter] = useState("");
  const [typeFilter, setTypeFilter] = useState<FileTypeFilter>("");

  const [uploadOpen, setUploadOpen] = useState(false);
  const [uploadSubjectId, setUploadSubjectId] = useState("");
  const [selectedFiles, setSelectedFiles] = useState<File[]>([]);
  const [uploadProgress, setUploadProgress] = useState<UploadProgressItem[]>([]);
  const [storageProvider, setStorageProvider] = useState<DocumentStorageProvider>("LOCAL");
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState("");
  const [lastUploaded, setLastUploaded] = useState<DocumentWithSubject | null>(null);

  const [drivePickerOpen, setDrivePickerOpen] = useState(false);
  const [driveImporting, setDriveImporting] = useState(false);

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
  const [moving, setMoving] = useState<DocumentWithSubject | null>(null);
  const [moveBusy, setMoveBusy] = useState(false);
  const [moveError, setMoveError] = useState("");

  const { refresh: refreshDrive } = drive;
  useEffect(() => {
    if (typeof window === "undefined") return;
    const params = new URLSearchParams(window.location.search);
    const driveState = params.get("drive");
    if (driveState === "connected") {
      setDriveBanner({ tone: "success", message: "Đã kết nối Google Drive thành công." });
      void refreshDrive();
      params.delete("drive");
      const next = `${window.location.pathname}${params.toString() ? `?${params.toString()}` : ""}`;
      window.history.replaceState({}, "", next);
    } else if (driveState === "error") {
      const reason = params.get("reason") || "Không thể kết nối Google Drive.";
      setDriveBanner({ tone: "error", message: `Kết nối Google Drive thất bại: ${reason}` });
      params.delete("drive");
      params.delete("reason");
      const next = `${window.location.pathname}${params.toString() ? `?${params.toString()}` : ""}`;
      window.history.replaceState({}, "", next);
    }
  }, [refreshDrive]);

  const load = useCallback(async () => {
    setLoading(true);
    setError("");
    try {
      const subjectList = await fetchSubjects();
      setSubjects(subjectList);
      setUploadSubjectId((current) =>
        current && subjectList.some((item) => item.id === current) ? current : "",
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
      if (typeFilter === "IMAGE" && !isImageFileType(doc.file_type)) return false;
      if ((typeFilter === "PDF" || typeFilter === "TXT") && doc.file_type !== typeFilter) return false;
      if (!keyword) return true;
      return (
        doc.title.toLowerCase().includes(keyword) ||
        doc.file_name.toLowerCase().includes(keyword) ||
        doc.subject_name.toLowerCase().includes(keyword)
      );
    });
  }, [documents, search, subjectFilter, typeFilter]);

  const pdfCount = useMemo(() => documents.filter((doc) => doc.file_type === "PDF").length, [documents]);
  const imageCount = useMemo(() => documents.filter((doc) => isImageFileType(doc.file_type)).length, [documents]);

  function openUploadDialog() {
    setUploadError("");
    setSelectedFiles([]);
    setUploadProgress([]);
    setStorageProvider("LOCAL");
    setDetectedSubject(null);
    setCreatingSubject(false);
    setNewSubjectName("");
    setUploadSubjectId(subjectFilter || "");
    setUploadOpen(true);
  }

  async function handleAddFiles(incoming: File[]) {
    setUploadError("");
    if (incoming.length === 0) return;

    const combined = [...selectedFiles, ...incoming];
    if (combined.length > MAX_UPLOAD_BATCH_FILES) {
      setUploadError(`Chỉ có thể chọn tối đa ${MAX_UPLOAD_BATCH_FILES} tệp mỗi lần tải lên.`);
      return;
    }

    const firstInvalid = incoming.map((file) => validateDocumentFile(file)).find(Boolean);
    if (firstInvalid) {
      setUploadError(firstInvalid);
      return;
    }

    setSelectedFiles(combined);
    setUploadProgress(
      combined.map((file) => ({ name: file.name, progress: 0, status: "pending" })),
    );

    const firstNew = incoming[0];
    if (selectedFiles.length === 0 && firstNew) {
      setDetectingSubject(true);
      try {
        const { detection } = await detectSubjectFromFile(firstNew, subjects);
        setDetectedSubject(detection);
        if (detection.matched_subject_id) {
          setUploadSubjectId(detection.matched_subject_id);
        } else if (!subjectFilter) {
          setUploadSubjectId("");
        }
        setNewSubjectName(detection.suggested_subject_name);
      } catch {
        // Keep manual subject selection available.
      } finally {
        setDetectingSubject(false);
      }
    }
  }

  function handleRemoveFile(index: number) {
    setSelectedFiles((current) => {
      const next = current.filter((_, idx) => idx !== index);
      setUploadProgress(next.map((file) => ({ name: file.name, progress: 0, status: "pending" })));
      if (next.length === 0) setDetectedSubject(null);
      return next;
    });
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

  async function resolveTargetSubjectForFiles(firstFile: File) {
    let targetSubjectId = uploadSubjectId;
    let subjectName = subjects.find((item) => item.id === targetSubjectId)?.name ?? "";
    let autoCreatedSubjectId: string | null = null;

    if (!targetSubjectId) {
      const detection =
        detectedSubject ?? (await detectSubjectFromFile(firstFile, subjects)).detection;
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

    return { targetSubjectId, subjectName, autoCreatedSubjectId };
  }

  async function handleUploadSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (selectedFiles.length === 0) {
      setUploadError("Vui lòng chọn ít nhất một tệp PDF, TXT hoặc ảnh.");
      return;
    }
    const batchError = validateDocumentBatch(selectedFiles);
    if (batchError) {
      setUploadError(batchError);
      return;
    }
    setUploadError("");
    setUploading(true);
    let autoCreatedSubjectId: string | null = null;
    try {
      const firstFile = selectedFiles[0]!;
      const resolved = await resolveTargetSubjectForFiles(firstFile);
      autoCreatedSubjectId = resolved.autoCreatedSubjectId;

      let lastSuccess: DocumentWithSubject | null = null;
      let failedCount = 0;
      for (let i = 0; i < selectedFiles.length; i++) {
        const file = selectedFiles[i]!;
        setUploadProgress((cur) => cur.map((it, idx) => (idx === i ? { ...it, status: "uploading", progress: 5 } : it)));
        try {
          const uploaded = await uploadSubjectDocument(resolved.targetSubjectId, file, {
            storage: storageProvider,
            onProgress: (p) => setUploadProgress((cur) => cur.map((it, idx) => (idx === i ? { ...it, status: "uploading", progress: p } : it))),
          });
          lastSuccess = { ...uploaded, subject_name: resolved.subjectName || "Môn học" };
          setUploadProgress((cur) => cur.map((it, idx) => (idx === i ? { ...it, status: "done", progress: 100 } : it)));
        } catch (fileCause) {
          failedCount += 1;
          const message = isAxiosError(fileCause) ? formatDocumentUploadError(fileCause) : fileCause instanceof Error ? fileCause.message : "Không thể tải tệp lên.";
          setUploadProgress((cur) => cur.map((it, idx) => (idx === i ? { ...it, status: "error", error: message } : it)));
          if (selectedFiles.length === 1) throw fileCause;
        }
      }

      if (lastSuccess) {
        setLastUploaded(lastSuccess);
      }
      await load();
      if (failedCount === 0) {
        setUploadOpen(false);
        setSelectedFiles([]);
        setUploadProgress([]);
      } else {
        setUploadError(`Đã tải xong ${selectedFiles.length - failedCount}/${selectedFiles.length} tệp; ${failedCount} tệp gặp lỗi.`);
      }
    } catch (cause) {
      if (autoCreatedSubjectId) {
        await deleteSubject(autoCreatedSubjectId).catch(() => {});
      }
      setUploadError(
        isAxiosError(cause)
          ? formatDocumentUploadError(cause)
          : cause instanceof Error
            ? cause.message
            : "Không thể tải tài liệu lên.",
      );
    } finally {
      setUploading(false);
    }
  }

  async function handleImportFromDrive(items: GoogleDriveImportItem[]) {
    if (items.length === 0) return;
    setDriveImporting(true);
    setError("");
    try {
      const explicitSubjectId = uploadSubjectId || subjectFilter || "";
      const imported = explicitSubjectId
        ? await importGoogleDriveDocuments(explicitSubjectId, items)
        : await importGoogleDriveDocumentsAuto(items);
      const updatedSubjects = await fetchSubjects();
      setSubjects(updatedSubjects);
      const subjectNameById = new Map(updatedSubjects.map((s) => [s.id, s.name]));
      if (imported[0]) {
        const subjectName = subjectNameById.get(imported[0].subject_id) ?? "Môn học";
        setLastUploaded({ ...imported[0], subject_name: subjectName });
      }
      const uniqueSubjectIds = new Set(imported.map((doc) => doc.subject_id));
      const resolvedName = imported[0] ? subjectNameById.get(imported[0].subject_id) ?? "Môn học" : "Môn học";
      setDriveBanner({
        tone: "success",
        message: uniqueSubjectIds.size === 1
          ? `Đã nhập ${imported.length} tài liệu từ Google Drive vào môn “${resolvedName}”.`
          : `Đã nhập ${imported.length} tài liệu từ Google Drive và tự phân loại môn học.`,
      });
      setDrivePickerOpen(false);
      setUploadOpen(false);
      await load();
    } catch (cause) {
      setDriveBanner({ tone: "error", message: extractApiError(cause).message });
    } finally {
      setDriveImporting(false);
    }
  }

  async function handleCreateSubjectForMove(name: string): Promise<Subject> {
    const created = await createSubject({ name, description: null });
    setSubjects((current) => [created, ...current]);
    return created;
  }

  async function handleConfirmMoveSubject(targetSubjectId: string) {
    if (!moving) return;
    setMoveBusy(true);
    setMoveError("");
    try {
      const updated = await updateDocumentSubject(moving.id, targetSubjectId);
      const targetName = subjects.find((s) => s.id === targetSubjectId)?.name ?? "Môn học";
      if (lastUploaded?.id === updated.id) setLastUploaded({ ...updated, subject_name: targetName });
      setMoving(null);
      setDriveBanner({ tone: "success", message: `Đã chuyển “${updated.title}” sang môn “${targetName}”.` });
      await load();
    } catch (cause) {
      setMoveError(extractApiError(cause).message);
    } finally {
      setMoveBusy(false);
    }
  }

  async function showContent(doc: DocumentWithSubject) {
    setPreviewing(doc);
    setPreviewOpen(true);
    setContent("");
    setContentError("");
    if (isImageFileType(doc.file_type) || doc.file_type === "PDF") {
      setContentLoading(false);
      return;
    }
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
      description="Tải lên giáo trình PDF, TXT hoặc ảnh (tối đa 20 tệp/lần, 50 MB/tệp), kết nối Google Drive và tạo đề AI."
      action={
        <>
          {drive.status?.configured && (
            <Button
              variant="outline"
              onClick={() => {
                if (drive.status?.connected) {
                  setDrivePickerOpen(true);
                } else {
                  void drive.connect("/documents");
                }
              }}
            >
              <Cloud /> {drive.status.connected ? "Chọn từ Drive" : "Kết nối Drive"}
            </Button>
          )}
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
      {driveBanner && (
        <div
          role={driveBanner.tone === "error" ? "alert" : "status"}
          className={`flex items-center justify-between gap-3 rounded-xl border p-3 text-sm ${
            driveBanner.tone === "error"
              ? "border-destructive/30 bg-destructive/10 text-destructive"
              : "border-success/30 bg-success/10 text-success"
          }`}
        >
          <span>{driveBanner.message}</span>
          <button type="button" onClick={() => setDriveBanner(null)} className="text-xs underline">
            Đóng
          </button>
        </div>
      )}

      <div className="grid gap-4 sm:grid-cols-3">
        <StatCard label="Tổng tài liệu" value={String(documents.length)} note={`Trên ${subjects.length} môn học`} icon={FolderOpen} />
        <StatCard label="Tài liệu PDF" value={String(pdfCount)} note="Giáo trình, slide, đề cương" icon={FileText} tone="info" />
        <StatCard label="Tài liệu ảnh" value={String(imageCount)} note="PNG, JPG, WEBP — AI đọc trực tiếp" icon={ImageIcon} tone="success" />
      </div>

      {lastUploaded && (
        <SectionCard className="flex flex-wrap items-center justify-between gap-4 border border-primary/20 bg-accent/40">
          <div className="min-w-0">
            <p className="text-sm font-semibold text-ink">
              Đã tải lên “{lastUploaded.title}” ({lastUploaded.subject_name})
            </p>
            <p className="mt-1 text-xs text-muted-foreground">
              {isImageFileType(lastUploaded.file_type)
                ? "AI có thể đọc trực tiếp chữ, sơ đồ và công thức trong ảnh này."
                : "Hệ thống đã sẵn sàng để xem nội dung và tạo bộ câu hỏi ôn tập từ tài liệu này."}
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
              <option value="IMAGE">Ảnh (PNG/JPG/WEBP)</option>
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
              Tải lên PDF, TXT hoặc ảnh PNG/JPG/WEBP (tối đa 50 MB/tệp). AI sẽ tự nhận diện và tạo môn học phù hợp.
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
                ? "Tải lên PDF, TXT hoặc ảnh (tối đa 20 tệp/lần, 50 MB/tệp) để AI đọc và tạo đề thi."
                : "Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc môn học."}
            </p>
            {documents.length === 0 && (
              <Button className="mt-4" onClick={openUploadDialog}>
                <Upload /> Tải tài liệu đầu tiên
              </Button>
            )}
          </div>
        ) : (
      <DocumentsTable documents={filtered} onPreview={(doc) => void showContent(doc)} onChangeSubject={(doc) => { setMoveError(""); setMoving(doc); }} onDelete={(doc) => { setDeleteError(""); setDeleting(doc); }} />
        )}
      </SectionCard>

      <DocumentUploadDialog
        open={uploadOpen} onOpenChange={setUploadOpen} subjects={subjects}
        uploadSubjectId={uploadSubjectId} onChangeSubjectId={setUploadSubjectId}
        selectedFiles={selectedFiles} onAddFiles={(files) => void handleAddFiles(files)} onRemoveFile={handleRemoveFile}
        uploading={uploading} uploadProgress={uploadProgress} uploadError={uploadError}
        onSubmitUpload={(event) => void handleUploadSubmit(event)}
        creatingSubject={creatingSubject} onToggleCreatingSubject={(next) => { setUploadError(""); setCreatingSubject(next); }}
        newSubjectName={newSubjectName} onChangeNewSubjectName={setNewSubjectName}
        creatingSubjectBusy={creatingSubjectBusy} onSubmitNewSubject={(event) => void handleCreateInlineSubject(event)}
        detectingSubject={detectingSubject} detectedSubject={detectedSubject}
        storageProvider={storageProvider} onChangeStorageProvider={setStorageProvider}
        driveStatus={drive.status} onConnectDrive={() => void drive.connect("/documents")}
        onOpenDrivePicker={() => {
          setUploadOpen(false);
          setDrivePickerOpen(true);
        }}
      />
      <GoogleDrivePickerDialog open={drivePickerOpen} onOpenChange={setDrivePickerOpen} driveStatus={drive.status} busy={driveImporting} onConfirm={(items) => void handleImportFromDrive(items)} />
      <DocumentPreviewDialog open={previewOpen} onOpenChange={setPreviewOpen} previewing={previewing} content={content} contentLoading={contentLoading} contentError={contentError} />
      <DocumentMoveSubjectDialog moving={moving} subjects={subjects} busy={moveBusy} error={moveError} onCancel={() => setMoving(null)} onConfirm={(targetId) => void handleConfirmMoveSubject(targetId)} onCreateSubject={handleCreateSubjectForMove} />
      <DocumentDeleteDialog deleting={deleting} deleteBusy={deleteBusy} deleteError={deleteError} onCancel={() => setDeleting(null)} onConfirm={() => void confirmDelete()} />
    </PageLayout>
  );
}
