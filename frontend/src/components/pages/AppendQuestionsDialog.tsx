import { isAxiosError } from "axios";
import { useEffect, useMemo, useRef, useState, type ChangeEvent } from "react";
import {
  BookOpen,
  FileText,
  LoaderCircle,
  Sparkles,
  Upload,
} from "lucide-react";
import { AppendQuestionsPreview } from "@/components/pages/AppendQuestionsPreview";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import {
  DIFFICULTIES,
  ErrorAlert,
  formatGenerationError,
  isDifficulty,
  MAX_SOURCE_CHARS,
  OPTION_KEYS,
  QuestionCountField,
  selectClass,
  SINGLE_BATCH_THRESHOLD,
} from "@/components/pages/QuizGenerationComponents";
import {
  fetchDocumentContent,
  fetchSubjectDocuments,
  uploadSubjectDocument,
} from "@/lib/document-api";
import {
  formatDocumentUploadError,
  formatFileSize,
  validateDocumentFile,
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

type AppendSourceMode = "document" | "upload" | "text";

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
  const [sourceMode, setSourceMode] = useState<AppendSourceMode>("document");
  const [documents, setDocuments] = useState<StudyDocument[]>([]);
  const [documentsLoading, setDocumentsLoading] = useState(false);
  const [documentId, setDocumentId] = useState("");
  const [selectedFile, setSelectedFile] = useState<File | null>(null);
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

  const selectedDocument = useMemo(
    () => documents.find((item) => item.id === documentId) ?? null,
    [documents, documentId],
  );
  const textLength = Array.from(sourceText.trim()).length;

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
        if (items.length === 0) {
          setSourceMode("text");
        }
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
    const file = event.currentTarget.files?.[0] ?? null;
    event.currentTarget.value = "";
    setSelectedFile(file);
    if (!file) return;
    const fileError = validateDocumentFile(file);
    if (fileError) {
      setError(fileError);
      return;
    }
    if (file.name.toLowerCase().endsWith(".txt")) {
      file
        .text()
        .then((txt) => setDetectedHeadings(extractDocumentHeadings(txt)))
        .catch(() => {});
    }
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
      if (!selectedFile) {
        setError("Vui lòng chọn tệp PDF hoặc TXT.");
        return;
      }
      const fileError = validateDocumentFile(selectedFile);
      if (fileError) {
        setError(fileError);
        return;
      }
    }
    if (sourceMode === "text" && (textLength < 150 || textLength > MAX_SOURCE_CHARS)) {
      setError("Văn bản nguồn phải có từ 150 đến 60.000 ký tự sau khi chuẩn hóa.");
      return;
    }

    setGenerating(true);
    try {
      let rawText = "";
      if (sourceMode === "upload" && selectedFile) {
        const uploaded = await uploadSubjectDocument(quiz.subjectId, selectedFile);
        setDocuments((current) => [uploaded, ...current.filter((item) => item.id !== uploaded.id)]);
        setDocumentId(uploaded.id);
        if (uploaded.file_type === "PDF") {
          const result = await generateAdditionalQuestions(quiz.id, {
            documentId: uploaded.id,
            ...(focusTopic.trim() ? { focus: focusTopic.trim() } : {}),
            numberOfQuestions: targetCount,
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
        if (selectedDocument?.file_type === "PDF") {
          const result = await generateAdditionalQuestions(quiz.id, {
            documentId: selectedDocument.id,
            ...(focusTopic.trim() ? { focus: focusTopic.trim() } : {}),
            numberOfQuestions: targetCount,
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

      const result = await generateAdditionalQuestions(quiz.id, {
        sourceText: clamped.text,
        numberOfQuestions: targetCount,
        difficulty,
      });
      setPreview(result);
      setQuestions(result.questions);
      setGeneratedCount(result.questions.length);
      setCurrentPage(0);
    } catch (cause) {
      if (!isAxiosError(cause) && cause instanceof Error) {
        setError(cause.message);
      } else if (sourceMode === "upload") {
        setError(formatDocumentUploadError(cause) || formatGenerationError(cause));
      } else {
        setError(formatGenerationError(cause));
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
            {preview ? "Xem trước câu hỏi bổ sung" : "Sinh thêm câu hỏi bằng AI"}
          </DialogTitle>
          <DialogDescription>
            {preview
              ? "Kiểm tra, chỉnh sửa hoặc xóa bớt câu trước khi nối vào cuối bộ đề."
              : `Bộ đề hiện có ${quiz.questionCount} câu · còn có thể thêm tối đa ${remainingCapacity} câu (giới hạn ${MAX_QUIZ_TOTAL_QUESTIONS} câu/bộ đề). AI sẽ tự tránh lặp lại các câu đã có.`}
          </DialogDescription>
        </DialogHeader>

        {error && <ErrorAlert message={error} />}

        {!preview ? (
          <div className="space-y-4">
            <div className="grid gap-2 sm:grid-cols-3">
              {(
                [
                  { id: "document", label: "Tài liệu đã có", icon: BookOpen },
                  { id: "upload", label: "Tải file mới", icon: Upload },
                  { id: "text", label: "Dán văn bản", icon: FileText },
                ] as const
              ).map(({ id, label, icon: Icon }) => (
                <button
                  key={id}
                  type="button"
                  aria-pressed={sourceMode === id}
                  onClick={() => {
                    setError("");
                    setSourceMode(id);
                  }}
                  className={`flex items-center justify-center gap-2 rounded-xl border-2 px-3 py-2.5 text-sm font-medium transition ${
                    sourceMode === id
                      ? "border-primary bg-accent/40 text-primary"
                      : "border-border text-ink hover:border-primary/40"
                  }`}
                >
                  <Icon className="size-4" />
                  {label}
                </button>
              ))}
            </div>

            {sourceMode === "document" && (
              <div className="space-y-2">
                <label
                  htmlFor="append-source-document"
                  className="block text-sm font-medium text-ink"
                >
                  Tài liệu nguồn trong môn {quiz.subjectName}
                </label>
                <select
                  id="append-source-document"
                  className={selectClass}
                  value={documentId}
                  onChange={(event) => handleSelectDocument(event.target.value)}
                  disabled={documentsLoading || documents.length === 0}
                >
                  <option value="">
                    {documentsLoading
                      ? "Đang tải tài liệu…"
                      : documents.length === 0
                        ? "Môn học chưa có tài liệu"
                        : "Chọn tài liệu"}
                  </option>
                  {documents.map((doc) => (
                    <option key={doc.id} value={doc.id}>
                      {doc.title} ({doc.file_type})
                    </option>
                  ))}
                </select>
              </div>
            )}

            {sourceMode === "upload" && (
              <div className="space-y-2">
                <input
                  ref={fileInputRef}
                  type="file"
                  accept=".pdf,.txt,application/pdf,text/plain"
                  aria-label="Chọn tệp PDF hoặc TXT bổ sung"
                  className="sr-only"
                  onChange={handleFileChange}
                />
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  disabled={generating}
                  className="flex w-full flex-col items-center justify-center gap-1.5 rounded-2xl border-2 border-dashed border-border bg-muted/30 px-4 py-6 text-center transition hover:border-primary/50 hover:bg-accent/30"
                >
                  <Upload className="size-6 text-primary" />
                  {selectedFile ? (
                    <>
                      <span className="text-sm font-semibold text-ink">{selectedFile.name}</span>
                      <span className="text-xs text-muted-foreground">
                        {formatFileSize(selectedFile.size)} · Nhấn để đổi tệp
                      </span>
                    </>
                  ) : (
                    <>
                      <span className="text-sm font-medium text-ink">
                        Chọn file PDF hoặc TXT (tối đa 10 MB)
                      </span>
                      <span className="text-xs text-muted-foreground">
                        Tệp sẽ được lưu vào thư viện môn {quiz.subjectName}
                      </span>
                    </>
                  )}
                </button>
              </div>
            )}

            {sourceMode === "text" && (
              <div className="space-y-2">
                <label htmlFor="append-source-text" className="block text-sm font-medium text-ink">
                  Văn bản nguồn
                </label>
                <Textarea
                  id="append-source-text"
                  rows={6}
                  value={sourceText}
                  onChange={(event) => setSourceText(event.target.value)}
                  placeholder="Dán nội dung chương/bài muốn bổ sung câu hỏi…"
                />
                <div
                  className={`flex justify-between text-xs ${
                    textLength > MAX_SOURCE_CHARS ? "text-destructive" : "text-muted-foreground"
                  }`}
                >
                  <span>Yêu cầu từ 150 đến 60.000 ký tự.</span>
                  <span>{textLength.toLocaleString("vi-VN")} / 60.000</span>
                </div>
              </div>
            )}

            {sourceMode !== "text" && (
              <div className="space-y-2">
                <label htmlFor="append-focus-topic" className="block text-sm font-medium text-ink">
                  Chương / chủ đề ưu tiên{" "}
                  <span className="text-xs font-normal text-muted-foreground">
                    (tùy chọn — để trống để tổng hợp)
                  </span>
                </label>
                <Input
                  id="append-focus-topic"
                  value={focusTopic}
                  maxLength={240}
                  onChange={(event) => setFocusTopic(event.target.value)}
                  placeholder="Ví dụ: Chương 4, Chương 5"
                />
                {detectedHeadings.length > 0 && (
                  <div className="flex flex-wrap gap-1.5">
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

            <div className="grid gap-4 sm:grid-cols-[minmax(0,1.4fr)_minmax(0,1fr)]">
              <QuestionCountField
                value={numberOfQuestions}
                max={Math.max(1, maxAddable)}
                onChange={setNumberOfQuestions}
                disabled={generating || maxAddable <= 0}
              />
              <label className="space-y-2 text-sm font-medium text-ink">
                Độ khó
                <select
                  className={selectClass}
                  value={difficulty}
                  onChange={(event) => {
                    if (isDifficulty(event.target.value)) setDifficulty(event.target.value);
                  }}
                  disabled={generating}
                >
                  {DIFFICULTIES.map((item) => (
                    <option key={item.value} value={item.value}>
                      {item.label}
                    </option>
                  ))}
                </select>
              </label>
            </div>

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
                    ? "Đang sinh (2 đợt)…"
                    : "Đang tạo xem trước…"
                  : "Tạo câu hỏi xem trước"}
              </Button>
            </DialogFooter>
          </div>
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
