import { isAxiosError } from "axios";
import { useEffect, useMemo, useRef, useState, type ChangeEvent, type DragEvent } from "react";
import { PageLayout } from "@/components/layout/PageLayout";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import {
  ErrorAlert,
  formatGenerationError,
  OPTION_KEYS,
  QuizSourceForm,
  type QuizSourceMode,
} from "@/components/pages/QuizGenerationComponents";
import { QuizPreviewSection } from "@/components/pages/QuizPreviewSection";
import {
  fetchDocumentContent,
  fetchSubjectDocuments,
  uploadSubjectDocument,
} from "@/lib/document-api";
import {
  formatDocumentUploadError,
  validateDocumentFile,
} from "@/lib/document-helpers";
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
  QuizPreview,
  SavedQuiz,
  QuizDifficulty,
} from "@/types/quiz-generation";

const MAX_AI_CHARS = 60_000;

function stripFileExtension(name: string): string {
  return name.replace(/\.(pdf|txt)$/i, "").trim();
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
  const [sourceMode, setSourceMode] = useState<QuizSourceMode>(
    initialDocumentId ? "document" : initialSubjectId ? "document" : "upload",
  );
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [draggingFile, setDraggingFile] = useState(false);
  const [detectingSubject, setDetectingSubject] = useState(false);
  const [detectedSubject, setDetectedSubject] = useState<SubjectDetectionResult | null>(null);
  const [creatingSuggestedSubject, setCreatingSuggestedSubject] = useState(false);
  const [documentId, setDocumentId] = useState(initialDocumentId ?? "");
  const [sourceText, setSourceText] = useState("");
  const [focusTopic, setFocusTopic] = useState("");
  const [detectedHeadings, setDetectedHeadings] = useState<string[]>([]);
  const [title, setTitle] = useState("");
  const [numberOfQuestions, setNumberOfQuestions] = useState<number>(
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
    setDetectedSubject(null);
    setDetectedHeadings([]);
    if (!file) return;
    if (!title.trim()) {
      setTitle(stripFileExtension(file.name).slice(0, 200));
    }
    const fileError = validateDocumentFile(file);
    if (fileError) {
      setPageError(fileError);
      return;
    }
    if (file.name.toLowerCase().endsWith(".txt")) {
      file.text().then((txt) => setDetectedHeadings(extractDocumentHeadings(txt))).catch(() => {});
    }
    setDetectingSubject(true);
    try {
      const { detection } = await detectSubjectFromFile(file, subjects);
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
      setPageError("Vui lòng chọn tệp PDF hoặc TXT từ máy.");
      return;
    }
    if (sourceMode === "upload" && selectedFile) {
      const fileError = validateDocumentFile(selectedFile);
      if (fileError) {
        setPageError(fileError);
        return;
      }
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
        setPageError("Văn bản nguồn phải có từ 150 đến 60.000 ký tự sau khi chuẩn hóa.");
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

        const uploaded = await uploadSubjectDocument(targetSubjectId, selectedFile);
        setDocuments((current) => [uploaded, ...current.filter((item) => item.id !== uploaded.id)]);
        setDocumentId(uploaded.id);
        const isPdfUpload = uploaded.file_type === "PDF";
        if (isPdfUpload) {
          const result = await generateQuizPreview({
            subjectId: targetSubjectId,
            documentId: uploaded.id,
            ...(focusTopic.trim() ? { focus: focusTopic.trim() } : {}),
            numberOfQuestions,
            difficulty,
          });
          setPreview(result);
          setQuestions(result.questions);
          setGeneratedCount(result.questions.length);
          setCurrentPage(0);
          return;
        }
        rawText = await fetchDocumentContent(uploaded.id);
      } else if (sourceMode === "document") {
        const selectedDoc = documents.find((item) => item.id === documentId);
        if (selectedDoc?.file_type === "PDF") {
          const result = await generateQuizPreview({
            subjectId: targetSubjectId,
            documentId: selectedDoc.id,
            ...(focusTopic.trim() ? { focus: focusTopic.trim() } : {}),
            numberOfQuestions,
            difficulty,
          });
          setPreview(result);
          setQuestions(result.questions);
          setGeneratedCount(result.questions.length);
          setCurrentPage(0);
          return;
        }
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
            ? `Đã lọc phần tài liệu theo “${focusTopic.trim()}” (tối đa 60.000 ký tự trên tổng ${clamped.originalLength.toLocaleString("vi-VN")} ký tự).`
            : `Tài liệu dài ${clamped.originalLength.toLocaleString("vi-VN")} ký tự; AI đã trích 60.000 ký tự cân đối các chương để tạo câu hỏi.`,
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
      if (!isAxiosError(cause) && cause instanceof Error) {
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

  function handleSelectDocument(nextId: string) {
    setDocumentId(nextId);
    setDetectedHeadings([]);
    const picked = documents.find((item) => item.id === nextId);
    if (picked && !title.trim()) {
      setTitle(`Ôn tập: ${picked.title}`.slice(0, 200));
    }
    if (nextId) {
      fetchDocumentContent(nextId)
        .then((text) => setDetectedHeadings(extractDocumentHeadings(text)))
        .catch(() => {});
    }
  }

  if (savedQuiz) {
    return (
      <QuizPreviewSection savedQuiz={savedQuiz} onStartAnother={startAnotherQuiz} />
    );
  }

  if (preview) {
    return (
      <QuizPreviewSection
        preview={preview}
        questions={questions}
        generatedCount={generatedCount}
        numberOfQuestions={numberOfQuestions}
        title={title}
        onTitleChange={setTitle}
        difficulty={difficulty}
        onDifficultyChange={setDifficulty}
        currentPage={currentPage}
        onCurrentPageChange={setCurrentPage}
        trimmedNotice={trimmedNotice}
        pageError={pageError}
        saving={saving}
        onSave={handleSave}
        onCancel={cancelPreview}
        onQuestionChange={updateQuestion}
        onOptionChange={updateOption}
        onDeleteQuestion={(index) => {
          setQuestions((current) => {
            const next = current.filter((_, questionIndex) => questionIndex !== index);
            setCurrentPage((page) => Math.min(page, Math.max(0, next.length - 1)));
            return next;
          });
        }}
      />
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
          <AlertTitle>Chưa có môn học</AlertTitle>
          <AlertDescription>
            Hãy chuyển sang tab “Tải file tạo nhanh” để AI tự tạo môn học, hoặc tạo môn học trước.
          </AlertDescription>
        </Alert>
      )}
      <QuizSourceForm
        sourceMode={sourceMode}
        onSourceModeChange={setSourceMode}
        subjects={subjects}
        subjectId={subjectId}
        setSubjectId={setSubjectId}
        subjectLoading={subjectLoading}
        documents={documents}
        documentsLoading={documentsLoading}
        documentId={documentId}
        selectedDocument={selectedDocument}
        onSelectDocument={handleSelectDocument}
        selectedFile={selectedFile}
        fileInputRef={fileInputRef}
        draggingFile={draggingFile}
        setDraggingFile={setDraggingFile}
        onFileSelected={onFileSelected}
        onFileDrop={onFileDrop}
        generating={generating}
        detectingSubject={detectingSubject}
        detectedSubject={detectedSubject}
        creatingSuggestedSubject={creatingSuggestedSubject}
        onCreateSuggestedSubject={handleCreateSuggestedSubject}
        sourceText={sourceText}
        setSourceText={setSourceText}
        textLength={textLength}
        focusTopic={focusTopic}
        setFocusTopic={setFocusTopic}
        detectedHeadings={detectedHeadings}
        title={title}
        setTitle={setTitle}
        numberOfQuestions={numberOfQuestions}
        setNumberOfQuestions={setNumberOfQuestions}
        difficulty={difficulty}
        setDifficulty={setDifficulty}
        onGenerate={() => void handleGenerate()}
      />
    </PageLayout>
  );
}
