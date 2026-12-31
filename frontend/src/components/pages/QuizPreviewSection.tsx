import {
  ArrowLeft,
  Check,
  ChevronLeft,
  ChevronRight,
  LoaderCircle,
  Pencil,
  Trash2,
} from "lucide-react";
import { Link } from "@tanstack/react-router";
import { useState, type Dispatch, type SetStateAction } from "react";
import { PageLayout, SectionCard } from "@/components/layout/PageLayout";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { MathFigure } from "@/components/ui/MathFigure";
import { hasMathMarkup, MathText } from "@/components/ui/MathText";
import { Textarea } from "@/components/ui/textarea";
import {
  DIFFICULTIES,
  ErrorAlert,
  isDifficulty,
  OPTION_KEYS,
  selectClass,
  difficultyLabel,
} from "@/components/pages/QuizGenerationComponents";
import type {
  GeneratedQuestion,
  QuizDifficulty,
  QuizPreview,
  SavedQuiz,
} from "@/types/quiz-generation";

type PreviewProps = {
  preview: QuizPreview;
  questions: GeneratedQuestion[];
  generatedCount: number;
  numberOfQuestions: number;
  title: string;
  onTitleChange: (value: string) => void;
  difficulty: QuizDifficulty;
  onDifficultyChange: Dispatch<SetStateAction<QuizDifficulty>>;
  currentPage: number;
  onCurrentPageChange: Dispatch<SetStateAction<number>>;
  trimmedNotice: string;
  pageError: string;
  saving: boolean;
  onSave: () => void;
  onCancel: () => void;
  onQuestionChange: (index: number, patch: Partial<GeneratedQuestion>) => void;
  onOptionChange: (
    index: number,
    key: (typeof OPTION_KEYS)[number],
    value: string,
  ) => void;
  onDeleteQuestion: (index: number) => void;
};

type SavedProps = {
  savedQuiz: SavedQuiz;
  onStartAnother: () => void;
};

