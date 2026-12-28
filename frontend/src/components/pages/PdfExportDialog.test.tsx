// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { PdfExportDialog } from "@/components/pages/PdfExportDialog";
import type { PdfExportPayload, QuizDetail } from "@/types/quiz";

const api = vi.hoisted(() => ({
  exportQuizPdf:
    vi.fn<(id: string, payload: PdfExportPayload, signal?: AbortSignal) => Promise<Blob>>(),
}));

vi.mock("@/lib/quiz-api", () => ({
  exportQuizPdf: api.exportQuizPdf,
}));

const sampleQuiz: QuizDetail = {
  id: "quiz-1",
  subjectId: "subject-1",
  subjectName: "Sinh học 10",
  title: "Ôn tập Sinh học",
  difficulty: "MEDIUM",
  questionCount: 2,
  createdAt: "2026-12-10T08:00:00Z",
  updatedAt: "2026-12-10T08:00:00Z",
  attemptCount: 1,
  averageScore: 8,
  questions: [
    {
      id: "q-1",
      question_text: "Câu hỏi đầu tiên?",
      options: { A: "Một", B: "Hai", C: "Ba", D: "Bốn" },
      correct_answer: "A",
      explanation: "Giải thích câu 1",
      source_reference: "Bài 1",
      order_index: 1,
    },
    {
      id: "q-2",
      question_text: "Câu hỏi thứ hai?",
      options: { A: "Đỏ", B: "Xanh", C: "Vàng", D: "Tím" },
      correct_answer: "C",
      explanation: "Giải thích câu 2",
      source_reference: "Bài 2",
      order_index: 2,
    },
  ],
};

function setRichField(element: HTMLElement, html: string) {
  element.innerHTML = html;
  fireEvent.input(element);
}

