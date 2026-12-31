import { isAxiosError } from "axios";
import { useEffect, useMemo, useRef, useState, type ChangeEvent } from "react";
import { LoaderCircle, Sparkles } from "lucide-react";
import { AppendQuestionsFormFields, type AppendSourceMode } from "@/components/pages/AppendQuestionsFormFields";
import { AppendQuestionsPreview } from "@/components/pages/AppendQuestionsPreview";
import { QuizGenerationProgressPanel } from "@/components/pages/QuizGenerationProgressPanel";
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
  ErrorAlert,
  formatGenerationError,
  MAX_SOURCE_CHARS,
  OPTION_KEYS,
  SINGLE_BATCH_THRESHOLD,
} from "@/components/pages/QuizGenerationComponents";
import { useQuizGenerationProgress } from "@/hooks/useQuizGenerationProgress";
import {
  fetchDocumentContent,
  fetchSubjectDocuments,
  uploadSubjectDocument,
} from "@/lib/document-api";
import {
  formatDocumentUploadError,
  isImageFileType,
  validateDocumentBatch,
} from "@/lib/document-helpers";
import {
  confirmAppendQuestions,
  generateAdditionalQuestions,
} from "@/lib/quiz-generation-api";
import {
  MAX_QUESTION_COUNT,
  MAX_QUIZ_TOTAL_QUESTIONS,
} from "@/lib/study-preferences";
import {
  extractDocumentHeadings,
  extractFocusedSection,
} from "@/lib/text-focus";
import type { StudyDocument } from "@/types/document";
import type { QuizDetail } from "@/types/quiz";
import type {
  GeneratedQuestion,
  QuizDifficulty,
  QuizPreview,
} from "@/types/quiz-generation";

