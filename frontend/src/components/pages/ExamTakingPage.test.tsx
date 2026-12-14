// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ExamTakingPage } from "@/components/pages/ExamTakingPage";
import type { Attempt } from "@/types/attempt";

const api = vi.hoisted(() => ({ fetchAttempt: vi.fn(), saveAttemptAnswers: vi.fn(), submitAttempt: vi.fn(), navigate: vi.fn() }));

vi.mock("@/lib/attempt-api", () => ({
  fetchAttempt: api.fetchAttempt,
  saveAttemptAnswers: api.saveAttemptAnswers,
  submitAttempt: api.submitAttempt,
}));
vi.mock("@tanstack/react-router", () => ({ useNavigate: () => api.navigate }));
vi.mock("@/components/layout/PageLayout", () => ({
  PageLayout: ({ title, description, action, children }: { title: string; description: string; action: ReactNode; children: ReactNode }) => <main><header><h1>{title}</h1><p>{description}</p>{action}</header>{children}</main>,
  SectionCard: ({ children, className }: { children: ReactNode; className?: string }) => <section className={className}>{children}</section>,
}));

const attempt: Attempt = {
  attempt_id: "attempt-1", status: "IN_PROGRESS", started_at: "2026-12-14T00:00:00Z",
  deadline_at: "2099-12-14T00:10:00Z", completed_at: null, score: null, correct_count: null,
  total_questions: 1, duration_seconds: 60, questions: [{
    attempt_answer_id: "answer-1", question_id: "question-1", question_text: "2 + 2 = ?",
    options: { A: "3", B: "4", C: "5", D: "6" }, selected_option: null,
    correct_answer: null, explanation: null, order_index: 1,
  }],
};

describe("ExamTakingPage", () => {
  const storage = new Map<string, string>();
  beforeEach(() => {
    storage.clear();
    vi.stubGlobal("localStorage", {
      getItem: (key: string) => storage.get(key) ?? null,
      setItem: (key: string, value: string) => storage.set(key, value),
      removeItem: (key: string) => storage.delete(key),
      clear: () => storage.clear(),
    });
    api.fetchAttempt.mockResolvedValue(attempt);
    api.saveAttemptAnswers.mockResolvedValue(undefined);
    api.submitAttempt.mockResolvedValue({ ...attempt, status: "COMPLETED" });
    api.navigate.mockResolvedValue(undefined);
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    vi.clearAllMocks();
  });

  it("restores server selections, saves changes locally and syncs them", async () => {
    api.fetchAttempt.mockResolvedValue({ ...attempt, questions: [{ ...attempt.questions[0], selected_option: "A" }] });
    render(<ExamTakingPage attemptId="attempt-1" />);

    const choiceA = await screen.findByRole("button", { name: /3/ });
    expect(choiceA).toHaveAttribute("aria-pressed", "true");
    fireEvent.click(screen.getByRole("button", { name: /4/ }));

    await waitFor(() => expect(api.saveAttemptAnswers).toHaveBeenCalledWith("attempt-1", [
      { attempt_answer_id: "answer-1", question_id: "question-1", selected_option: "B" },
    ]));
    expect(await screen.findByText("Đã đồng bộ")).toBeInTheDocument();
    expect(JSON.parse(localStorage.getItem("attempt:attempt-1") ?? "{}").answers["answer-1"]).toBe("B");
  });

  it("requires confirmation before submitting and navigates to the result", async () => {
    render(<ExamTakingPage attemptId="attempt-1" />);
    fireEvent.click(await screen.findByRole("button", { name: "Nộp bài", exact: true }));
    const dialog = await screen.findByRole("alertdialog");
    expect(dialog).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole("button", { name: "Nộp bài", exact: true }));

    await waitFor(() => expect(api.submitAttempt).toHaveBeenCalledWith("attempt-1"));
    await waitFor(() => expect(api.navigate).toHaveBeenCalledWith({ to: "/attempts/$id/result", params: { id: "attempt-1" } }));
  });
});