describe("PdfExportDialog", () => {
  const createObjectURL = vi.fn(() => "blob:mock-pdf");
  const revokeObjectURL = vi.fn();

  beforeEach(() => {
    api.exportQuizPdf.mockResolvedValue(new Blob(["%PDF-1.4"], { type: "application/pdf" }));
    Object.defineProperty(URL, "createObjectURL", { configurable: true, writable: true, value: createObjectURL });
    Object.defineProperty(URL, "revokeObjectURL", { configurable: true, writable: true, value: revokeObjectURL });
  });

  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("opens on template picker, applies THPT official template with exam code, edits inline and renders real PDF", async () => {
    render(
      <PdfExportDialog quiz={sampleQuiz} initialMode="blank" open onOpenChange={() => {}} />,
    );

    expect(await screen.findByText("Chọn mẫu trình bày đề PDF")).toBeInTheDocument();
    expect(api.exportQuizPdf).not.toHaveBeenCalled();

    fireEvent.click(screen.getByRole("button", { name: /Đề thi THPT có Mã đề/ }));

    const orgBox = await screen.findByRole("textbox", { name: "Sửa tên cơ quan / Sở GD&ĐT" });
    expect(screen.getByTestId("pdf-page-count-badge")).toHaveTextContent("Khổ A4 · 1 trang");
    expect(document.querySelector('[data-pdf-page="1"]')).toBeInTheDocument();
    expect(screen.getAllByText("Trang 1 / 1").length).toBeGreaterThanOrEqual(1);
    setRichField(orgBox, "<b>UBND TỈNH ĐỒNG NAI</b><br><b>SỞ GIÁO DỤC VÀ ĐÀO TẠO</b>");
    setRichField(screen.getByRole("textbox", { name: "Sửa mã đề" }), "Mã đề: 1135");
    setRichField(
      screen.getByRole("textbox", { name: "Sửa nội dung câu 1" }),
      "Phản ứng tạo <b>CO<sub>2</sub></b>?",
    );

    fireEvent.click(screen.getByRole("button", { name: "Bản PDF thực tế" }));

    expect(await screen.findByTitle("Xem trước file PDF")).toHaveAttribute(
      "data",
      "blob:mock-pdf#toolbar=1&navpanes=0&view=FitH",
    );
    expect(api.exportQuizPdf).toHaveBeenCalledTimes(1);
    const payload = api.exportQuizPdf.mock.calls[0][1];
    expect(payload.headerStyle).toBe("OFFICIAL");
    expect(payload.accentTheme).toBe("MONOCHROME");
    expect(payload.examHeader?.leftBadgeStyle).toBe("UNDERLINE");
    expect(payload.examHeader?.studentInfoStyle).toBe("PLAIN_EXAM");
    expect(payload.examHeader?.examCode).toBe("Mã đề: 1135");
    expect(payload.examHeader?.leftOrg).toContain("UBND TỈNH ĐỒNG NAI");
    expect(payload.questions?.[0].content).toBe("Phản ứng tạo <b>CO<sub>2</sub></b>?");
  });

  it("applies school score table template without PHIẾU wording", async () => {
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    render(
      <PdfExportDialog quiz={sampleQuiz} initialMode="blank" open onOpenChange={() => {}} />,
    );
    fireEvent.click(await screen.findByRole("button", { name: /Đề kiểm tra có Bảng điểm & Lời phê/ }));

    expect(await screen.findByRole("textbox", { name: "Sửa tiêu đề cột điểm" })).toHaveTextContent(
      "Điểm",
    );
    expect(screen.getByRole("textbox", { name: "Sửa tiêu đề cột nhận xét" })).toHaveTextContent(
      "Nhận xét của giáo viên",
    );
    expect(document.body.textContent ?? "").not.toMatch(/PHIẾU/i);

    fireEvent.click(screen.getByRole("button", { name: /Tải file PDF/ }));
    await waitFor(() => expect(clickSpy).toHaveBeenCalled());
    const payload = api.exportQuizPdf.mock.calls[0][1];
    expect(payload.headerStyle).toBe("SCHOOL_FORM");
    expect(payload.examHeader?.studentInfoStyle).toBe("SCORE_TABLE");
    expect(payload.examHeader?.scoreLeftHeader).toBe("Họ và tên, lớp");
    expect(payload.examHeader?.scoreMidHeader).toBe("Điểm");
    expect(payload.examHeader?.scoreRightHeader).toBe("Nhận xét của giáo viên");
    expect(payload.title).not.toMatch(/PHIẾU/i);
    expect(payload.headerKicker).not.toMatch(/PHIẾU/i);

    clickSpy.mockRestore();
  });

  it("applies Word formatting toolbar options and independent per-line alignment", async () => {
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    render(
      <PdfExportDialog quiz={sampleQuiz} initialMode="blank" open onOpenChange={() => {}} />,
    );
    fireEvent.click(await screen.findByRole("button", { name: /Đề ôn tập Hiện đại/ }));
    const titleBox = await screen.findByRole("textbox", { name: "Sửa tiêu đề trực tiếp" });

    fireEvent.change(screen.getByLabelText("Cỡ chữ Word"), { target: { value: "12" } });
    fireEvent.change(screen.getByLabelText("Giãn dòng"), { target: { value: "1.5" } });
    fireEvent.focus(titleBox);
    fireEvent.click(screen.getByRole("button", { name: "Căn giữa" }));

    fireEvent.focus(screen.getByRole("textbox", { name: "Sửa dòng thông tin thí sinh trực tiếp" }));
    fireEvent.click(screen.getByRole("button", { name: "Căn phải" }));

    fireEvent.focus(screen.getByRole("textbox", { name: "Sửa nội dung câu 1" }));
    fireEvent.click(screen.getByRole("button", { name: "Căn giữa" }));

    fireEvent.change(screen.getByLabelText("Kiểu đầu đề"), { target: { value: "UNDERLINE" } });
    fireEvent.change(screen.getByLabelText("Lề trang"), { target: { value: "NARROW" } });
    fireEvent.click(screen.getByRole("button", { name: "Đậm câu hỏi" }));
    fireEvent.click(screen.getByRole("button", { name: "Đường kẻ câu" }));

    fireEvent.click(screen.getByRole("button", { name: /Tải file PDF/ }));

    await waitFor(() => expect(clickSpy).toHaveBeenCalled());
    const payload = api.exportQuizPdf.mock.calls[0][1];
    expect(payload.richText).toBe(true);
    expect(payload.bodyFontSize).toBe(12);
    expect(payload.lineSpacing).toBe(1.5);
    expect(payload.titleAlign).toBe("CENTER");
    expect(payload.headerKickerAlign).toBe("LEFT");
    expect(payload.subtitleAlign).toBe("LEFT");
    expect(payload.metaAlign).toBe("LEFT");
    expect(payload.studentInfoAlign).toBe("RIGHT");
    expect(payload.questions?.[0].align).toBe("CENTER");
    expect(payload.questions?.[1].align).toBe("LEFT");
    expect(payload.headerStyle).toBe("UNDERLINE");
    expect(payload.pageMargin).toBe("NARROW");
    expect(payload.boldQuestions).toBe(false);
    expect(payload.showQuestionDivider).toBe(false);

    clickSpy.mockRestore();
  });

  it("switches template mid-editing via Đổi mẫu while preserving edited questions", async () => {
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    render(
      <PdfExportDialog quiz={sampleQuiz} initialMode="blank" open onOpenChange={() => {}} />,
    );
    fireEvent.click(await screen.findByRole("button", { name: /Đề ôn tập Hiện đại/ }));
    const q1 = await screen.findByRole("textbox", { name: "Sửa nội dung câu 1" });
    setRichField(q1, "Nội dung câu hỏi đã chỉnh sửa");

    fireEvent.click(screen.getByRole("button", { name: /Đổi mẫu:/ }));
    expect(await screen.findByText("Chọn mẫu trình bày đề PDF")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Đề kiểm tra Học kỳ/ }));

    fireEvent.click(await screen.findByRole("button", { name: /Tải file PDF/ }));
    await waitFor(() => expect(clickSpy).toHaveBeenCalled());
    const payload = api.exportQuizPdf.mock.calls[0][1];
    expect(payload.headerStyle).toBe("OFFICIAL");
    expect(payload.examHeader?.leftBadgeStyle).toBe("BOXED");
    expect(payload.questions?.[0].content).toBe("Nội dung câu hỏi đã chỉnh sửa");

    clickSpy.mockRestore();
  });

  it("filters, reorders, edits questions inline in sidebar and downloads with custom filename", async () => {
    const clickSpy = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    render(
      <PdfExportDialog quiz={sampleQuiz} initialMode="blank" open onOpenChange={() => {}} />,
    );
    fireEvent.click(await screen.findByRole("button", { name: /Đề ôn tập Hiện đại/ }));
    await screen.findByRole("textbox", { name: "Sửa tiêu đề trực tiếp" });

    fireEvent.change(screen.getByLabelText("Tên tệp tải về"), {
      target: { value: "de-sinh-tuy-chinh" },
    });

    const questionsTab = screen.getByRole("tab", { name: /Câu hỏi/ });
    fireEvent.mouseDown(questionsTab, { button: 0 });
    fireEvent.click(questionsTab);

    fireEvent.click(await screen.findByRole("button", { name: "Di chuyển câu 2 lên" }));
    fireEvent.click(screen.getByRole("button", { name: "Chỉnh sửa câu 1" }));
    fireEvent.change(screen.getByLabelText("Nội dung câu hỏi"), {
      target: { value: "Câu hỏi đã sửa để xuất PDF" },
    });
    fireEvent.click(screen.getByLabelText("Chọn câu 2"));

    const anchorAppendSpy = vi.spyOn(document.body, "appendChild");
    fireEvent.click(screen.getByRole("button", { name: /Tải file PDF/ }));

    await waitFor(() => expect(clickSpy).toHaveBeenCalled());
    const payload = api.exportQuizPdf.mock.calls[0][1];
    expect(payload.questions).toHaveLength(1);
    expect(payload.questions?.[0].content).toBe("Câu hỏi đã sửa để xuất PDF");
    expect(payload.durationMinutes).toBe(1);

    const appendedAnchor = anchorAppendSpy.mock.calls
      .map((args) => args[0])
      .find((node): node is HTMLAnchorElement => node instanceof HTMLAnchorElement);
    expect(appendedAnchor?.download).toBe("de-sinh-tuy-chinh.pdf");

    clickSpy.mockRestore();
    anchorAppendSpy.mockRestore();
  });
});