export function AppendQuestionsDialog({
  quiz,
  open,
  onOpenChange,
  onAppended,
}: {
  quiz: QuizDetail;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onAppended: (updatedQuiz: QuizDetail, addedCount: number) => void;
}) {
  const remainingCapacity = Math.max(0, MAX_QUIZ_TOTAL_QUESTIONS - quiz.questionCount);
  const maxAddable = Math.min(MAX_QUESTION_COUNT, remainingCapacity);
  const defaultCount = Math.min(10, Math.max(1, maxAddable));

  const fileInputRef = useRef<HTMLInputElement>(null);
  const abortControllerRef = useRef<AbortController | null>(null);
  const [sourceMode, setSourceMode] = useState<AppendSourceMode>("document");
  const [documents, setDocuments] = useState<StudyDocument[]>([]);
  const [documentsLoading, setDocumentsLoading] = useState(false);
  const [documentId, setDocumentId] = useState("");
  const [selectedFiles, setSelectedFiles] = useState<File[]>([]);
  const [sourceText, setSourceText] = useState("");
  const [focusTopic, setFocusTopic] = useState("");
  const [detectedHeadings, setDetectedHeadings] = useState<string[]>([]);
  const [numberOfQuestions, setNumberOfQuestions] = useState<number>(defaultCount);
  const [difficulty, setDifficulty] = useState<QuizDifficulty>(quiz.difficulty);
  const [generating, setGenerating] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [trimmedNotice, setTrimmedNotice] = useState("");
  const [preview, setPreview] = useState<QuizPreview | null>(null);
  const [questions, setQuestions] = useState<GeneratedQuestion[]>([]);
  const [generatedCount, setGeneratedCount] = useState(0);
  const [currentPage, setCurrentPage] = useState(0);

  const {
    progress: generationProgress,
    elapsedSeconds,
    start: startProgress,
    pushClientStep,
    handleEvent: handleProgressEvent,
    reset: resetProgress,
  } = useQuizGenerationProgress();

  const selectedDocument = useMemo(
    () => documents.find((item) => item.id === documentId) ?? null,
    [documents, documentId],
  );
  const textLength = Array.from(sourceText.trim()).length;

  useEffect(() => {
    return () => {
      abortControllerRef.current?.abort();
    };
  }, []);

  useEffect(() => {
    if (!open) return;
    setError("");
    setTrimmedNotice("");
    setPreview(null);
    setQuestions([]);
    setGeneratedCount(0);
    setCurrentPage(0);
    setDifficulty(quiz.difficulty);
    setNumberOfQuestions((current) => {
      if (maxAddable <= 0) return 1;
      return Math.min(maxAddable, Math.max(1, current || defaultCount));
    });

    let active = true;
    setDocumentsLoading(true);
    fetchSubjectDocuments(quiz.subjectId)
      .then((items) => {
        if (!active) return;
        setDocuments(items);
        setDocumentId((current) =>
          current && items.some((item) => item.id === current) ? current : (items[0]?.id ?? ""),
        );
        if (items.length === 0) setSourceMode("text");
      })
      .catch(() => {
        if (active) setDocuments([]);
      })
      .finally(() => {
        if (active) setDocumentsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [open, quiz.subjectId, quiz.difficulty, maxAddable, defaultCount]);

  function handleSelectDocument(nextId: string) {
    setDocumentId(nextId);
    setDetectedHeadings([]);
    if (!nextId) return;
    const picked = documents.find((item) => item.id === nextId);
    if (picked && picked.file_type === "TXT") {
      fetchDocumentContent(nextId)
        .then((text) => setDetectedHeadings(extractDocumentHeadings(text)))
        .catch(() => {});
    }
  }

  function handleFileChange(event: ChangeEvent<HTMLInputElement>) {
    setError("");
    setDetectedHeadings([]);
    const picked = Array.from(event.currentTarget.files ?? []);
    event.currentTarget.value = "";
    if (picked.length === 0) return;
    const batchError = validateDocumentBatch(picked);
    if (batchError) {
      setError(batchError);
      return;
    }
    setSelectedFiles(picked);
    if (picked.length === 1 && picked[0]!.name.toLowerCase().endsWith(".txt")) {
      picked[0]!
        .text()
        .then((txt) => setDetectedHeadings(extractDocumentHeadings(txt)))
        .catch(() => {});
    }
  }

  function applyPreview(result: QuizPreview) {
    setPreview(result);
    setQuestions(result.questions);
    setGeneratedCount(result.questions.length);
    setCurrentPage(0);
  }

  async function handleGenerate() {
    setError("");
    setTrimmedNotice("");
    if (maxAddable <= 0) {
      setError(`Bộ đề đã đạt giới hạn tối đa ${MAX_QUIZ_TOTAL_QUESTIONS} câu hỏi.`);
      return;
    }
    const targetCount = Math.min(maxAddable, Math.max(1, numberOfQuestions));
    if (sourceMode === "document" && !documentId) {
      setError("Vui lòng chọn tài liệu nguồn.");
      return;
    }
    if (sourceMode === "upload") {
      if (selectedFiles.length === 0) {
        setError("Vui lòng chọn ít nhất một tệp PDF, TXT hoặc ảnh.");
        return;
      }
      const batchError = validateDocumentBatch(selectedFiles);
      if (batchError) {
        setError(batchError);
        return;
      }
    }
    if (sourceMode === "text" && (textLength < 150 || textLength > MAX_SOURCE_CHARS)) {
      setError("Văn bản nguồn phải có từ 150 đến 60.000 ký tự sau khi chuẩn hóa.");
      return;
    }

    const sourceSummary =
      sourceMode === "upload"
        ? selectedFiles.length === 1
          ? selectedFiles[0]!.name
          : `${selectedFiles.length} tệp mới`
        : sourceMode === "document" && selectedDocument
          ? selectedDocument.title
          : `Văn bản (${textLength.toLocaleString("vi-VN")} ký tự)`;

    abortControllerRef.current?.abort();
    const controller = new AbortController();
    abortControllerRef.current = controller;
    startProgress({
      title: `Bổ sung vào: ${quiz.title}`,
      difficulty,
      targetQuestions: targetCount,
      sourceSummary,
      initialMessage:
        sourceMode === "upload"
          ? "Đang chuẩn bị tải tệp bổ sung lên máy chủ…"
          : "Đang kết nối máy chủ AI để sinh câu hỏi bổ sung…",
    });

    setGenerating(true);
    try {
      let rawText = "";
      if (sourceMode === "upload" && selectedFiles.length > 0) {
        const uploadedDocs: StudyDocument[] = [];
        for (let i = 0; i < selectedFiles.length; i++) {
          const file = selectedFiles[i]!;
          pushClientStep(
            "UPLOADING_FILES",
            `Đang tải tệp ${i + 1}/${selectedFiles.length}: “${file.name}”…`,
            Math.min(10, 3 + Math.round(((i + 0.5) / selectedFiles.length) * 6)),
          );
          uploadedDocs.push(await uploadSubjectDocument(quiz.subjectId, file));
        }
        setDocuments((current) => [
          ...uploadedDocs,
          ...current.filter((item) => !uploadedDocs.some((u) => u.id === item.id)),
        ]);
        setDocumentId(uploadedDocs[0]!.id);
        applyPreview(
          await generateAdditionalQuestions(
            quiz.id,
            {
              documentIds: uploadedDocs.map((doc) => doc.id),
              ...(focusTopic.trim() ? { focus: focusTopic.trim() } : {}),
              numberOfQuestions: targetCount,
              difficulty,
            },
            { onEvent: handleProgressEvent, signal: controller.signal },
          ),
        );
        return;
      } else if (sourceMode === "document") {
        if (
          selectedDocument &&
          (selectedDocument.file_type === "PDF" || isImageFileType(selectedDocument.file_type))
        ) {
          applyPreview(
            await generateAdditionalQuestions(
              quiz.id,
              {
                documentId: selectedDocument.id,
                ...(focusTopic.trim() ? { focus: focusTopic.trim() } : {}),
                numberOfQuestions: targetCount,
                difficulty,
              },
              { onEvent: handleProgressEvent, signal: controller.signal },
            ),
          );
          return;
        }
        pushClientStep("PREPARING", "Đang đọc nội dung tài liệu văn bản…", 4);
        rawText = await fetchDocumentContent(documentId);
      } else {
        rawText = sourceText;
      }

      const clamped = extractFocusedSection(rawText, focusTopic, MAX_SOURCE_CHARS);
      if (!clamped.matchedFocus) {
        setError(
          `Không tìm thấy chương hoặc từ khóa “${focusTopic.trim()}” trong tài liệu. Hãy thử từ khóa khác hoặc để trống.`,
        );
        return;
      }
      if (clamped.originalLength < 150) {
        setError(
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

      applyPreview(
        await generateAdditionalQuestions(
          quiz.id,
          { sourceText: clamped.text, numberOfQuestions: targetCount, difficulty },
          { onEvent: handleProgressEvent, signal: controller.signal },
        ),
      );
    } catch (cause) {
      if (cause instanceof Error && cause.name === "AbortError") {
        setError("");
        return;
      }
      if (!isAxiosError(cause) && cause instanceof Error) setError(cause.message);
      else if (sourceMode === "upload")
        setError(formatDocumentUploadError(cause) || formatGenerationError(cause));
      else setError(formatGenerationError(cause));
    } finally {
      abortControllerRef.current = null;
      setGenerating(false);
      resetProgress();
    }
  }

  function updateQuestion(index: number, patch: Partial<GeneratedQuestion>) {
    setQuestions((current) =>
      current.map((q, i) => (i === index ? { ...q, ...patch } : q)),
    );
  }

  function updateOption(index: number, key: (typeof OPTION_KEYS)[number], value: string) {
    const question = questions[index];
    if (!question) return;
    updateQuestion(index, { options: { ...question.options, [key]: value } });
  }

  async function handleConfirmAppend() {
    if (!preview || questions.length === 0) return;
    setError("");
    setSaving(true);
    try {
      const updated = await confirmAppendQuestions(quiz.id, {
        previewId: preview.previewId,
        questions,
      });
      onAppended(updated, questions.length);
    } catch (cause) {
      setError(formatGenerationError(cause));
    } finally {
      setSaving(false);
    }
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(nextOpen) => {
        if (!generating && !saving) onOpenChange(nextOpen);
      }}
    >
      <DialogContent className="max-h-[92vh] overflow-y-auto sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <Sparkles className="size-5 text-primary" />
            {generating
              ? "Đang sinh thêm câu hỏi bằng AI"
              : preview
                ? "Xem trước câu hỏi bổ sung"
                : "Sinh thêm câu hỏi bằng AI"}
          </DialogTitle>
          <DialogDescription>
            {generating
              ? "Theo dõi trực tiếp quá trình AI đọc tài liệu, sinh câu hỏi và kiểm định đáp án."
              : preview
                ? "Kiểm tra, chỉnh sửa hoặc xóa bớt câu trước khi nối vào cuối bộ đề."
                : `Bộ đề hiện có ${quiz.questionCount} câu · còn có thể thêm tối đa ${remainingCapacity} câu (giới hạn ${MAX_QUIZ_TOTAL_QUESTIONS} câu/bộ đề). AI sẽ tự tránh lặp lại các câu đã có.`}
          </DialogDescription>
        </DialogHeader>

        {error && <ErrorAlert message={error} />}

        {generating && generationProgress ? (
          <QuizGenerationProgressPanel
            compact
            progress={generationProgress}
            elapsedSeconds={elapsedSeconds}
            onCancel={() => abortControllerRef.current?.abort()}
          />
        ) : !preview ? (
          <>
            <AppendQuestionsFormFields
              subjectName={quiz.subjectName}
              sourceMode={sourceMode}
              onSourceModeChange={setSourceMode}
              documents={documents}
              documentsLoading={documentsLoading}
              documentId={documentId}
              onSelectDocument={handleSelectDocument}
              fileInputRef={fileInputRef}
              selectedFiles={selectedFiles}
              onSelectedFilesChange={setSelectedFiles}
              onFileChange={handleFileChange}
              sourceText={sourceText}
              onSourceTextChange={setSourceText}
              textLength={textLength}
              focusTopic={focusTopic}
              onFocusTopicChange={setFocusTopic}
              detectedHeadings={detectedHeadings}
              numberOfQuestions={numberOfQuestions}
              onNumberOfQuestionsChange={setNumberOfQuestions}
              maxAddable={maxAddable}
              difficulty={difficulty}
              onDifficultyChange={setDifficulty}
              generating={generating}
              onError={setError}
            />
            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                onClick={() => onOpenChange(false)}
                disabled={generating}
              >
                Hủy
              </Button>
              <Button
                type="button"
                onClick={() => void handleGenerate()}
                disabled={generating || maxAddable <= 0}
              >
                {generating ? <LoaderCircle className="animate-spin" /> : <Sparkles />}
                {generating
                  ? numberOfQuestions > SINGLE_BATCH_THRESHOLD
                    ? "Đang sinh nhiều đợt…"
                    : "Đang tạo xem trước…"
                  : "Tạo câu hỏi xem trước"}
              </Button>
            </DialogFooter>
          </>
        ) : (
          <AppendQuestionsPreview
            questions={questions}
            generatedCount={generatedCount}
            requestedCount={numberOfQuestions}
            currentPage={currentPage}
            onCurrentPageChange={setCurrentPage}
            trimmedNotice={trimmedNotice}
            saving={saving}
            onUpdateQuestion={updateQuestion}
            onUpdateOption={updateOption}
            onDeleteQuestion={(index) => {
              setQuestions((current) => {
                const next = current.filter((_, i) => i !== index);
                setCurrentPage((page) => Math.min(page, Math.max(0, next.length - 1)));
                return next;
              });
            }}
            onBack={() => {
              setPreview(null);
              setQuestions([]);
              setGeneratedCount(0);
              setError("");
            }}
            onConfirm={() => void handleConfirmAppend()}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}
