import type { ReactNode } from "react";
import { AlertCircle, Trash2 } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { extractApiError } from "@/lib/api-client";
import type { GeneratedQuestion, QuizDifficulty } from "@/types/quiz-generation";

export const OPTION_KEYS = ["A", "B", "C", "D"] as const;
export const DIFFICULTIES: { value: QuizDifficulty; label: string }[] = [
  { value: "EASY", label: "Dễ" },
  { value: "MEDIUM", label: "Trung bình" },
  { value: "HARD", label: "Khó" },
];
export const selectClass =
  "w-full rounded-md border border-input bg-background px-3 py-2 text-sm text-ink shadow-sm focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring disabled:cursor-not-allowed disabled:opacity-50";

export function isDifficulty(value: string): value is QuizDifficulty {
  return DIFFICULTIES.some((item) => item.value === value);
}

export function parseQuestionCount(value: string): 5 | 10 | 15 {
  if (value === "10") return 10;
  if (value === "15") return 15;
  return 5;
}

export function QuestionEditor({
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
  return (
    <section className="min-w-0 rounded-3xl bg-card p-5 shadow-sm">
      <div className="mb-4 flex items-center justify-between gap-3">
        <h2 className="font-semibold text-ink">Câu {index + 1}</h2>
        <Button
          variant="ghost"
          size="sm"
          onClick={onDelete}
          aria-label={"Xóa câu " + (index + 1)}
        >
          <Trash2 className="text-destructive" /> Xóa câu
        </Button>
      </div>
      <label className="mb-4 block space-y-2 text-sm font-medium text-ink">
        Nội dung câu hỏi
        <Textarea
          rows={3}
          value={question.question_text}
          onChange={(event) => onChange({ question_text: event.target.value })}
        />
      </label>
      <fieldset className="grid gap-3 sm:grid-cols-2">
        <legend className="mb-2 text-sm font-medium text-ink">
          Bốn lựa chọn · chọn đáp án đúng
        </legend>
        {OPTION_KEYS.map((key) => (
          <label
            key={key}
            className={
              "flex items-start gap-3 rounded-xl border p-3 " +
              (question.correct_answer === key
                ? "border-success bg-success-soft/50"
                : "border-border")
            }
          >
            <input
              type="radio"
              name={"correct-" + index}
              checked={question.correct_answer === key}
              onChange={() => onChange({ correct_answer: key })}
              aria-label={"Đặt " + key + " là đáp án đúng"}
              className="mt-1 accent-[var(--primary)]"
            />
            <span className="grid size-6 shrink-0 place-items-center rounded-md bg-muted text-xs font-semibold">
              {key}
            </span>
            <Input
              aria-label={"Lựa chọn " + key + " câu " + (index + 1)}
              value={question.options[key] ?? ""}
              onChange={(event) => onOptionChange(key, event.target.value)}
            />
          </label>
        ))}
      </fieldset>
      <div className="mt-4 grid gap-4 md:grid-cols-2">
        <label className="space-y-2 text-sm font-medium text-ink">
          Giải thích
          <Textarea
            rows={3}
            value={question.explanation}
            onChange={(event) => onChange({ explanation: event.target.value })}
          />
        </label>
        <label className="space-y-2 text-sm font-medium text-ink">
          Tham chiếu nguồn
          <Textarea
            rows={3}
            value={question.source_reference ?? ""}
            onChange={(event) =>
              onChange({ source_reference: event.target.value || null })
            }
            placeholder="Mục hoặc phần liên quan (nếu có)"
          />
        </label>
      </div>
    </section>
  );
}

export function StepHeading({
  step,
  title,
  detail,
}: {
  step: string;
  title: string;
  detail: string;
}) {
  return (
    <div className="mb-5 flex items-center gap-3">
      <span className="grid size-9 place-items-center rounded-xl bg-primary text-sm font-semibold text-primary-foreground">
        {step}
      </span>
      <div>
        <h2 className="font-semibold text-ink">{title}</h2>
        <p className="text-xs text-muted-foreground">{detail}</p>
      </div>
    </div>
  );
}

export function SourceCard({
  active,
  icon,
  title,
  description,
  onClick,
}: {
  active: boolean;
  icon: ReactNode;
  title: string;
  description: string;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      aria-pressed={active}
      className={
        "flex cursor-pointer items-start gap-3 rounded-2xl border-2 p-4 text-left transition " +
        (active
          ? "border-primary bg-accent/40"
          : "border-border hover:border-primary/40")
      }
    >
      <span className="grid size-10 shrink-0 place-items-center rounded-xl bg-card text-primary">
        {icon}
      </span>
      <span>
        <span className="block text-sm font-semibold text-ink">{title}</span>
        <span className="mt-1 block text-xs text-muted-foreground">{description}</span>
      </span>
    </button>
  );
}

export function ErrorAlert({ message }: { message: string }) {
  return (
    <Alert variant="destructive" role="alert">
      <AlertCircle className="size-4" />
      <AlertTitle>Không thể hoàn thành yêu cầu</AlertTitle>
      <AlertDescription>{message}</AlertDescription>
    </Alert>
  );
}

export function formatGenerationError(cause: unknown): string {
  const error = extractApiError(cause);
  if (error.code === "INVALID_SOURCE_LENGTH") {
    return "Văn bản nguồn phải có từ 150 đến 15.000 ký tự. Hãy kiểm tra nội dung rồi thử lại.";
  }
  if (error.status === 429) {
    const retryAt = readRetryAt(cause);
    const retryMessage = retryAt
      ? " Bạn có thể thử lại lúc " +
        new Date(retryAt).toLocaleTimeString("vi-VN") +
        "."
      : " Vui lòng chờ ít nhất 30 giây trước lần tạo tiếp theo.";
    return "Bạn đã đạt giới hạn tạo đề." + retryMessage;
  }
  if (error.status === 504) {
    return "Gemini phản hồi quá thời gian chờ. Hãy thử lại sau.";
  }
  if (error.code === "AI_INVALID_RESPONSE") {
    return "AI chưa tạo đủ cấu trúc câu hỏi hợp lệ. Hãy thử lại với nội dung nguồn rõ hơn.";
  }
  return error.message;
}

export function difficultyLabel(difficulty: QuizDifficulty): string {
  return DIFFICULTIES.find((item) => item.value === difficulty)?.label ?? difficulty;
}

function readRetryAt(cause: unknown): string | undefined {
  if (!isRecord(cause) || !isRecord(cause.response) || !isRecord(cause.response.data)) {
    return undefined;
  }
  const retryAt = cause.response.data.retry_at;
  return typeof retryAt === "string" ? retryAt : undefined;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

/** Bảng nhảy câu kiểu thi — hiển thị số thứ tự, highlight câu đang xem. */
export function QuestionNavGrid({
  total,
  current,
  onSelect,
}: {
  total: number;
  current: number;
  onSelect: (index: number) => void;
}) {
  return (
    <div className="flex flex-wrap gap-2">
      {Array.from({ length: total }, (_, i) => (
        <button
          key={i}
          type="button"
          onClick={() => onSelect(i)}
          aria-label={`Nhảy đến câu ${i + 1}`}
          aria-current={current === i ? "true" : undefined}
          className={
            "grid size-9 shrink-0 place-items-center rounded-xl text-sm font-semibold transition-colors " +
            (current === i
              ? "bg-primary text-primary-foreground shadow-sm"
              : "bg-muted text-ink hover:bg-accent hover:text-accent-foreground")
          }
        >
          {i + 1}
        </button>
      ))}
    </div>
  );
}
