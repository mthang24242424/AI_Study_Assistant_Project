// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { QuizPreviewSection } from "@/components/pages/QuizPreviewSection";
import type { GeneratedQuestion } from "@/types/quiz-generation";

vi.mock("@tanstack/react-router", () => ({
  Link: ({ to, children, ...props }: { to: string; children: ReactNode }) => (
    <a href={to} {...props}>
      {children}
    </a>
  ),
}));

vi.mock("@/components/layout/PageLayout", () => ({
  PageLayout: ({ title, children }: { title: string; children: ReactNode }) => (
    <main>
      <h1>{title}</h1>
      {children}
    </main>
  ),
  SectionCard: ({ children, className }: { children: ReactNode; className?: string }) => (
    <section className={className}>{children}</section>
  ),
}));

const mathQuestion: GeneratedQuestion = {
  question_text: "Tính tích phân $I = \\int_0^1 x^2\\,dx$?",
  options: {
    A: "$\\frac{1}{3}$",
    B: "$\\frac{1}{2}$",
    C: "$\\frac{2}{3}$",
    D: "$1$",
  },
  correct_answer: "A",
  explanation: "Ta có $I = \\left.\\frac{x^3}{3}\\right|_0^1 = \\frac{1}{3}$.",
  source_reference: "Chương 3 - Tích phân",
};

describe("QuizPreviewSection", () => {
  afterEach(() => {
    cleanup();
  });

  it("renders compiled KaTeX in question, options A-D, and explanation by default, and toggles edit mode", () => {
    const onQuestionChange = vi.fn();
    const { container } = render(
      <QuizPreviewSection
        preview={{
          previewId: "preview-1",
          expiresAt: "2026-12-30T15:00:00Z",
          questions: [mathQuestion],
        }}
        questions={[mathQuestion]}
        generatedCount={1}
        numberOfQuestions={1}
        title="Đề Toán tích phân"
        onTitleChange={vi.fn()}
        difficulty="HARD"
        onDifficultyChange={vi.fn()}
        currentPage={0}
        onCurrentPageChange={vi.fn()}
        trimmedNotice=""
        pageError=""
        saving={false}
        onSave={vi.fn()}
        onCancel={vi.fn()}
        onQuestionChange={onQuestionChange}
        onOptionChange={vi.fn()}
        onDeleteQuestion={vi.fn()}
      />,
    );

    expect(screen.getByText("Xem trước đã biên dịch")).toBeInTheDocument();
    // KaTeX should render question + 4 options + explanation (>= 6 .katex spans)
    expect(container.querySelectorAll(".katex").length).toBeGreaterThanOrEqual(6);
    expect(screen.queryByRole("textbox", { name: /Nội dung câu hỏi/ })).not.toBeInTheDocument();

    // Clicking option B switches correct answer directly
    fireEvent.click(screen.getByRole("button", { name: "Chọn B là đáp án đúng" }));
    expect(onQuestionChange).toHaveBeenCalledWith(0, { correct_answer: "B" });

    // Toggle edit mode -> inputs appear with live compiled math previews
    fireEvent.click(screen.getByRole("button", { name: /Chỉnh sửa/ }));
    expect(screen.getByDisplayValue(mathQuestion.question_text)).toBeInTheDocument();
    expect(screen.getByLabelText("Lựa chọn A câu 1")).toHaveValue("$\\frac{1}{3}$");
    expect(container.querySelectorAll(".katex").length).toBeGreaterThanOrEqual(6);
  });
});
