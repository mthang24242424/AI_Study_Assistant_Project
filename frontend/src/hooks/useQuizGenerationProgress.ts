import { useCallback, useEffect, useRef, useState } from "react";
import type {
  BatchProgressItem,
  QuizDifficulty,
  QuizGenerationProgressEvent,
  QuizGenerationProgressState,
  QuizGenerationStage,
} from "@/types/quiz-generation";

const MAX_ACTIVITY_LOGS = 80;

export interface StartGenerationProgressInput {
  title: string;
  difficulty: QuizDifficulty;
  targetQuestions: number;
  sourceSummary: string;
  initialMessage?: string | undefined;
}

export function useQuizGenerationProgress() {
  const [progress, setProgress] = useState<QuizGenerationProgressState | null>(null);
  const [elapsedSeconds, setElapsedSeconds] = useState(0);
  const logSeqRef = useRef(0);

  const isRunning = progress !== null && progress.stage !== "COMPLETED";
  const activeStartedAt = isRunning ? progress.startedAt : null;

  useEffect(() => {
    if (activeStartedAt === null) {
      return;
    }
    const tick = () => {
      setElapsedSeconds(Math.max(0, Math.floor((Date.now() - activeStartedAt) / 1000)));
    };
    tick();
    const timer = window.setInterval(tick, 1000);
    return () => window.clearInterval(timer);
  }, [activeStartedAt]);

  const appendLog = (
    logs: QuizGenerationProgressState["logs"],
    elapsedSec: number,
    stage: QuizGenerationStage,
    message: string,
  ) => {
    const trimmed = message.trim();
    if (!trimmed) {
      return logs;
    }
    const last = logs[logs.length - 1];
    if (last && last.message === trimmed && last.stage === stage) {
      return logs;
    }
    logSeqRef.current += 1;
    const next = [
      ...logs,
      {
        id: `log-${logSeqRef.current}`,
        elapsedSec,
        stage,
        message: trimmed,
      },
    ];
    return next.length > MAX_ACTIVITY_LOGS ? next.slice(next.length - MAX_ACTIVITY_LOGS) : next;
  };

  const start = useCallback((input: StartGenerationProgressInput) => {
    const now = Date.now();
    const initialMsg = input.initialMessage?.trim() || "Đang chuẩn bị yêu cầu tạo bộ đề…";
    logSeqRef.current = 1;
    setElapsedSeconds(0);
    setProgress({
      title: input.title,
      difficulty: input.difficulty,
      sourceSummary: input.sourceSummary,
      stage: "PREPARING",
      percent: 1,
      currentMessage: initialMsg,
      completedQuestions: 0,
      targetQuestions: input.targetQuestions,
      totalBatches: 0,
      startedAt: now,
      lastUpdatedAt: now,
      batches: [],
      logs: [
        {
          id: "log-1",
          elapsedSec: 0,
          stage: "PREPARING",
          message: initialMsg,
        },
      ],
    });
  }, []);

  const pushClientStep = useCallback(
    (stage: QuizGenerationStage, message: string, percent?: number) => {
      const now = Date.now();
      setProgress((current) => {
        if (!current) {
          return current;
        }
        const elapsedSec = Math.max(0, Math.floor((now - current.startedAt) / 1000));
        return {
          ...current,
          stage,
          percent:
            typeof percent === "number"
              ? Math.max(current.percent, Math.min(100, percent))
              : current.percent,
          currentMessage: message,
          lastUpdatedAt: now,
          logs: appendLog(current.logs, elapsedSec, stage, message),
        };
      });
    },
    [],
  );

  const handleEvent = useCallback((event: QuizGenerationProgressEvent) => {
    const now = Date.now();
    setProgress((current) => {
      if (!current) {
        return current;
      }
      const elapsedSec = Math.max(0, Math.floor((now - current.startedAt) / 1000));
      const nextTotalBatches =
        typeof event.totalBatches === "number" && event.totalBatches > 0
          ? Math.max(current.totalBatches, event.totalBatches)
          : current.totalBatches;
      const nextTargetQuestions =
        typeof event.targetQuestions === "number" && event.targetQuestions > 0
          ? event.targetQuestions
          : current.targetQuestions;
      const nextCompleted =
        typeof event.completedQuestions === "number"
          ? Math.max(
              event.stage === "COMPLETED" ? 0 : current.completedQuestions,
              event.completedQuestions,
            )
          : current.completedQuestions;
      const nextPercent =
        typeof event.percent === "number"
          ? Math.max(current.percent, Math.min(100, Math.round(event.percent)))
          : current.percent;

      let nextBatches = current.batches;
      if (typeof event.batchIndex === "number" && event.batchIndex >= 0) {
        const idx = event.batchIndex;
        const existingIndex = current.batches.findIndex((item) => item.index === idx);
        const existing = existingIndex >= 0 ? current.batches[existingIndex] : undefined;
        const resolvedTotalBatches =
          typeof event.totalBatches === "number" && event.totalBatches > 0
            ? event.totalBatches
            : (existing?.totalBatches ?? Math.max(nextTotalBatches, idx + 1));

        const updated: BatchProgressItem = {
          index: idx,
          totalBatches: resolvedTotalBatches,
          label: event.batchLabel || existing?.label || `Phần ${idx + 1}/${resolvedTotalBatches}`,
          status: event.batchStatus ?? existing?.status ?? "PENDING",
          completedQuestions:
            typeof event.batchQuestions === "number"
              ? event.batchQuestions
              : (existing?.completedQuestions ?? 0),
          targetQuestions:
            typeof event.batchTargetQuestions === "number" && event.batchTargetQuestions > 0
              ? event.batchTargetQuestions
              : (existing?.targetQuestions ?? 0),
          verifiedFixed:
            typeof event.verifiedFixed === "number"
              ? event.verifiedFixed
              : (existing?.verifiedFixed ?? 0),
          verifiedRejected:
            typeof event.verifiedRejected === "number"
              ? event.verifiedRejected
              : (existing?.verifiedRejected ?? 0),
          ...(event.sampleQuestion ?? existing?.sampleQuestion
            ? { sampleQuestion: event.sampleQuestion ?? existing?.sampleQuestion }
            : {}),
          ...(event.message ? { lastMessage: event.message } : existing?.lastMessage ? { lastMessage: existing.lastMessage } : {}),
        };

        nextBatches =
          existingIndex >= 0
            ? current.batches.map((item, i) => (i === existingIndex ? updated : item))
            : [...current.batches, updated].toSorted((a, b) => a.index - b.index);
      }

      const nextMessage = event.message?.trim() || current.currentMessage;
      return {
        ...current,
        stage: event.stage,
        percent: nextPercent,
        currentMessage: nextMessage,
        completedQuestions: Math.min(nextTargetQuestions, nextCompleted),
        targetQuestions: nextTargetQuestions,
        totalBatches: nextTotalBatches,
        lastUpdatedAt: now,
        batches: nextBatches,
        logs: appendLog(current.logs, elapsedSec, event.stage, nextMessage),
      };
    });
  }, []);

  const reset = useCallback(() => {
    setProgress(null);
    setElapsedSeconds(0);
    logSeqRef.current = 0;
  }, []);

  return {
    progress,
    elapsedSeconds,
    start,
    pushClientStep,
    handleEvent,
    reset,
  };
}