function QuestionEditor({
  question,
  index,
  onChange,
  onOptionChange,
  onDelete,
}: {
  question: GeneratedQuestion;
  index: number;
  onChange: (patch: Partial<GeneratedQuestion>) => void;
  onOptionChange: (key: (typeof OPTION_KEYS)[number], value: string) => void;
  onDelete: () => void;
}) {
  const [editing, setEditing] = useState(false);

  return (
    <section className="min-w-0 rounded-3xl bg-card p-5 shadow-sm">
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <h2 className="font-semibold text-ink">Câu {index + 1}</h2>
          <span className="rounded-full bg-muted px-2.5 py-0.5 text-[11px] font-medium text-muted-foreground">
            {editing ? "Đang chỉnh sửa" : "Xem trước đã biên dịch"}
          </span>
        </div>
        <div className="flex items-center gap-1.5">
          <Button
            type="button"
            variant={editing ? "default" : "outline"}
            size="sm"
            onClick={() => setEditing((current) => !current)}
          >
            {editing ? <Check className="size-4" /> : <Pencil className="size-4" />}
            {editing ? "Xong" : "Chỉnh sửa"}
          </Button>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            onClick={onDelete}
            aria-label={"Xóa câu " + (index + 1)}
          >
            <Trash2 className="text-destructive" /> Xóa câu
          </Button>
        </div>
      </div>

      {!editing ? (
        <div className="space-y-4">
          <div className="rounded-2xl bg-muted/20 p-4">
            <MathText
              text={question.question_text}
              className="whitespace-pre-wrap text-base font-medium leading-7 text-ink"
            />
            <MathFigure figure={question.figure ?? null} />
          </div>

          <fieldset className="grid gap-3 sm:grid-cols-2">
            <legend className="mb-2 text-xs font-medium text-muted-foreground">
              Nhấp vào phương án để chọn đáp án đúng
            </legend>
            {OPTION_KEYS.map((key) => {
              const isCorrect = question.correct_answer === key;
              return (
                <button
                  key={key}
                  type="button"
                  aria-label={"Chọn " + key + " là đáp án đúng"}
                  aria-pressed={isCorrect}
                  onClick={() => onChange({ correct_answer: key })}
                  className={
                    "flex cursor-pointer items-start gap-3 rounded-xl border p-3.5 text-left transition " +
                    (isCorrect
                      ? "border-success bg-success-soft/60 text-success"
                      : "border-border bg-card text-ink hover:border-primary/40 hover:bg-muted/30")
                  }
                >
                  <span
                    className={
                      "grid size-6 shrink-0 place-items-center rounded-md text-xs font-semibold " +
                      (isCorrect ? "bg-success text-primary-foreground" : "bg-muted text-ink")
                    }
                  >
                    {key}
                  </span>
                  <span className="min-w-0 flex-1 text-sm leading-6">
                    <MathText text={question.options[key] ?? ""} />
                  </span>
                  {isCorrect && (
                    <span className="shrink-0 rounded-full bg-card px-2 py-0.5 text-[11px] font-semibold text-success shadow-xs">
                      Đáp án đúng
                    </span>
                  )}
                </button>
              );
            })}
          </fieldset>

          <div className="grid gap-4 rounded-2xl border bg-muted/15 p-4 md:grid-cols-2">
            <div>
              <p className="mb-1 text-xs font-medium text-muted-foreground">Giải thích</p>
              <MathText
                text={question.explanation || "Chưa có giải thích"}
                className="whitespace-pre-wrap text-sm leading-6 text-ink"
              />
            </div>
            <div>
              <p className="mb-1 text-xs font-medium text-muted-foreground">Tham chiếu nguồn</p>
              <MathText
                text={question.source_reference || "Chưa có tham chiếu nguồn"}
                className="text-sm leading-6 text-ink"
              />
            </div>
          </div>
        </div>
      ) : (
        <div className="space-y-4">
          <label className="block space-y-2 text-sm font-medium text-ink">
            Nội dung câu hỏi
            <Textarea
              rows={3}
              value={question.question_text}
              onChange={(event) => onChange({ question_text: event.target.value })}
            />
          </label>
          {(question.figure || hasMathMarkup(question.question_text)) && (
            <div className="rounded-2xl border border-dashed bg-muted/20 p-3 text-sm text-ink">
              <p className="mb-1 text-[11px] font-medium uppercase tracking-wide text-muted-foreground">
                Xem trước hiển thị Toán học
              </p>
              <MathText text={question.question_text} className="whitespace-pre-wrap leading-6" />
              <MathFigure figure={question.figure ?? null} />
            </div>
          )}

          <fieldset className="grid gap-3 sm:grid-cols-2">
            <legend className="mb-2 text-sm font-medium text-ink">
              Bốn lựa chọn · chọn đáp án đúng
            </legend>
            {OPTION_KEYS.map((key) => {
              const optionValue = question.options[key] ?? "";
              return (
                <div
                  key={key}
                  className={
                    "space-y-2 rounded-xl border p-3 " +
                    (question.correct_answer === key
                      ? "border-success bg-success-soft/50"
                      : "border-border")
                  }
                >
                  <label className="flex items-start gap-3">
                    <input
                      type="radio"
                      name={"correct-" + index}
                      checked={question.correct_answer === key}
                      onChange={() => onChange({ correct_answer: key })}
                      aria-label={"Đặt " + key + " là đáp án đúng"}
                      className="mt-2.5 accent-[var(--primary)]"
                    />
                    <span className="mt-1.5 grid size-6 shrink-0 place-items-center rounded-md bg-muted text-xs font-semibold">
                      {key}
                    </span>
                    <Input
                      aria-label={"Lựa chọn " + key + " câu " + (index + 1)}
                      value={optionValue}
                      onChange={(event) => onOptionChange(key, event.target.value)}
                    />
                  </label>
                  {hasMathMarkup(optionValue) && (
                    <div className="rounded-lg bg-card/80 px-2.5 py-1.5 text-sm text-ink">
                      <MathText text={optionValue} />
                    </div>
                  )}
                </div>
              );
            })}
          </fieldset>

          <div className="grid gap-4 md:grid-cols-2">
            <div className="space-y-2">
              <label className="block space-y-2 text-sm font-medium text-ink">
                Giải thích
                <Textarea
                  rows={3}
                  value={question.explanation}
                  onChange={(event) => onChange({ explanation: event.target.value })}
                />
              </label>
              {hasMathMarkup(question.explanation) && (
                <div className="rounded-xl border border-dashed bg-muted/20 p-2.5 text-sm leading-6 text-ink">
                  <MathText text={question.explanation} className="whitespace-pre-wrap" />
                </div>
              )}
            </div>
            <label className="block space-y-2 text-sm font-medium text-ink">
              Tham chiếu nguồn
              <Textarea
                rows={3}
                value={question.source_reference ?? ""}
                onChange={(event) => onChange({ source_reference: event.target.value || null })}
                placeholder="Mục hoặc phần liên quan (nếu có)"
              />
            </label>
          </div>
        </div>
      )}
    </section>
  );
}

