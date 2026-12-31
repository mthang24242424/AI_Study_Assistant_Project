// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { QuizGenerationProgressPanel } from "@/components/pages/QuizGenerationProgressPanel";
import type { QuizGenerationProgressState } from "@/types/quiz-generation";

const sampleProgress: QuizGenerationProgressState = {
  title: "Đề Toán rời rạc nâng cao",
  difficulty: "HARD",
  sourceSummary: "Toán rời rạc 1.pdf",
  stage: "VERIFYING",
  percent: 62,
  currentMessage: "Đợt 1/2: Đang kiểm định công thức & đáp án Toán học bằng Python…",
  completedQuestions: 10,
  targetQuestions: 20,
  totalBatches: 2,
  startedAt: 1_700_000_000_000,
  lastUpdatedAt: 1_700_000_015_000,
  batches: [
    {
      index: 0,
      totalBatches: 2,
      label: "trang 2–19 / 60",
      status: "DONE",
      completedQuestions: 10,
      targetQuestions: 10,
      verifiedFixed: 1,
      verifiedRejected: 0,
      sampleQuestion: "Có bao nhiêu hoán vị của tập 5 phần tử?",
    },
    {
      index: 1,
      totalBatches: 2,
      label: "trang 30–47 / 60",
      status: "VERIFYING",
      completedQuestions: 10,
      targetQuestions: 10,
      verifiedFixed: 0,
      verifiedRejected: 0,
    },
  ],
  logs: [
    {
      id: "log-1",
      elapsedSec: 0,
      stage: "PREPARING",
      message: "Đang kiểm tra môn học và nạp tài liệu nguồn…",
    },
    {
      id: "log-2",
      elapsedSec: 12,
      stage: "VERIFYING",
      message: "Đợt 1/2 hoàn tất: nhận 10 câu hợp lệ (tổng 10/20 câu).",
    },
  ],
};

describe("QuizGenerationProgressPanel", () => {
  afterEach(() => {
    cleanup();
  });

  it("renders progress percentage, stages, batch cards, activity logs, and cancel button", () => {
    const onCancel = vi.fn();
    render(
      <QuizGenerationProgressPanel
        progress={sampleProgress}
        elapsedSeconds={75}
        onCancel={onCancel}
      />,
    );

    expect(screen.getByText("Đang hoạt động")).toBeInTheDocument();
    expect(screen.getByText("01:15")).toBeInTheDocument();
    expect(screen.getByText("62%")).toBeInTheDocument();
    expect(screen.getByText("Đề Toán rời rạc nâng cao")).toBeInTheDocument();
    expect(screen.getByText("Độ khó: Khó")).toBeInTheDocument();
    expect(screen.getByText("2 đợt")).toBeInTheDocument();
    expect(screen.getByText("Đợt 1")).toBeInTheDocument();
    expect(screen.getByText("Đợt 2")).toBeInTheDocument();
    expect(screen.getByText(/Kiểm định: sửa 1 · loại 0/)).toBeInTheDocument();
    expect(screen.getByText(/Có bao nhiêu hoán vị/)).toBeInTheDocument();
    expect(
      screen.getByText("Đợt 1/2 hoàn tất: nhận 10 câu hợp lệ (tổng 10/20 câu)."),
    ).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Hủy tạo/ }));
    expect(onCancel).toHaveBeenCalledTimes(1);
  });
});
