import { useEffect, useMemo, useState } from "react";
import {
  ArrowLeft,
  BookOpen,
  Check,
  FileText,
  LoaderCircle,
  Sparkles,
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
  selectClass,
  SourceCard,
  StepHeading,
  difficultyLabel,
} from "@/components/pages/QuizGenerationComponents";
import { fetchDocumentContent, fetchSubjectDocuments } from "@/lib/document-api";
import { extractApiError } from "@/lib/api-client";
import { confirmQuizPreview, generateQuizPreview } from "@/lib/quiz-generation-api";
import { fetchSubjects } from "@/lib/subject-api";
import type { StudyDocument } from "@/types/document";
import type { Subject } from "@/types/subject";
import type {
  GeneratedQuestion,
  QuizDifficulty,
  QuizPreview,
  SavedQuiz,
} from "@/types/quiz-generation";

type SourceMode = "text" | "document";
export function QuizGeneratorPage() {
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [documents, setDocuments] = useState<StudyDocument[]>([]);
  const [subjectId, setSubjectId] = useState("");
  const [subjectLoading, setSubjectLoading] = useState(true);
  const [documentsLoading, setDocumentsLoading] = useState(false);
  const [sourceMode, setSourceMode] = useState<SourceMode>("text");
  const [documentId, setDocumentId] = useState("");
  const [sourceText, setSourceText] = useState("");
  const [title, setTitle] = useState("");
  const [numberOfQuestions, setNumberOfQuestions] = useState<5 | 10 | 15>(5);
  const [difficulty, setDifficulty] = useState<QuizDifficulty>("MEDIUM");
  const [generating, setGenerating] = useState(false);
  const [saving, setSaving] = useState(false);
  const [pageError, setPageError] = useState("");
  const [preview, setPreview] = useState<QuizPreview | null>(null);
  const [questions, setQuestions] = useState<GeneratedQuestion[]>([]);
  const [generatedCount, setGeneratedCount] = useState(0);
  const [savedQuiz, setSavedQuiz] = useState<SavedQuiz | null>(null);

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
        setSubjectId((current) => current || items[0]?.id || "");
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
  }, []);

  useEffect(() => {
    if (!subjectId) {
      setDocuments([]);
      setDocumentId("");
      return;
    }
    let active = true;
    setDocumentsLoading(true);
    setDocumentId("");
    fetchSubjectDocuments(subjectId)
      .then((items) => {
        if (active) setDocuments(items);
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
  }, [subjectId]);

  async function handleGenerate() {
    setPageError("");
    if (!subjectId) {
      setPageError("Vui lòng chọn môn học.");
      return;
    }
    if (!title.trim()) {
      setPageError("Vui lòng nhập tiêu đề bộ đề.");
      return;
    }
    if (sourceMode === "text" && (textLength < 150 || textLength > 15_000)) {
      setPageError("Văn bản nguồn phải có từ 150 đến 15.000 ký tự sau khi chuẩn hóa.");
      return;
    }
    if (sourceMode === "document" && !documentId) {
      setPageError("Vui lòng chọn tài liệu nguồn.");
      return;
    }

    setGenerating(true);
    try {
      const text =
        sourceMode === "document"
          ? (await fetchDocumentContent(documentId)).trim()
          : sourceText.trim();
      const actualLength = Array.from(text).length;
      if (actualLength < 150 || actualLength > 15_000) {
        setPageError(
          "Nguồn có " +
            actualLength.toLocaleString("vi-VN") +
            " ký tự. Nội dung cần từ 150 đến 15.000 ký tự.",
        );
        return;
      }
      const result = await generateQuizPreview({
        subjectId,
        sourceText: text,
        numberOfQuestions,
        difficulty,
      });
      setPreview(result);
      setQuestions(result.questions);
      setGeneratedCount(result.questions.length);
    } catch (cause) {
      setPageError(formatGenerationError(cause));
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
  }

  function startAnotherQuiz() {
    setSavedQuiz(null);
    setTitle("");
    setSourceText("");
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
          <div className="space-y-4">
            {questions.map((question, index) => (
              <QuestionEditor
                key={preview.previewId + "-" + index}
                question={question}
                index={index}
                onChange={(patch) => updateQuestion(index, patch)}
                onOptionChange={(key, value) => updateOption(index, key, value)}
                onDelete={() =>
                  setQuestions((current) =>
                    current.filter((_, itemIndex) => itemIndex !== index),
                  )
                }
              />
            ))}
          </div>
        )}
        <div className="flex flex-wrap justify-end gap-3">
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
      </PageLayout>
    );
  }

  return (
    <PageLayout
      title="Tạo bộ đề bằng AI"
      description="Chọn môn học, nguồn tài liệu và cấu hình bộ câu hỏi."
    >
      {pageError && <ErrorAlert message={pageError} />}
      {subjects.length === 0 && !subjectLoading && (
        <Alert>
          <BookOpen className="size-4" />
          <AlertTitle>Chưa có môn học</AlertTitle>
          <AlertDescription>
            Hãy tạo môn học trước khi bắt đầu sinh đề.
          </AlertDescription>
        </Alert>
      )}
      <div className="grid gap-5 xl:grid-cols-[minmax(0,1.4fr)_minmax(280px,.8fr)]">
        <div className="space-y-5">
          <SectionCard>
            <StepHeading
              step="1"
              title="Chọn môn học và nguồn"
              detail="Dán văn bản hoặc dùng nội dung đã trích xuất từ tài liệu PDF/TXT."
            />
            <label className="mb-5 block space-y-2 text-sm font-medium text-ink">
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
            <div className="grid gap-3 sm:grid-cols-2">
              <SourceCard
                active={sourceMode === "text"}
                icon={<FileText />}
                title="Dán văn bản"
                description="Dán nội dung học tập vào khung nhập."
                onClick={() => setSourceMode("text")}
              />
              <SourceCard
                active={sourceMode === "document"}
                icon={<BookOpen />}
                title="Tài liệu đã tải"
                description="Dùng nội dung PDF/TXT trong môn học."
                onClick={() => setSourceMode("document")}
              />
            </div>
            {sourceMode === "text" ? (
              <div className="mt-4">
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
                    (textLength > 15_000
                      ? "text-destructive"
                      : "text-muted-foreground")
                  }
                >
                  <span>Yêu cầu từ 150 đến 15.000 ký tự.</span>
                  <span>{textLength.toLocaleString("vi-VN")} / 15.000</span>
                </div>
              </div>
            ) : (
              <div className="mt-4">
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
                  onChange={(event) => setDocumentId(event.target.value)}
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
                    Môn học này chưa có tài liệu. Tải PDF/TXT ở{" "}
                    <Link className="font-medium text-primary underline" to="/subjects">
                      trang môn học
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
          </SectionCard>
          <SectionCard>
            <StepHeading
              step="2"
              title="Cấu hình bộ đề"
              detail="Chọn tiêu đề, số câu và độ khó mong muốn."
            />
            <label className="mb-4 block space-y-2 text-sm font-medium text-ink">
              Tiêu đề bộ đề
              <Input
                value={title}
                maxLength={200}
                onChange={(event) => setTitle(event.target.value)}
                placeholder="Ví dụ: Ôn tập chương 1"
              />
            </label>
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
                subjectLoading ||
                subjects.length === 0 ||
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
              AI chưa tạo bộ đề chính thức. Bạn có thể sửa câu hỏi, lựa chọn, đáp án,
              giải thích và xóa câu trước khi xác nhận.
            </p>
            <div className="mt-5 space-y-3 border-t border-primary/10 pt-4 text-sm text-ink">
              <p className="flex items-center gap-2">
                <Check className="size-4 text-success" /> Mỗi câu có 4 lựa chọn A/B/C/D
              </p>
              <p className="flex items-center gap-2">
                <Check className="size-4 text-success" /> Nguồn từ 150–15.000 ký tự
              </p>
              <p className="flex items-center gap-2">
                <Check className="size-4 text-success" /> Hủy preview không lưu bộ đề
              </p>
            </div>
          </SectionCard>
        </aside>
      </div>
    </PageLayout>
  );
}
