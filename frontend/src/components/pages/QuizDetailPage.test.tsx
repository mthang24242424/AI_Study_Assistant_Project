// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { QuizDetailPage } from "@/components/pages/QuizDetailPage";
import type { QuizDetail } from "@/types/quiz";

const api = vi.hoisted(() => ({
  fetchQuiz: vi.fn(),
  updateQuiz: vi.fn(),
  deleteQuiz: vi.fn(),
  duplicateQuiz: vi.fn(),
  updateQuestion: vi.fn(),
  deleteQuestion: vi.fn(),
  downloadQuizPdf: vi.fn(),
  exportQuizPdf: vi.fn(),
  startAttempt: vi.fn(),
  fetchSubjectDocuments: vi.fn(),
  generateAdditionalQuestions: vi.fn(),
  confirmAppendQuestions: vi.fn(),
  navigate: vi.fn(),
}));

vi.mock("@/lib/quiz-api", () => ({
  fetchQuiz: api.fetchQuiz,
  updateQuiz: api.updateQuiz,
  deleteQuiz: api.deleteQuiz,
  duplicateQuiz: api.duplicateQuiz,
  updateQuestion: api.updateQuestion,
  deleteQuestion: api.deleteQuestion,
  downloadQuizPdf: api.downloadQuizPdf,
  exportQuizPdf: api.exportQuizPdf,
}));

vi.mock("@/lib/attempt-api", () => ({
  startAttempt: api.startAttempt,
}));

vi.mock("@/lib/document-api", () => ({
  fetchSubjectDocuments: api.fetchSubjectDocuments,
  fetchDocumentContent: vi.fn(),
  uploadSubjectDocument: vi.fn(),
}));

vi.mock("@/lib/quiz-generation-api", () => ({
  generateAdditionalQuestions: api.generateAdditionalQuestions,
  confirmAppendQuestions: api.confirmAppendQuestions,
}));

vi.mock("@tanstack/react-router", () => ({
  Link: ({ to, children, ...props }: { to: string; children: ReactNode }) => (
    <a href={to} {...props}>
      {children}
    </a>
  ),
  useNavigate: () => api.navigate,
}));

vi.mock("@/components/layout/PageLayout", () => ({
  PageLayout: ({
    title,
    description,
    action,
    children,
  }: {
    title: string;
    description: string;
    action: ReactNode;
    children: ReactNode;
  }) => (
    <main>
      <header>
        <h1>{title}</h1>
        <p>{description}</p>
        {action}
      </header>
      {children}
    </main>
  ),
  PageTitle: ({ children, detail }: { children: ReactNode; detail?: ReactNode }) => (
    <div>
      <h2>{children}</h2>
      {detail}
    </div>
  ),
  SectionCard: ({ children, className }: { children: ReactNode; className?: string }) => (
    <section className={className}>{children}</section>
  ),
  StatCard: ({ label, value }: { label: string; value: string }) => (
    <div>
      {label}: {value}
    </div>
  ),
}));

const sampleQuiz: QuizDetail = {
  id: "quiz-1",
  subjectId: "subject-1",
  subjectName: "Cơ sở dữ liệu",
  title: "Ôn tập chuẩn hóa CSDL",
  difficulty: "MEDIUM",
  questionCount: 1,
  createdAt: "2026-12-10T08:00:00Z",
  updatedAt: "2026-12-10T08:00:00Z",
  attemptCount: 2,
  averageScore: 8.5,
  questions: [
    {
      id: "question-1",
      question_text: "Dạng chuẩn 3NF loại bỏ phụ thuộc nào?",
      options: {
        A: "Phụ thuộc bắc cầu",
        B: "Phụ thuộc hàm đầy đủ",
        C: "Khóa chính",
        D: "Khóa ngoại",
      },
      correct_answer: "A",
      explanation: "3NF yêu cầu mọi thuộc tính không khóa không phụ thuộc bắc cầu vào khóa chính.",
      source_reference: "Chương 4 - Chuẩn hóa",
      order_index: 1,
    },
  ],
};

