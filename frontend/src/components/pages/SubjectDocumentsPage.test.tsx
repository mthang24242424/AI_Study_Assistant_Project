// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { SubjectDocumentsPage } from "@/components/pages/SubjectDocumentsPage";

const api = vi.hoisted(() => ({
  fetchSubject: vi.fn(),
  fetchSubjectDocuments: vi.fn(),
  uploadSubjectDocument: vi.fn(),
  importGoogleDriveDocuments: vi.fn(),
  fetchDocumentContent: vi.fn(),
  deleteDocument: vi.fn(),
  fetchSubjectQuizzes: vi.fn(),
  fetchGoogleDriveStatus: vi.fn(),
}));

vi.mock("@/lib/subject-api", () => ({ fetchSubject: api.fetchSubject }));
vi.mock("@/lib/quiz-api", () => ({ fetchSubjectQuizzes: api.fetchSubjectQuizzes }));
vi.mock("@/lib/google-drive-api", () => ({
  fetchGoogleDriveStatus: api.fetchGoogleDriveStatus,
  fetchGoogleDriveAuthUrl: vi.fn(),
  disconnectGoogleDrive: vi.fn(),
  fetchGoogleDrivePickerToken: vi.fn(),
  fetchGoogleDriveFiles: vi.fn().mockResolvedValue([]),
  openGoogleDrivePicker: vi.fn(),
}));
vi.mock("@/lib/document-api", () => ({
  fetchSubjectDocuments: api.fetchSubjectDocuments,
  uploadSubjectDocument: api.uploadSubjectDocument,
  importGoogleDriveDocuments: api.importGoogleDriveDocuments,
  fetchDocumentContent: api.fetchDocumentContent,
  getDocumentFileUrl: (id: string, download = false) =>
    `/api/documents/${id}/file${download ? "?download=true" : ""}`,
  askDocumentAi: vi.fn().mockResolvedValue({ answer: "Giải thích từ AI" }),
  deleteDocument: api.deleteDocument,
}));
vi.mock("@/components/pages/PdfSelectionViewer", () => ({
  PdfSelectionViewer: ({ fileUrl, fileName }: { fileUrl: string; fileName: string }) => (
    <div title={`Xem trước tệp ${fileName}`} data-file-url={fileUrl} />
  ),
}));
vi.mock("@tanstack/react-router", () => ({
  Link: ({ to, children, ...props }: { to: string; children: ReactNode }) => <a href={to} {...props}>{children}</a>,
}));
vi.mock("@/components/layout/PageLayout", () => ({
  PageLayout: ({ title, description, action, children }: { title: string; description: string; action: ReactNode; children: ReactNode }) => <main><header><h1>{title}</h1><p>{description}</p>{action}</header>{children}</main>,
  SectionCard: ({ children }: { children: ReactNode }) => <section>{children}</section>,
  StatCard: ({ label, value }: { label: string; value: string }) => <div>{label}: {value}</div>,
}));

const subject = {
  id: "subject-1", name: "Sinh học", description: "Ôn tập sinh học", document_count: 0,
  quiz_count: 2, created_at: "2026-12-01T00:00:00Z", updated_at: "2026-12-01T00:00:00Z",
};
const document = {
  id: "document-1", subject_id: "subject-1", title: "Chương tế bào", file_name: "cells.pdf",
  file_type: "PDF" as const, file_size: 2048, storage_provider: "LOCAL" as const,
  created_at: "2026-12-02T00:00:00Z", updated_at: "2026-12-02T00:00:00Z",
};

function makeUploadError(status: number, code: string, message: string) {
  return Object.assign(new Error(message), {
    isAxiosError: true,
    response: { status, data: { status, code, message } },
  });
}

