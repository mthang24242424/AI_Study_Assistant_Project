import { useEffect, useRef } from "react";
import {
  Activity,
  AlertTriangle,
  Check,
  Clock,
  FileSearch,
  Layers,
  LoaderCircle,
  ShieldCheck,
  Sparkles,
  UploadCloud,
  X,
} from "lucide-react";
import { SectionCard } from "@/components/layout/PageLayout";
import { Button } from "@/components/ui/button";
import { MathText } from "@/components/ui/MathText";
import { Progress } from "@/components/ui/progress";
import { difficultyLabel } from "@/components/pages/QuizGenerationComponents";
import type {
  BatchProgressItem,
  QuizGenerationBatchStatus,
  QuizGenerationProgressState,
  QuizGenerationStage,
} from "@/types/quiz-generation";

interface PipelineStep {
  id: string;
  label: string;
  description: string;
  stages: QuizGenerationStage[];
  icon: typeof FileSearch;
}

const PIPELINE_STEPS: PipelineStep[] = [
  {
    id: "prepare",
    label: "Chuẩn bị nguồn",
    description: "Đọc & tách PDF",
    stages: ["PREPARING", "SLICING_PDF"],
    icon: FileSearch,
  },
  {
    id: "upload",
    label: "Gửi lên AI",
    description: "Nạp tệp Gemini",
    stages: ["UPLOADING_FILES"],
    icon: UploadCloud,
  },
  {
    id: "generate",
    label: "Sinh câu hỏi",
    description: "Biên soạn song song",
    stages: ["GENERATING"],
    icon: Sparkles,
  },
  {
    id: "verify",
    label: "Kiểm định",
    description: "Rà soát & bổ sung",
    stages: ["VERIFYING", "TOPPING_UP"],
    icon: ShieldCheck,
  },
  {
    id: "finalize",
    label: "Hoàn thiện",
    description: "Lưu bản xem trước",
    stages: ["FINALIZING", "COMPLETED"],
    icon: Check,
  },
];

function getStepIndexForStage(stage: QuizGenerationStage): number {
  const index = PIPELINE_STEPS.findIndex((step) => step.stages.includes(stage));
  return index >= 0 ? index : 0;
}

export function formatElapsedTime(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds));
  const minutes = Math.floor(safe / 60);
  const seconds = safe % 60;
  return `${String(minutes).padStart(2, "0")}:${String(seconds).padStart(2, "0")}`;
}

function getBatchStatusMeta(status: QuizGenerationBatchStatus): {
  label: string;
  className: string;
  spinning: boolean;
} {
  switch (status) {
    case "PENDING":
      return {
        label: "Chờ lượt",
        className: "bg-muted text-muted-foreground",
        spinning: false,
      };
    case "GENERATING":
      return {
        label: "AI đang sinh…",
        className: "bg-accent text-primary",
        spinning: true,
      };
    case "RETRYING":
      return {
        label: "Đang thử lại…",
        className: "bg-warning-soft text-warning",
        spinning: true,
      };
    case "VERIFYING":
      return {
        label: "Kiểm định Toán…",
        className: "bg-info-soft text-info",
        spinning: true,
      };
    case "DONE":
      return {
        label: "Hoàn tất",
        className: "bg-success-soft text-success",
        spinning: false,
      };
    case "FAILED":
      return {
        label: "Lỗi đợt",
        className: "bg-destructive/10 text-destructive",
        spinning: false,
      };
  }
}