describe("QuizDetailPage", () => {
  beforeEach(() => {
    api.fetchQuiz.mockResolvedValue(sampleQuiz);
    api.startAttempt.mockResolvedValue({ attempt_id: "attempt-99" });
    api.duplicateQuiz.mockResolvedValue({
      ...sampleQuiz,
      id: "quiz-copy-1",
      title: "Ôn tập chuẩn hóa CSDL (Bản sao)",
    });
    api.exportQuizPdf.mockResolvedValue(new Blob(["%PDF-1.4"], { type: "application/pdf" }));
    api.fetchSubjectDocuments.mockResolvedValue([]);
    Object.defineProperty(URL, "createObjectURL", {
      configurable: true,
      writable: true,
      value: vi.fn(() => "blob:detail-preview"),
    });
    Object.defineProperty(URL, "revokeObjectURL", {
      configurable: true,
      writable: true,
      value: vi.fn(),
    });
    api.navigate.mockResolvedValue(undefined);
  });

  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("renders quiz details and questions", async () => {
    render(<QuizDetailPage quizId="quiz-1" />);

    expect(await screen.findByRole("heading", { name: "Ôn tập chuẩn hóa CSDL" })).toBeInTheDocument();
    expect(screen.getByText("Dạng chuẩn 3NF loại bỏ phụ thuộc nào?")).toBeInTheDocument();
    expect(screen.getByText("Phụ thuộc bắc cầu")).toBeInTheDocument();
    expect(
      screen.getByText("3NF yêu cầu mọi thuộc tính không khóa không phụ thuộc bắc cầu vào khóa chính."),
    ).toBeInTheDocument();
    expect(screen.getByText("Chương 4 - Chuẩn hóa")).toBeInTheDocument();
  });

  it("toggles shuffle questions and calls startAttempt with shuffleQuestions=true", async () => {
    render(<QuizDetailPage quizId="quiz-1" />);

    const shuffleCheckbox = await screen.findByRole("checkbox", { name: /Trộn thứ tự câu hỏi/ });
    expect(shuffleCheckbox).not.toBeChecked();
    fireEvent.click(shuffleCheckbox);
    expect(shuffleCheckbox).toBeChecked();

    fireEvent.click(screen.getByRole("button", { name: /Làm bài/ }));

    await waitFor(() => expect(api.startAttempt).toHaveBeenCalledWith("quiz-1", true));
    await waitFor(() =>
      expect(api.navigate).toHaveBeenCalledWith({
        to: "/exam/$attemptId",
        params: { attemptId: "attempt-99" },
      }),
    );
  });

  it("duplicates the quiz and navigates to the newly duplicated quiz", async () => {
    render(<QuizDetailPage quizId="quiz-1" />);

    const duplicateButton = await screen.findByRole("button", { name: /Sao chép đề/ });
    fireEvent.click(duplicateButton);

    await waitFor(() => expect(api.duplicateQuiz).toHaveBeenCalledWith("quiz-1"));
    await waitFor(() =>
      expect(api.navigate).toHaveBeenCalledWith({
        to: "/quizzes/$id",
        params: { id: "quiz-copy-1" },
      }),
    );
  });

  it("opens PDF export preview dialog when clicking blank PDF button", async () => {
    render(<QuizDetailPage quizId="quiz-1" />);

    fireEvent.click(await screen.findByRole("button", { name: /Đề trắng PDF/ }));

    expect(await screen.findByText("Chọn mẫu trình bày đề PDF")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Đề ôn tập Hiện đại/ }));
    expect(await screen.findByRole("textbox", { name: "Sửa tiêu đề trực tiếp" })).toHaveTextContent(
      "Ôn tập chuẩn hóa CSDL",
    );

    fireEvent.click(screen.getByRole("button", { name: "Bản PDF thực tế" }));
    await waitFor(() =>
      expect(api.exportQuizPdf).toHaveBeenCalledWith(
        "quiz-1",
        expect.objectContaining({ mode: "blank", title: "Ôn tập chuẩn hóa CSDL" }),
        expect.anything(),
      ),
    );
  });

  it("opens append dialog, generates additional questions, and appends them to the quiz", async () => {
    const newQuestion = {
      question_text: "Dạng chuẩn BCNF yêu cầu điều kiện gì?",
      options: {
        A: "Mọi định thức đều là siêu khóa",
        B: "Không có khóa ngoại",
        C: "Chỉ có 1 thuộc tính",
        D: "Mọi bảng đều tách đôi",
      },
      correct_answer: "A" as const,
      explanation: "BCNF chặt hơn 3NF: với mọi X → Y không tầm thường, X phải là siêu khóa.",
      source_reference: "Chương 4 - BCNF",
    };
    api.generateAdditionalQuestions.mockResolvedValue({
      previewId: "preview-append-1",
      expiresAt: "2026-12-28T15:00:00Z",
      questions: [newQuestion],
    });
    api.confirmAppendQuestions.mockResolvedValue({
      ...sampleQuiz,
      questionCount: 2,
      questions: [
        ...sampleQuiz.questions,
        { ...newQuestion, id: "question-2", order_index: 2 },
      ],
    });

    render(<QuizDetailPage quizId="quiz-1" />);
    fireEvent.click(await screen.findByRole("button", { name: /Sinh thêm câu \(AI\)/ }));

    expect(await screen.findByText("Sinh thêm câu hỏi bằng AI")).toBeInTheDocument();
    const textarea = await screen.findByLabelText("Văn bản nguồn");
    fireEvent.change(textarea, {
      target: { value: "Nội dung chuẩn hóa dữ liệu BCNF chi tiết. ".repeat(10) },
    });

    fireEvent.click(screen.getByRole("button", { name: /Tạo câu hỏi xem trước/ }));
    expect(await screen.findByDisplayValue("Dạng chuẩn BCNF yêu cầu điều kiện gì?")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Thêm 1 câu vào bộ đề/ }));
    await waitFor(() =>
      expect(api.confirmAppendQuestions).toHaveBeenCalledWith("quiz-1", {
        previewId: "preview-append-1",
        questions: [newQuestion],
      }),
    );
    expect(await screen.findByText("Dạng chuẩn BCNF yêu cầu điều kiện gì?")).toBeInTheDocument();
    expect(screen.getByText(/Đã thêm 1 câu hỏi mới vào bộ đề/)).toBeInTheDocument();
  });
});
