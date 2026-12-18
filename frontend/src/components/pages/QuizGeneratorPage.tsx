import { useEffect, useMemo, useRef, useState, type ChangeEvent, type DragEvent } from "react";
import {
  ArrowLeft,
  ArrowRight,
  BookOpen,
  Check,
  ChevronLeft,
  ChevronRight,
  FileText,
  LoaderCircle,
  Sparkles,
  Upload,
} from "lucide-react";
import { Link } from "@tanstack/react-router";
import { PageLayout, SectionCard } from "@/components/layout/PageLayout";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import {
  DIFFICULTIES,
  ErrorAlert,
  formatGenerationError,
  isDifficulty,
  OPTION_KEYS,
  parseQuestionCount,
  QuestionEditor,
  QuestionNavGrid,
  selectClass,
  SourceCard,
  StepHeading,
  difficultyLabel,
} from "@/components/pages/QuizGenerationComponents";
import {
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
import {
  extractDocumentHeadings,
  extractFocusedSection,
} from "@/lib/text-focus";
import {
  detectSubjectFromFile,
  type SubjectDetectionResult,
} from "@/lib/subject-detect";
import { extractApiError } from "@/lib/api-client";
import { confirmQuizPreview, generateQuizPreview } from "@/lib/quiz-generation-api";
import { loadStudyPreferences } from "@/lib/study-preferences";
import { createSubject, deleteSubject, fetchSubjects } from "@/lib/subject-api";
import type { StudyDocument } from "@/types/document";
import type { Subject } from "@/types/subject";
import type {
  GeneratedQuestion,
  QuizDifficulty,
  QuizPreview,
  SavedQuiz,
} from "@/types/quiz-generation";

type SourceMode = "upload" | "document" | "text";

const MAX_AI_CHARS = 15_000;

function stripFileExtension(name: string): string {
  return name.replace(/\.(pdf|docx|txt)$/i, "").trim();
}

export function QuizGeneratorPage({
  initialSubjectId,
  initialDocumentId,
}: {
  initialSubjectId?: string | undefined;
  initialDocumentId?: string | undefined;
} = {}) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [documents, setDocuments] = useState<StudyDocument[]>([]);
  const [subjectId, setSubjectId] = useState(initialSubjectId ?? "");
  const [subjectLoading, setSubjectLoading] = useState(true);
  const [documentsLoading, setDocumentsLoading] = useState(false);
  const [sourceMode, setSourceMode] = useState<SourceMode>(
    initialDocumentId ? "document" : initialSubjectId ? "document" : "upload",
  );
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [draggingFile, setDraggingFile] = useState(false);
  const [cachedDocxText, setCachedDocxText] = useState<string | null>(null);
  const [detectingSubject, setDetectingSubject] = useState(false);
  const [detectedSubject, setDetectedSubject] = useState<SubjectDetectionResult | null>(null);
  const [creatingSuggestedSubject, setCreatingSuggestedSubject] = useState(false);
  const [documentId, setDocumentId] = useState(initialDocumentId ?? "");
  const [sourceText, setSourceText] = useState("");
  const [focusTopic, setFocusTopic] = useState("");
  const [detectedHeadings, setDetectedHeadings] = useState<string[]>([]);
  const [title, setTitle] = useState("");
  const [numberOfQuestions, setNumberOfQuestions] = useState<5 | 10 | 15>(
    () => loadStudyPreferences().defaultQuestionCount,
  );
  const [difficulty, setDifficulty] = useState<QuizDifficulty>(
    () => loadStudyPreferences().defaultDifficulty,
  );
  const [generating, setGenerating] = useState(false);
  const [saving, setSaving] = useState(false);
  const [pageError, setPageError] = useState("");
  const [trimmedNotice, setTrimmedNotice] = useState("");
  const [preview, setPreview] = useState<QuizPreview | null>(null);
  const [questions, setQuestions] = useState<GeneratedQuestion[]>([]);
  const [generatedCount, setGeneratedCount] = useState(0);
  const [savedQuiz, setSavedQuiz] = useState<SavedQuiz | null>(null);
  const [currentPage, setCurrentPage] = useState(0);

  const selectedDocument = useMemo(
    () => documents.find((item) => item.id === documentId) ?? null,
    [documents, documentId],
  );
  const textLength = Array.from(sourceText.trim()).length;

  useEffect(() => {
    let active = true;
    fetchSubjects()
      .then((items) => {
        if (!active) return;
        setSubjects(items);
        setSubjectId((current) => {
          if (initialSubjectId && items.some((item) => item.id === initialSubjectId)) {
            return initialSubjectId;
          }
          if (current && items.some((item) => item.id === current)) return current;
          return initialSubjectId ? items[0]?.id || "" : "";
        });
      })
      .catch((cause: unknown) => {
        if (active) setPageError(extractApiError(cause).message);
      })
      .finally(() => {
        if (active) setSubjectLoading(false);
      });
    return () => {
      active = false;
    };
  }, [initialSubjectId]);

  useEffect(() => {
    if (!subjectId) {
      setDocuments([]);
      setDocumentId("");
      return;
    }
    let active = true;
    setDocumentsLoading(true);
    setDocumentId((current) =>
      initialDocumentId && subjectId === initialSubjectId
        ? initialDocumentId
        : current === initialDocumentId
          ? current
          : "",
    );
    fetchSubjectDocuments(subjectId)
      .then((items) => {
        if (!active) return;
        setDocuments(items);
        if (initialDocumentId && items.some((item) => item.id === initialDocumentId)) {
          setSourceMode("document");
          setDocumentId(initialDocumentId);
          const matched = items.find((item) => item.id === initialDocumentId);
          if (matched) {
            setTitle((current) => current || `Ôn tập: ${matched.title}`.slice(0, 200));
          }
        }
      })
      .catch((cause: unknown) => {
        if (active) setPageError(extractApiError(cause).message);
      })
      .finally(() => {
        if (active) setDocumentsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [subjectId, initialDocumentId, initialSubjectId]);

  async function processSelectedFile(file: File | null) {
    setPageError("");
    setTrimmedNotice("");
    setSelectedFile(file);
    setCachedDocxText(null);
    setDetectedSubject(null);
    setDetectedHeadings([]);
    if (!file) return;
    if (!title.trim()) {
      setTitle(stripFileExtension(file.name).slice(0, 200));
    }
    if (!file.name.toLowerCase().endsWith(".docx")) {
      const sizeError = validateDocumentFileSize(file);
      if (sizeError) setPageError(sizeError);
    }
    if (file.name.toLowerCase().endsWith(".txt")) {
      file.text().then((txt) => setDetectedHeadings(extractDocumentHeadings(txt))).catch(() => {});
    }
    setDetectingSubject(true);
    try {
      const { detection, extractedDocxText } = await detectSubjectFromFile(file, subjects);
      if (extractedDocxText !== undefined) {
        setCachedDocxText(extractedDocxText);
        setDetectedHeadings(extractDocumentHeadings(extractedDocxText));
      }
      setDetectedSubject(detection);
      if (detection.matched_subject_id) {
        setSubjectId(detection.matched_subject_id);
      }
    } catch {
      // Detection failure should not block manual selection.
    } finally {
      setDetectingSubject(false);
    }
  }

  async function onFileSelected(event: ChangeEvent<HTMLInputElement>) {
    const file = event.currentTarget.files?.[0] ?? null;
    event.currentTarget.value = "";
    await processSelectedFile(file);
  }

  function onFileDrop(event: DragEvent<HTMLButtonElement>) {
    event.preventDefault();
    setDraggingFile(false);
    if (generating) return;
    const file = event.dataTransfer.files?.[0] ?? null;
    if (file) void processSelectedFile(file);
  }

  async function handleCreateSuggestedSubject() {
    if (!detectedSubject) return;
    setCreatingSuggestedSubject(true);
    setPageError("");
    try {
      const created = await createSubject({
        name: detectedSubject.suggested_subject_name,
        description: `Lĩnh vực: ${detectedSubject.field}`,
      });
      setSubjects((current) => [created, ...current]);
      setSubjectId(created.id);
      setDetectedSubject({ ...detectedSubject, matched_subject_id: created.id });
    } catch (cause) {
      setPageError(extractApiError(cause).message);
    } finally {
      setCreatingSuggestedSubject(false);
    }
  }

  async function handleGenerate() {
    setPageError("");
    setTrimmedNotice("");

    if (sourceMode === "upload" && !selectedFile) {
      setPageError("Vui lòng chọn tệp PDF, DOCX hoặc TXT từ máy.");
      return;
    }
    if (sourceMode === "document") {
      if (!subjectId) {
        setPageError("Vui lòng chọn môn học.");
        return;
      }
      if (!documentId) {
        setPageError("Vui lòng chọn tài liệu nguồn.");
        return;
      }
    }
    if (sourceMode === "text") {
      if (!subjectId) {
        setPageError("Vui lòng chọn môn học.");
        return;
      }
      if (textLength < 150 || textLength > MAX_AI_CHARS) {
        setPageError("Văn bản nguồn phải có từ 150 đến 15.000 ký tự sau khi chuẩn hóa.");
        return;
      }
    }

    const effectiveTitle =
      title.trim() ||
      (selectedFile ? stripFileExtension(selectedFile.name).slice(0, 200) : "") ||
      (selectedDocument ? `Ôn tập: ${selectedDocument.title}`.slice(0, 200) : "");
    if (!effectiveTitle) {
      setPageError("Vui lòng nhập tiêu đề bộ đề.");
      return;
    }
    if (!title.trim()) {
      setTitle(effectiveTitle);
    }

    setGenerating(true);
    let autoCreatedSubjectId: string | null = null;
    try {
      let targetSubjectId = subjectId;
      let rawText = "";

      if (sourceMode === "upload" && selectedFile) {
        const lowerName = selectedFile.name.toLowerCase();
        let fileToUpload: File = selectedFile;
        if (lowerName.endsWith(".docx")) {
          const docxText = (cachedDocxText ?? (await extractDocxText(selectedFile))).trim();
          const txtName = `${stripFileExtension(selectedFile.name) || "tai-lieu"}.txt`;
          fileToUpload = new File([docxText], txtName, { type: "text/plain" });
        } else if (!lowerName.endsWith(".pdf") && !lowerName.endsWith(".txt")) {
          setPageError("Chỉ hỗ trợ tệp PDF, DOCX hoặc TXT.");
          return;
        } else {
          const sizeError = validateDocumentFileSize(selectedFile);
          if (sizeError) {
            setPageError(sizeError);
            return;
          }
        }

        if (!targetSubjectId) {
          const detection =
            detectedSubject ?? (await detectSubjectFromFile(selectedFile, subjects)).detection;
          if (detection.matched_subject_id) {
            targetSubjectId = detection.matched_subject_id;
          } else {
            const created = await createSubject({
              name: detection.suggested_subject_name,
              description: `Lĩnh vực: ${detection.field}`,
            });
            targetSubjectId = created.id;
            autoCreatedSubjectId = created.id;
            setSubjects((current) => [created, ...current]);
          }
          setSubjectId(targetSubjectId);
        }

        const uploaded = await uploadSubjectDocument(targetSubjectId, fileToUpload);
        setDocuments((current) => [uploaded, ...current.filter((item) => item.id !== uploaded.id)]);
        setDocumentId(uploaded.id);
        rawText = await fetchDocumentContent(uploaded.id);
      } else if (sourceMode === "document") {
        rawText = await fetchDocumentContent(documentId);
      } else {
        rawText = sourceText;
      }

      const clamped = extractFocusedSection(rawText, focusTopic, MAX_AI_CHARS);
      if (!clamped.matchedFocus) {
        setPageError(
          `Không tìm thấy chương hoặc từ khóa “${focusTopic.trim()}” trong tài liệu. Hãy thử từ khóa khác hoặc để trống.`,
        );
        return;
      }
      if (clamped.originalLength < 150) {
        setPageError(
          `Nguồn chỉ có ${clamped.originalLength.toLocaleString("vi-VN")} ký tự. Nội dung cần ít nhất 150 ký tự.`,
        );
        return;
      }
      if (clamped.trimmed) {
        setTrimmedNotice(
          focusTopic.trim()
            ? `Đã lọc phần tài liệu theo “${focusTopic.trim()}” (tối đa 15.000 ký tự trên tổng ${clamped.originalLength.toLocaleString("vi-VN")} ký tự).`
            : `Tài liệu dài ${clamped.originalLength.toLocaleString("vi-VN")} ký tự; AI đã trích 15.000 ký tự đầu tiên để tạo câu hỏi.`,
        );
      }

      const result = await generateQuizPreview({
        subjectId: targetSubjectId,
        sourceText: clamped.text,
        numberOfQuestions,
        difficulty,
      });
      setPreview(result);
      setQuestions(result.questions);
      setGeneratedCount(result.questions.length);
      setCurrentPage(0);
    } catch (cause) {
      if (autoCreatedSubjectId) {
        await deleteSubject(autoCreatedSubjectId).catch(() => {});
        setSubjects((current) => current.filter((item) => item.id !== autoCreatedSubjectId));
        setSubjectId("");
      }
      if (cause instanceof Error && !(cause as { isAxiosError?: unknown }).isAxiosError) {
        setPageError(cause.message);
      } else if (sourceMode === "upload") {
        const uploadMessage = formatDocumentUploadError(cause);
        setPageError(uploadMessage || formatGenerationError(cause));
      } else {
        setPageError(formatGenerationError(cause));
      }
    } finally {
      setGenerating(false);
    }
  }

  function updateQuestion(index: number, patch: Partial<GeneratedQuestion>) {
    setQuestions((current) =>
      current.map((question, questionIndex) =>
        questionIndex === index ? { ...question, ...patch } : question,
      ),
    );
  }

  function updateOption(
    index: number,
    key: (typeof OPTION_KEYS)[number],
    value: string,
  ) {
    const question = questions[index];
    if (!question) return;
    updateQuestion(index, { options: { ...question.options, [key]: value } });
  }

  async function handleSave() {
    if (!preview || !subjectId) return;
    setPageError("");
    setSaving(true);
    try {
      const saved = await confirmQuizPreview(subjectId, {
        previewId: preview.previewId,
        title: title.trim(),
        difficulty,
        questions,
      });
      setSavedQuiz(saved);
      setPreview(null);
    } catch (cause) {
      setPageError(formatGenerationError(cause));
    } finally {
      setSaving(false);
    }
  }

  function cancelPreview() {
    setPreview(null);
    setQuestions([]);
    setGeneratedCount(0);
    setPageError("");
    setCurrentPage(0);
  }

  function startAnotherQuiz() {
    setSavedQuiz(null);
    setTitle("");
    setSourceText("");
    setFocusTopic("");
    setDetectedHeadings([]);
    setSelectedFile(null);
    setDetectedSubject(null);
    setTrimmedNotice("");
  }

  if (savedQuiz) {
    return (
      <PageLayout
        title="Đã lưu bộ đề"
        description="Bộ đề và các câu hỏi đã được lưu thành công."
      >
        <SectionCard className="mx-auto max-w-2xl p-8 text-center">
          <span className="mx-auto grid size-14 place-items-center rounded-full bg-success-soft text-success">
            <Check className="size-7" />
          </span>
          <h2 className="mt-4 text-xl font-semibold text-ink">{savedQuiz.title}</h2>
          <p className="mt-2 text-sm text-muted-foreground">
            Đã lưu {savedQuiz.questionCount} câu hỏi · {difficultyLabel(savedQuiz.difficulty)}
          </p>
          <div className="mt-6 flex flex-wrap justify-center gap-3">
            <Button asChild>
              <Link to="/quizzes/$id" params={{ id: savedQuiz.id }}>
                Xem & làm bài ngay
              </Link>
            </Button>
            <Button asChild variant="outline">
              <Link to="/quizzes">Đến thư viện bộ đề</Link>
            </Button>
            <Button variant="outline" onClick={startAnotherQuiz}>
              Tạo bộ đề khác
            </Button>
          </div>
        </SectionCard>
      </PageLayout>
    );
  }

  if (preview) {
    const totalPages = questions.length;
    const safePage = Math.min(currentPage, Math.max(0, totalPages - 1));
    const currentQuestion = questions[safePage];

    return (
      <PageLayout
        title="Xem trước bộ đề"
        description="Rà soát và chỉnh sửa câu hỏi. Chưa có bộ đề nào được lưu chính thức."
        action={
          <Button variant="outline" onClick={cancelPreview} disabled={saving}>
            <ArrowLeft /> Hủy xem trước
          </Button>
        }
      >
        {pageError && <ErrorAlert message={pageError} />}

        {/* Metadata card */}
        <SectionCard>
          <div className="grid gap-4 md:grid-cols-[1fr_200px_200px]">
            <label className="space-y-2 text-sm font-medium text-ink">
              Tiêu đề bộ đề
              <Input
                value={title}
                maxLength={200}
                onChange={(event) => setTitle(event.target.value)}
              />
            </label>
            <label className="space-y-2 text-sm font-medium text-ink">
              Độ khó
              <select
                className={selectClass}
                value={difficulty}
                onChange={(event) => {
                  if (isDifficulty(event.target.value)) setDifficulty(event.target.value);
                }}
              >
                {DIFFICULTIES.map((item) => (
                  <option key={item.value} value={item.value}>
                    {item.label}
                  </option>
                ))}
              </select>
            </label>
            <div className="flex items-end text-sm text-muted-foreground">
              {questions.length} câu hỏi
              {questions.length < generatedCount
                ? " (đã xóa " + (generatedCount - questions.length) + ")"
                : ""}
            </div>
          </div>
          {trimmedNotice && (
            <p role="status" className="mt-3 rounded-xl bg-accent/50 p-3 text-sm text-ink">
              {trimmedNotice}
            </p>
          )}
          {generatedCount < numberOfQuestions && (
            <p
              role="status"
              className="mt-3 rounded-xl bg-warning-soft p-3 text-sm text-warning"
            >
              AI tạo được {generatedCount}/{numberOfQuestions} câu theo tài liệu. Hãy rà soát
              số câu trước khi lưu.
            </p>
          )}
          <p className="mt-3 text-xs text-muted-foreground">
            Preview hết hạn lúc {new Date(preview.expiresAt).toLocaleTimeString("vi-VN")}.
          </p>
        </SectionCard>

        {questions.length === 0 ? (
          <SectionCard className="text-center">
            <p className="text-sm text-muted-foreground">
              Preview không còn câu hỏi. Hãy hủy và tạo lại để tiếp tục.
            </p>
          </SectionCard>
        ) : (
          <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_240px]">
            {/* Cột trái: editor câu hiện tại + Prev/Next */}
            <div className="space-y-4">
              {currentQuestion && (
                <QuestionEditor
                  key={preview.previewId + "-" + safePage}
                  question={currentQuestion}
                  index={safePage}
                  onChange={(patch) => updateQuestion(safePage, patch)}
                  onOptionChange={(key, value) => updateOption(safePage, key, value)}
                  onDelete={() => {
                    setQuestions((current) => {
                      const next = current.filter((_, i) => i !== safePage);
                      setCurrentPage((p) => Math.min(p, Math.max(0, next.length - 1)));
                      return next;
                    });
                  }}
                />
              )}
              {/* Điều hướng Prev / Next */}
              <div className="flex items-center justify-between gap-3">
                <Button
                  variant="outline"
                  disabled={safePage === 0}
                  onClick={() => setCurrentPage((p) => p - 1)}
                >
                  <ChevronLeft /> Câu trước
                </Button>
                <span className="text-sm text-muted-foreground">
                  {safePage + 1} / {totalPages}
                </span>
                <Button
                  variant="outline"
                  disabled={safePage === totalPages - 1}
                  onClick={() => setCurrentPage((p) => p + 1)}
                >
                  Câu tiếp <ChevronRight />
                </Button>
              </div>
            </div>

            {/* Cột phải: bảng nhảy câu */}
            <div className="space-y-4">
              <SectionCard className="sticky top-5 p-4">
                <p className="mb-3 text-sm font-semibold text-ink">Danh sách câu</p>
                <QuestionNavGrid
                  total={totalPages}
                  current={safePage}
                  onSelect={(i) => setCurrentPage(i)}
                />
                <div className="mt-5 flex flex-col gap-2">
                  <Button
                    onClick={() => void handleSave()}
                    disabled={saving || questions.length === 0 || !title.trim()}
                    className="w-full"
                  >
                    {saving ? <LoaderCircle className="animate-spin" /> : <Check />}
                    {saving ? "Đang lưu…" : "Xác nhận lưu bộ đề"}
                  </Button>
                  <Button
                    variant="outline"
                    onClick={cancelPreview}
                    disabled={saving}
                    className="w-full"
                  >
                    Hủy, không lưu
                  </Button>
                </div>
              </SectionCard>
            </div>
          </div>
        )}

        {/* Nút lưu dự phòng khi hết câu */}
        {questions.length > 0 && (
          <div className="flex flex-wrap justify-end gap-3 xl:hidden">
            <Button variant="outline" onClick={cancelPreview} disabled={saving}>
              Hủy, không lưu
            </Button>
            <Button
              onClick={() => void handleSave()}
              disabled={saving || questions.length === 0 || !title.trim()}
            >
              {saving ? <LoaderCircle className="animate-spin" /> : <Check />}
              {saving ? "Đang lưu…" : "Xác nhận lưu bộ đề"}
            </Button>
          </div>
        )}
      </PageLayout>
    );
  }

  return (
    <PageLayout
      title="Tạo bộ đề bằng AI"
      description="Tải file lên để AI tự nhận diện môn học & tạo đề ngay, hoặc chọn từ môn học đã có."
    >
      {pageError && <ErrorAlert message={pageError} />}
      {subjects.length === 0 && !subjectLoading && sourceMode !== "upload" && (
        <Alert>
          <BookOpen className="size-4" />
          <AlertTitle>Chưa có môn học</AlertTitle>
          <AlertDescription>
            Hãy chuyển sang tab “Tải file tạo nhanh” để AI tự tạo môn học, hoặc tạo môn học trước.
          </AlertDescription>
        </Alert>
      )}
      <div className="grid gap-5 xl:grid-cols-[minmax(0,1.4fr)_minmax(280px,.8fr)]">
        <div className="space-y-5">
          <SectionCard>
            <StepHeading
              step="1"
              title="Chọn nguồn tài liệu"
              detail="Tải file mới (tự nhận diện môn & lưu vào Tài liệu) hoặc chọn từ môn học đã có."
            />
            <div className="grid gap-3 sm:grid-cols-3">
              <SourceCard
                active={sourceMode === "upload"}
                icon={<Upload />}
                title="Tải file tạo nhanh"
                description="Chọn PDF, DOCX hoặc TXT; không cần chọn môn trước."
                onClick={() => setSourceMode("upload")}
              />
              <SourceCard
                active={sourceMode === "document"}
                icon={<BookOpen />}
                title="Tài liệu đã có"
                description="Chọn tài liệu đã tải trong môn học."
                onClick={() => {
                  setSourceMode("document");
                  if (!subjectId && subjects[0]) setSubjectId(subjects[0].id);
                }}
              />
              <SourceCard
                active={sourceMode === "text"}
                icon={<FileText />}
                title="Dán văn bản"
                description="Dán nội dung học tập trực tiếp."
                onClick={() => {
                  setSourceMode("text");
                  if (!subjectId && subjects[0]) setSubjectId(subjects[0].id);
                }}
              />
            </div>

            {sourceMode === "upload" ? (
              <div className="mt-5 space-y-4">
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".pdf,.docx,.txt,application/pdf,application/vnd.openxmlformats-officedocument.wordprocessingml.document,text/plain"
                  aria-label="Chọn tệp PDF, DOCX hoặc TXT"
                  className="sr-only"
                  onChange={(event) => {
                    void onFileSelected(event);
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
                  onDrop={onFileDrop}
                  disabled={generating}
                  className={`flex w-full flex-col items-center justify-center gap-2 rounded-2xl border-2 border-dashed px-4 py-8 text-center transition ${
                    draggingFile
                      ? "border-primary bg-accent/50"
                      : "border-border bg-muted/30 hover:border-primary/50 hover:bg-accent/30"
                  }`}
                >
                  <Upload className="size-7 text-primary" />
                  {selectedFile ? (
                    <>
                      <span className="text-sm font-semibold text-ink">{selectedFile.name}</span>
                      <span className="text-xs text-muted-foreground">
                        {formatFileSize(selectedFile.size)} · Nhấn hoặc kéo thả tệp khác để đổi
                      </span>
                    </>
                  ) : (
                    <>
                      <span className="text-sm font-semibold text-ink">
                        {draggingFile
                          ? "Thả tệp vào đây…"
                          : "Kéo thả file PDF, DOCX, TXT vào đây hoặc nhấn để chọn"}
                      </span>
                      <span className="text-xs text-muted-foreground">
                        AI sẽ tự nhận diện môn học, lưu file vào Tài liệu và sinh bộ đề (tối đa 50 MB).
                      </span>
                    </>
                  )}
                </button>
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
                        onClick={() => void handleCreateSuggestedSubject()}
                      >
                        {creatingSuggestedSubject ? "Đang tạo…" : "Tạo & chọn môn này"}
                      </Button>
                    )}
                  </div>
                )}
                <label className="block space-y-2 text-sm font-medium text-ink">
                  Môn học lưu tài liệu <span className="text-xs font-normal text-muted-foreground">(tùy chọn — để trống AI tự tạo)</span>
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
            ) : (
              <div className="mt-5 space-y-4">
                <label className="block space-y-2 text-sm font-medium text-ink">
                  Môn học
                  <select
                    className={selectClass}
                    value={subjectId}
                    onChange={(event) => setSubjectId(event.target.value)}
                    disabled={subjectLoading || subjects.length === 0}
                  >
                    <option value="">
                      {subjectLoading ? "Đang tải môn học…" : "Chọn môn học"}
                    </option>
                    {subjects.map((subject) => (
                      <option key={subject.id} value={subject.id}>
                        {subject.name}
                      </option>
                    ))}
                  </select>
                </label>

                {sourceMode === "text" ? (
                  <div>
                    <label
                      htmlFor="source-text"
                      className="mb-2 block text-sm font-medium text-ink"
                    >
                      Văn bản nguồn
                    </label>
                    <Textarea
                      id="source-text"
                      rows={9}
                      value={sourceText}
                      onChange={(event) => setSourceText(event.target.value)}
                      placeholder="Dán nội dung tài liệu tại đây…"
                    />
                    <div
                      className={
                        "mt-2 flex justify-between text-xs " +
                        (textLength > MAX_AI_CHARS
                          ? "text-destructive"
                          : "text-muted-foreground")
                      }
                    >
                      <span>Yêu cầu từ 150 đến 15.000 ký tự.</span>
                      <span>{textLength.toLocaleString("vi-VN")} / 15.000</span>
                    </div>
                  </div>
                ) : (
                  <div>
                    <label
                      htmlFor="source-document"
                      className="mb-2 block text-sm font-medium text-ink"
                    >
                      Tài liệu nguồn
                    </label>
                    <select
                      id="source-document"
                      className={selectClass}
                      value={documentId}
                      onChange={(event) => {
                        const nextId = event.target.value;
                        setDocumentId(nextId);
                        setDetectedHeadings([]);
                        const picked = documents.find((item) => item.id === nextId);
                        if (picked && !title.trim()) {
                          setTitle(`Ôn tập: ${picked.title}`.slice(0, 200));
                        }
                        if (nextId) {
                          fetchDocumentContent(nextId)
                            .then((txt) => setDetectedHeadings(extractDocumentHeadings(txt)))
                            .catch(() => {});
                        }
                      }}
                      disabled={!subjectId || documentsLoading}
                    >
                      <option value="">
                        {documentsLoading ? "Đang tải tài liệu…" : "Chọn tài liệu đã tải"}
                      </option>
                      {documents.map((document) => (
                        <option key={document.id} value={document.id}>
                          {document.title} ({document.file_type})
                        </option>
                      ))}
                    </select>
                    {!documentsLoading && documents.length === 0 && (
                      <p className="mt-2 text-sm text-muted-foreground">
                        Môn học này chưa có tài liệu. Bạn có thể chuyển sang tab “Tải file tạo nhanh” hoặc tải ở{" "}
                        <Link className="font-medium text-primary underline" to="/documents">
                          trang Tài liệu
                        </Link>
                        .
                      </p>
                    )}
                    {selectedDocument && (
                      <p className="mt-2 text-xs text-muted-foreground">
                        Nội dung trích xuất: {selectedDocument.file_name}
                      </p>
                    )}
                  </div>
                )}
              </div>
            )}
          </SectionCard>
          <SectionCard>
            <StepHeading
              step="2"
              title="Cấu hình bộ đề"
              detail="Tiêu đề tự gợi ý theo tên file; bạn có thể chỉnh số câu và độ khó."
            />
            <label className="mb-4 block space-y-2 text-sm font-medium text-ink">
              Tiêu đề bộ đề
              <Input
                value={title}
                maxLength={200}
                onChange={(event) => setTitle(event.target.value)}
                placeholder="Tự điền theo tên file hoặc nhập tiêu đề…"
              />
            </label>
            {sourceMode !== "text" && (
              <div className="mb-4 space-y-2">
                <label className="block space-y-2 text-sm font-medium text-ink">
                  Chương / chủ đề muốn đưa vào đề{" "}
                  <span className="text-xs font-normal text-muted-foreground">
                    (tùy chọn — chọn nhiều chương hoặc để trống để tổng hợp toàn bài)
                  </span>
                  <Input
                    value={focusTopic}
                    maxLength={240}
                    onChange={(event) => setFocusTopic(event.target.value)}
                    placeholder="Ví dụ: Chương 1, Chương 2, Chương 3 hoặc để trống để tổng hợp"
                  />
                </label>
                {detectedHeadings.length > 0 && (
                  <div className="flex flex-wrap gap-1.5">
                    <button
                      type="button"
                      onClick={() => setFocusTopic("")}
                      className={`rounded-full border px-2.5 py-1 text-xs transition ${
                        !focusTopic.trim()
                          ? "border-primary bg-accent text-primary"
                          : "border-border bg-muted/40 text-muted-foreground hover:text-ink"
                      }`}
                    >
                      Tổng hợp tất cả
                    </button>
                    {detectedHeadings.map((heading) => {
                      const selectedList = focusTopic
                        .split(/[,;\n]+/)
                        .map((item) => item.trim())
                        .filter(Boolean);
                      const isSelected = selectedList.includes(heading);
                      return (
                        <button
                          key={heading}
                          type="button"
                          onClick={() => {
                            const next = isSelected
                              ? selectedList.filter((item) => item !== heading)
                              : [...selectedList, heading];
                            setFocusTopic(next.join(", "));
                          }}
                          className={`rounded-full border px-2.5 py-1 text-xs transition ${
                            isSelected
                              ? "border-primary bg-accent text-primary"
                              : "border-border bg-muted/40 text-muted-foreground hover:text-ink"
                          }`}
                        >
                          {heading}
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>
            )}
            <div className="grid gap-4 sm:grid-cols-2">
              <label className="space-y-2 text-sm font-medium text-ink">
                Số câu hỏi
                <select
                  className={selectClass}
                  value={numberOfQuestions}
                  onChange={(event) =>
                    setNumberOfQuestions(parseQuestionCount(event.target.value))
                  }
                >
                  {[5, 10, 15].map((count) => (
                    <option key={count} value={count}>
                      {count} câu
                    </option>
                  ))}
                </select>
              </label>
              <label className="space-y-2 text-sm font-medium text-ink">
                Độ khó
                <select
                  className={selectClass}
                  value={difficulty}
                  onChange={(event) => {
                    if (isDifficulty(event.target.value)) setDifficulty(event.target.value);
                  }}
                >
                  {DIFFICULTIES.map((item) => (
                    <option key={item.value} value={item.value}>
                      {item.label}
                    </option>
                  ))}
                </select>
              </label>
            </div>
          </SectionCard>
          <div className="flex justify-end">
            <Button
              onClick={() => void handleGenerate()}
              disabled={
                generating ||
                detectingSubject ||
                subjectLoading ||
                (sourceMode !== "upload" && subjects.length === 0) ||
                (sourceMode === "document" && documentsLoading)
              }
            >
              {generating ? (
                <LoaderCircle className="animate-spin" />
              ) : (
                <Sparkles />
              )}
              {generating ? "Đang tạo bản xem trước…" : "Tạo bản xem trước"}
            </Button>
          </div>
        </div>
        <aside>
          <SectionCard className="bg-accent/40">
            <span className="grid size-11 place-items-center rounded-2xl bg-card text-primary shadow-sm">
              <Sparkles className="size-5" />
            </span>
            <h2 className="mt-4 font-semibold text-ink">Bạn sẽ xem lại trước khi lưu</h2>
            <p className="mt-2 text-sm leading-6 text-muted-foreground">
              AI chưa lưu bộ đề chính thức. Bạn có thể sửa câu hỏi, lựa chọn, đáp án,
              giải thích và xóa câu trước khi xác nhận.
            </p>
            <div className="mt-5 space-y-3 border-t border-primary/10 pt-4 text-sm text-ink">
              <p className="flex items-center gap-2">
                <Check className="size-4 text-success" /> Tự nhận diện & tạo môn học từ file
              </p>
              <p className="flex items-center gap-2">
                <Check className="size-4 text-success" /> Tự lưu file vào thư viện Tài liệu
              </p>
              <p className="flex items-center gap-2">
                <Check className="size-4 text-success" /> Mỗi câu có 4 lựa chọn A/B/C/D
              </p>
            </div>
          </SectionCard>
        </aside>
      </div>
    </PageLayout>
  );
}