function BatchStatusCard({ batch }: { batch: BatchProgressItem }) {
  const meta = getBatchStatusMeta(batch.status);
  const hasTarget = batch.targetQuestions > 0;
  const countText = hasTarget
    ? `${batch.completedQuestions}/${batch.targetQuestions} câu`
    : batch.completedQuestions > 0
      ? `${batch.completedQuestions} câu`
      : "—";

  return (
    <div
      className={`rounded-2xl border p-3.5 transition-colors ${
        batch.status === "DONE"
          ? "border-success/30 bg-success-soft/20"
          : batch.status === "FAILED"
            ? "border-destructive/30 bg-destructive/5"
            : batch.status === "VERIFYING"
              ? "border-info/40 bg-info-soft/20"
              : batch.status === "GENERATING" || batch.status === "RETRYING"
                ? "border-primary/40 bg-accent/25"
                : "border-border bg-muted/20"
      }`}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex min-w-0 items-center gap-2">
          <span className="grid size-7 shrink-0 place-items-center rounded-lg bg-card text-xs font-semibold text-ink shadow-xs">
            {batch.index + 1}
          </span>
          <div className="min-w-0">
            <p className="text-xs font-semibold text-ink">Đợt {batch.index + 1}</p>
            <p className="truncate text-[11px] text-muted-foreground">{batch.label}</p>
          </div>
        </div>
        <span
          className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-[11px] font-medium ${meta.className}`}
        >
          {meta.spinning ? (
            <LoaderCircle className="size-3 animate-spin" />
          ) : batch.status === "DONE" ? (
            <Check className="size-3" />
          ) : batch.status === "FAILED" ? (
            <AlertTriangle className="size-3" />
          ) : null}
          {meta.label}
        </span>
      </div>

      <div className="mt-2.5 flex flex-wrap items-center justify-between gap-2 text-xs">
        <span className="font-medium text-ink">{countText}</span>
        {(batch.verifiedFixed > 0 || batch.verifiedRejected > 0) && (
          <span className="rounded-md bg-card px-1.5 py-0.5 text-[11px] text-muted-foreground">
            Kiểm định: sửa {batch.verifiedFixed} · loại {batch.verifiedRejected}
          </span>
        )}
      </div>

      {batch.sampleQuestion && (
        <p className="mt-2 truncate rounded-lg bg-card/80 px-2.5 py-1.5 text-[11px] text-muted-foreground">
          Mẫu: “<MathText text={batch.sampleQuestion} />”
        </p>
      )}
    </div>
  );
}

export function QuizGenerationProgressPanel({
  progress,
  elapsedSeconds,
  onCancel,
  compact = false,
}: {
  progress: QuizGenerationProgressState;
  elapsedSeconds: number;
  onCancel?: (() => void) | undefined;
  compact?: boolean | undefined;
}) {
  const logContainerRef = useRef<HTMLDivElement>(null);
  const currentStepIndex = getStepIndexForStage(progress.stage);
  const isCompleted = progress.stage === "COMPLETED";

  useEffect(() => {
    const el = logContainerRef.current;
    if (el) {
      el.scrollTop = el.scrollHeight;
    }
  }, [progress.logs.length]);

  const Container = compact ? "div" : SectionCard;
  const containerClass = compact
    ? "space-y-4 rounded-2xl border border-border bg-card p-4"
    : "space-y-6 p-5 sm:p-6";

  return (
    <Container className={containerClass} role="status" aria-live="polite">
      {/* Live Status Header */}
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div className="flex min-w-0 flex-1 items-start gap-3.5">
          <div className="relative grid size-12 shrink-0 place-items-center rounded-2xl bg-accent text-primary shadow-sm">
            {isCompleted ? (
              <Check className="size-6 text-success" />
            ) : (
              <Sparkles className="size-6 animate-pulse" />
            )}
            {!isCompleted && (
              <span className="absolute -right-1 -top-1 flex size-3.5">
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-success opacity-75" />
                <span className="relative inline-flex size-3.5 rounded-full border-2 border-card bg-success" />
              </span>
            )}
          </div>
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-1.5 rounded-full bg-success-soft px-2.5 py-0.5 text-[11px] font-semibold text-success">
                <Activity className="size-3" />
                {isCompleted ? "Hoàn tất" : "Đang hoạt động"}
              </span>
              <span className="inline-flex items-center gap-1 rounded-full bg-muted px-2.5 py-0.5 text-[11px] font-medium text-muted-foreground">
                <Clock className="size-3" />
                {formatElapsedTime(elapsedSeconds)}
              </span>
            </div>
            <h2 className="mt-2 truncate text-base font-semibold text-ink sm:text-lg">
              {progress.title || "Đang tạo bộ đề bằng AI"}
            </h2>
            <div className="mt-1.5 flex flex-wrap gap-1.5 text-[11px] text-muted-foreground">
              <span className="rounded-md bg-muted/70 px-2 py-0.5 font-medium text-ink">
                {progress.targetQuestions} câu
              </span>
              <span className="rounded-md bg-muted/70 px-2 py-0.5">
                Độ khó: {difficultyLabel(progress.difficulty)}
              </span>
              <span className="rounded-md bg-muted/70 px-2 py-0.5">
                {progress.sourceSummary}
              </span>
              {progress.totalBatches > 0 && (
                <span className="inline-flex items-center gap-1 rounded-md bg-accent/60 px-2 py-0.5 font-medium text-primary">
                  <Layers className="size-3" />
                  {progress.totalBatches} đợt
                </span>
              )}
            </div>
          </div>
        </div>

        <div className="flex shrink-0 items-center gap-3">
          <div className="text-right">
            <p className="text-xs text-muted-foreground">Số câu đã xong</p>
            <p className="text-lg font-bold tabular-nums text-ink">
              {progress.completedQuestions}
              <span className="text-sm font-medium text-muted-foreground">
                /{progress.targetQuestions}
              </span>
            </p>
          </div>
          {onCancel && !isCompleted && (
            <Button type="button" variant="outline" size="sm" onClick={onCancel}>
              <X className="size-4" />
              Hủy tạo
            </Button>
          )}
        </div>
      </div>

      {/* Overall Progress Bar */}
      <div className="space-y-2 rounded-2xl bg-accent/35 p-4">
        <div className="flex items-center justify-between gap-3">
          <p className="flex min-w-0 items-center gap-2 text-sm font-medium text-ink">
            {isCompleted ? (
              <Check className="size-4 shrink-0 text-success" />
            ) : (
              <LoaderCircle className="size-4 shrink-0 animate-spin text-primary" />
            )}
            <span className="truncate">{progress.currentMessage}</span>
          </p>
          <span className="shrink-0 text-sm font-bold tabular-nums text-primary">
            {progress.percent}%
          </span>
        </div>
        <Progress value={progress.percent} className="h-3 bg-card" />
      </div>

      {/* 5-Stage Pipeline Stepper */}
      <ol className="grid grid-cols-2 gap-2 lg:grid-cols-5">
        {PIPELINE_STEPS.map((step, index) => {
          const Icon = step.icon;
          const isDone = isCompleted || index < currentStepIndex;
          const isCurrent = !isCompleted && index === currentStepIndex;

          return (
            <li
              key={step.id}
              aria-current={isCurrent ? "step" : undefined}
              className={`flex items-center gap-2.5 rounded-2xl border p-2.5 transition-colors ${
                isDone
                  ? "border-success/30 bg-success-soft/25"
                  : isCurrent
                    ? "border-primary bg-accent/40 shadow-xs"
                    : "border-border/70 bg-muted/15 opacity-70"
              }`}
            >
              <span
                className={`grid size-8 shrink-0 place-items-center rounded-xl ${
                  isDone
                    ? "bg-success text-primary-foreground"
                    : isCurrent
                      ? "bg-primary text-primary-foreground"
                      : "bg-muted text-muted-foreground"
                }`}
              >
                {isDone ? (
                  <Check className="size-4" />
                ) : isCurrent ? (
                  <LoaderCircle className="size-4 animate-spin" />
                ) : (
                  <Icon className="size-4" />
                )}
              </span>
              <div className="min-w-0">
                <p className="truncate text-xs font-semibold text-ink">{step.label}</p>
                {!compact && (
                  <p className="truncate text-[11px] text-muted-foreground">
                    {step.description}
                  </p>
                )}
              </div>
            </li>
          );
        })}
      </ol>

      {/* Per-Batch Live Cards */}
      {progress.batches.length > 0 && (
        <div className="space-y-2.5">
          <div className="flex items-center justify-between gap-2">
            <h3 className="flex items-center gap-1.5 text-sm font-semibold text-ink">
              <Layers className="size-4 text-primary" />
              Tiến độ từng đợt ({progress.batches.filter((b) => b.status === "DONE").length}/
              {progress.batches.length} hoàn tất)
            </h3>
          </div>
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            {progress.batches.map((batch) => (
              <BatchStatusCard key={batch.index} batch={batch} />
            ))}
          </div>
        </div>
      )}

      {/* Live Activity Log */}
      <div className="space-y-2">
        <h3 className="flex items-center gap-1.5 text-sm font-semibold text-ink">
          <Activity className="size-4 text-primary" />
          Nhật ký hoạt động trực tiếp
        </h3>
        <div
          ref={logContainerRef}
          className={`space-y-1.5 overflow-y-auto rounded-2xl border border-border bg-muted/25 p-3 font-mono text-xs ${
            compact ? "max-h-40" : "max-h-56"
          }`}
        >
          {progress.logs.map((entry, idx) => {
            const isLatest = idx === progress.logs.length - 1;
            return (
              <div
                key={entry.id}
                className={`flex items-start gap-2.5 rounded-lg px-2 py-1 ${
                  isLatest ? "bg-card text-ink shadow-xs" : "text-muted-foreground"
                }`}
              >
                <span className="shrink-0 tabular-nums text-primary/80">
                  [{formatElapsedTime(entry.elapsedSec)}]
                </span>
                <span className="min-w-0 flex-1 break-words font-sans">{entry.message}</span>
              </div>
            );
          })}
        </div>
        <p className="text-[11px] text-muted-foreground">
          Ứng dụng đang giữ kết nối trực tiếp với máy chủ AI (tín hiệu nhịp tim mỗi 5 giây). Đừng
          đóng tab trong khi AI đang tạo đề.
        </p>
      </div>
    </Container>
  );
}