function QuestionNavGrid({
  total,
  current,
  onSelect,
}: {
  total: number;
  current: number;
  onSelect: (index: number) => void;
}) {
  return (
    <div className="flex max-h-72 flex-wrap gap-2 overflow-y-auto pr-1">
      {Array.from({ length: total }, (_, index) => (
        <button
          key={index}
          type="button"
          onClick={() => onSelect(index)}
          aria-label={`Nhảy đến câu ${index + 1}`}
          aria-current={current === index ? "true" : undefined}
          className={
            "grid size-9 shrink-0 place-items-center rounded-xl text-sm font-semibold transition-colors " +
            (current === index
              ? "bg-primary text-primary-foreground shadow-sm"
              : "bg-muted text-ink hover:bg-accent hover:text-accent-foreground")
          }
        >
          {index + 1}
        </button>
      ))}
    </div>
  );
}

export function QuizPreviewSection(props: PreviewProps | SavedProps) {
  if ("savedQuiz" in props) {
    const { savedQuiz, onStartAnother } = props;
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
            <Button variant="outline" onClick={onStartAnother}>
              Tạo bộ đề khác
            </Button>
          </div>
        </SectionCard>
      </PageLayout>
    );
  }

  const {
    preview,
    questions,
    generatedCount,
    numberOfQuestions,
    title,
    onTitleChange,
    difficulty,
    onDifficultyChange,
    currentPage,
    onCurrentPageChange,
    trimmedNotice,
    pageError,
    saving,
    onSave,
    onCancel,
    onQuestionChange,
    onOptionChange,
    onDeleteQuestion,
  } = props;
  const totalPages = questions.length;
  const safePage = Math.min(currentPage, Math.max(0, totalPages - 1));
  const currentQuestion = questions[safePage];

  return (
    <PageLayout
      title="Xem trước bộ đề"
      description="Rà soát công thức đã biên dịch và chỉnh sửa nếu cần. Chưa có bộ đề nào được lưu chính thức."
      action={
        <Button variant="outline" onClick={onCancel} disabled={saving}>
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
              onChange={(event) => onTitleChange(event.target.value)}
            />
          </label>
          <label className="space-y-2 text-sm font-medium text-ink">
            Độ khó
            <select
              className={selectClass}
              value={difficulty}
              onChange={(event) => {
                if (isDifficulty(event.target.value)) onDifficultyChange(event.target.value);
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
          <p role="status" className="mt-3 rounded-xl bg-warning-soft p-3 text-sm text-warning">
            AI tạo được {generatedCount}/{numberOfQuestions} câu theo tài liệu. Hãy rà soát số
            câu trước khi lưu.
          </p>
        )}
        <p className="mt-3 text-xs text-muted-foreground">
          Bản xem trước hết hạn lúc {new Date(preview.expiresAt).toLocaleTimeString("vi-VN")}.
        </p>
      </SectionCard>

      {questions.length === 0 ? (
        <SectionCard className="text-center">
          <p className="text-sm text-muted-foreground">
            Bản xem trước không còn câu hỏi. Hãy hủy và tạo lại để tiếp tục.
          </p>
        </SectionCard>
      ) : (
        <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_240px]">
          <div className="space-y-4">
            {currentQuestion && (
              <QuestionEditor
                key={preview.previewId + "-" + safePage}
                question={currentQuestion}
                index={safePage}
                onChange={(patch) => onQuestionChange(safePage, patch)}
                onOptionChange={(key, value) => onOptionChange(safePage, key, value)}
                onDelete={() => onDeleteQuestion(safePage)}
              />
            )}
            <div className="flex items-center justify-between gap-3">
              <Button
                variant="outline"
                disabled={safePage === 0}
                onClick={() => onCurrentPageChange((page) => page - 1)}
              >
                <ChevronLeft /> Câu trước
              </Button>
              <span className="text-sm text-muted-foreground">
                {safePage + 1} / {totalPages}
              </span>
              <Button
                variant="outline"
                disabled={safePage === totalPages - 1}
                onClick={() => onCurrentPageChange((page) => page + 1)}
              >
                Câu tiếp <ChevronRight />
              </Button>
            </div>
          </div>

          <div className="space-y-4">
            <SectionCard className="sticky top-5 p-4">
              <p className="mb-3 text-sm font-semibold text-ink">Danh sách câu</p>
              <QuestionNavGrid
                total={totalPages}
                current={safePage}
                onSelect={onCurrentPageChange}
              />
              <div className="mt-5 hidden flex-col gap-2 xl:flex">
                <Button
                  onClick={onSave}
                  disabled={saving || questions.length === 0 || !title.trim()}
                  className="w-full"
                >
                  {saving ? <LoaderCircle className="animate-spin" /> : <Check />}
                  {saving ? "Đang lưu…" : "Xác nhận lưu bộ đề"}
                </Button>
                <Button
                  variant="outline"
                  onClick={onCancel}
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

      {questions.length > 0 && (
        <div className="flex flex-wrap justify-end gap-3 xl:hidden">
          <Button variant="outline" onClick={onCancel} disabled={saving}>
            Hủy, không lưu
          </Button>
          <Button
            onClick={onSave}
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