describe("SubjectDocumentsPage", () => {
  beforeEach(() => {
    api.fetchSubject.mockResolvedValue(subject);
    api.fetchSubjectDocuments.mockResolvedValue([]);
    api.uploadSubjectDocument.mockResolvedValue(document);
    api.fetchDocumentContent.mockResolvedValue("Nội dung trích xuất từ PDF");
    api.deleteDocument.mockResolvedValue(undefined);
    api.fetchSubjectQuizzes.mockResolvedValue({ content: [], page: 0, size: 10, totalElements: 0, totalPages: 0 });
    api.fetchGoogleDriveStatus.mockResolvedValue({
      configured: false,
      connected: false,
      google_email: null,
      picker_enabled: false,
      client_id: null,
      api_key: null,
      app_id: null,
      folder_id: null,
    });
  });

  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("shows the subject and document metadata after loading", async () => {
    api.fetchSubjectDocuments.mockResolvedValue([document]);

    render(<SubjectDocumentsPage subjectId="subject-1" />);

    expect(await screen.findByRole("heading", { name: "Sinh học" })).toBeInTheDocument();
    expect(screen.getByText("cells.pdf")).toBeInTheDocument();
    expect(screen.getByText("PDF")).toBeInTheDocument();
    expect(screen.getByText("2.0 KB")).toBeInTheDocument();
  });

  it("uploads a PDF and refreshes the document list", async () => {
    api.fetchSubjectDocuments.mockResolvedValueOnce([]).mockResolvedValue([document]);
    render(<SubjectDocumentsPage subjectId="subject-1" />);
    await screen.findByText("Chưa có tài liệu");
    const file = new File(["%PDF-1.7"], "cells.pdf", { type: "application/pdf" });
    Object.defineProperty(file, "size", { value: 50 * 1024 * 1024 });

    fireEvent.change(screen.getByLabelText("Chọn tệp PDF, TXT hoặc ảnh"), { target: { files: [file] } });

    expect(await screen.findByText("cells.pdf")).toBeInTheDocument();
    expect(api.uploadSubjectDocument).toHaveBeenCalledWith("subject-1", file);
    expect(api.fetchSubjectDocuments).toHaveBeenCalledTimes(2);
  });

  it.each([
    [413, "FILE_TOO_LARGE", "Tệp vượt quá 50 MB. Hãy chọn tệp nhỏ hơn."],
    [415, "UNSUPPORTED_FILE_TYPE", "Tệp không đúng định dạng. Chỉ chấp nhận PDF, TXT hoặc ảnh PNG/JPG/WEBP hợp lệ."],
    [422, "NO_EXTRACTABLE_TEXT", "PDF không có lớp văn bản để trích xuất."],
  ])("shows a clear upload error for HTTP %s", async (status, code, message) => {
    api.uploadSubjectDocument.mockRejectedValue(makeUploadError(status, code, message));
    render(<SubjectDocumentsPage subjectId="subject-1" />);
    await screen.findByText("Chưa có tài liệu");
    const file = new File(["invalid"], "bad.pdf", { type: "application/pdf" });

    fireEvent.change(screen.getByLabelText("Chọn tệp PDF, TXT hoặc ảnh"), { target: { files: [file] } });

    expect(await screen.findByRole("alert")).toHaveTextContent(message);
  });

  it("rejects unsupported extensions and files larger than 50 MB before uploading", async () => {
    render(<SubjectDocumentsPage subjectId="subject-1" />);
    await screen.findByText("Chưa có tài liệu");

    const docxFile = new File(["docx"], "notes.docx", {
      type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    });
    fireEvent.change(screen.getByLabelText("Chọn tệp PDF, TXT hoặc ảnh"), {
      target: { files: [docxFile] },
    });
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Chỉ chấp nhận tệp PDF, TXT hoặc ảnh PNG/JPG/WEBP hợp lệ.",
    );
    expect(api.uploadSubjectDocument).not.toHaveBeenCalled();

    const oversizedFile = new File(["%PDF-1.7"], "large.pdf", { type: "application/pdf" });
    Object.defineProperty(oversizedFile, "size", { value: 51 * 1024 * 1024 });
    fireEvent.change(screen.getByLabelText("Chọn tệp PDF, TXT hoặc ảnh"), {
      target: { files: [oversizedFile] },
    });
    expect(await screen.findByRole("alert")).toHaveTextContent(/vượt quá giới hạn 50 MB/);
    expect(api.uploadSubjectDocument).not.toHaveBeenCalled();
  });

  it("opens extracted content and confirms document deletion", async () => {
    api.fetchSubjectDocuments.mockResolvedValue([document]);
    render(<SubjectDocumentsPage subjectId="subject-1" />);
    await screen.findByText("cells.pdf");

    fireEvent.click(screen.getByRole("button", { name: "Xem nội dung Chương tế bào" }));
    expect(await screen.findByTitle("Xem trước tệp cells.pdf")).toHaveAttribute(
      "data-file-url",
      "/api/documents/document-1/file",
    );
    expect(screen.getByRole("link", { name: "Tải file gốc" })).toHaveAttribute(
      "href",
      "/api/documents/document-1/file?download=true",
    );
    expect(screen.queryByRole("button", { name: "Nội dung trích xuất" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Close" }));

    fireEvent.click(screen.getByRole("button", { name: "Xóa Chương tế bào" }));
    expect(await screen.findByRole("alertdialog")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Xóa tài liệu" }));

    await waitFor(() => expect(api.deleteDocument).toHaveBeenCalledWith("document-1"));
    expect(api.fetchSubjectDocuments).toHaveBeenCalledTimes(2);
  });
});
