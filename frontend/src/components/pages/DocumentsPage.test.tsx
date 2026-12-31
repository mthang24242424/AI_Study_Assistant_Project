// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { DocumentsPage } from "@/components/pages/DocumentsPage";

const api = vi.hoisted(() => ({
  fetchSubjects: vi.fn(),
  createSubject: vi.fn(),
  fetchSubjectDocuments: vi.fn(),
  uploadSubjectDocument: vi.fn(),
  importGoogleDriveDocuments: vi.fn(),
  fetchDocumentContent: vi.fn(),
  deleteDocument: vi.fn(),
  detectSubjectFromFile: vi.fn(),
  fetchGoogleDriveStatus: vi.fn(),
}));

vi.mock("@/lib/subject-api", () => ({
  fetchSubjects: api.fetchSubjects,
  createSubject: api.createSubject,
  deleteSubject: vi.fn(),
}));

vi.mock("@/lib/subject-detect", () => ({
  detectSubjectFromFile: api.detectSubjectFromFile,
}));

vi.mock("@/lib/google-drive-api", () => ({
  fetchGoogleDriveStatus: api.fetchGoogleDriveStatus,
  fetchGoogleDriveAuthUrl: vi.fn().mockResolvedValue("https://accounts.google.com/o/oauth2/v2/auth"),
  disconnectGoogleDrive: vi.fn().mockResolvedValue(undefined),
  fetchGoogleDrivePickerToken: vi.fn().mockResolvedValue({ access_token: "token", expires_at: "2026-12-30T00:00:00Z" }),
  fetchGoogleDriveFiles: vi.fn().mockResolvedValue([]),
  openGoogleDrivePicker: vi.fn().mockResolvedValue([]),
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
  PdfSelectionViewer: ({
    fileUrl,
    fileName,
    onAskSelection,
  }: {
    fileUrl: string;
    fileName: string;
    onAskSelection: (text: string, page: number) => void;
  }) => (
    <div title={`Xem trước tệp ${fileName}`} data-file-url={fileUrl}>
      <button type="button" onClick={() => onAskSelection("Đoạn bôi đen thử", 2)}>
        Giả lập hỏi AI từ PDF
      </button>
    </div>
  ),
}));

vi.mock("@tanstack/react-router", () => ({
  Link: ({
    to,
    search,
    children,
    ...props
  }: {
    to: string;
    search?: Record<string, string>;
    children: ReactNode;
  }) => {
    const query = search ? `?${new URLSearchParams(search).toString()}` : "";
    return (
      <a href={`${to}${query}`} {...props}>
        {children}
      </a>
    );
  },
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
  SectionCard: ({ children }: { children: ReactNode }) => <section>{children}</section>,
  StatCard: ({ label, value }: { label: string; value: string }) => (
    <div>
      {label}: {value}
    </div>
  ),
}));

const subject = {
  id: "subject-1",
  name: "Cơ sở dữ liệu",
  description: "SQL và thiết kế lược đồ",
  document_count: 1,
  quiz_count: 0,
  created_at: "2026-12-01T00:00:00Z",
  updated_at: "2026-12-01T00:00:00Z",
};

const doc = {
  id: "doc-1",
  subject_id: "subject-1",
  title: "Chuẩn hóa CSDL",
  file_name: "chuan-hoa.pdf",
  file_type: "PDF" as const,
  file_size: 4096,
  storage_provider: "LOCAL" as const,
  created_at: "2026-12-02T00:00:00Z",
  updated_at: "2026-12-02T00:00:00Z",
};

describe("DocumentsPage", () => {
  beforeEach(() => {
    api.fetchSubjects.mockResolvedValue([subject]);
    api.fetchSubjectDocuments.mockResolvedValue([doc]);
    api.uploadSubjectDocument.mockResolvedValue(doc);
    api.fetchDocumentContent.mockResolvedValue("Nội dung chuẩn 1NF, 2NF, 3NF");
    api.deleteDocument.mockResolvedValue(undefined);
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
    api.detectSubjectFromFile.mockResolvedValue({
      detection: {
        matched_subject_id: "subject-1",
        suggested_subject_name: "Cơ sở dữ liệu",
        field: "Công nghệ thông tin",
        confidence: "HIGH",
        source: "KEYWORD",
        reason: "Khớp môn Cơ sở dữ liệu",
      },
    });
  });

  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
  });

  it("renders real documents and links each row to AI quiz generation", async () => {
    render(<DocumentsPage />);

    expect(await screen.findByText("chuan-hoa.pdf")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Cơ sở dữ liệu" })).toHaveAttribute(
      "href",
      "/subjects/$id",
    );
    const aiLinks = screen.getAllByRole("link", { name: /Tạo đề AI$/i });
    expect(
      aiLinks.some((link) => link.getAttribute("href") === "/quiz-generator?subjectId=subject-1&documentId=doc-1"),
    ).toBe(true);
  });

  it("filters documents by search query", async () => {
    render(<DocumentsPage />);
    await screen.findByText("chuan-hoa.pdf");

    fireEvent.change(screen.getByLabelText("Tìm tài liệu"), {
      target: { value: "không tồn tại" },
    });

    expect(screen.getByText("Không tìm thấy tài liệu phù hợp")).toBeInTheDocument();
  });

  it("uploads a file through the upload dialog and shows AI shortcut", async () => {
    api.fetchSubjectDocuments.mockResolvedValueOnce([]).mockResolvedValue([doc]);
    render(<DocumentsPage />);
    await screen.findByText("Chưa có tài liệu nào được tải lên");

    fireEvent.click(screen.getByRole("button", { name: "Tải tài liệu" }));
    const file = new File(["%PDF-1.7"], "chuan-hoa.pdf", { type: "application/pdf" });
    Object.defineProperty(file, "size", { value: 50 * 1024 * 1024 });
    fireEvent.change(screen.getByLabelText("Chọn tệp PDF, TXT hoặc ảnh"), {
      target: { files: [file] },
    });
    await screen.findByText(/Nhận diện: Cơ sở dữ liệu/);
    fireEvent.click(screen.getByRole("button", { name: "Tải lên" }));

    await waitFor(() =>
      expect(api.uploadSubjectDocument).toHaveBeenCalledWith(
        "subject-1",
        file,
        expect.objectContaining({ storage: "LOCAL" }),
      ),
    );
    expect(await screen.findByText(/Đã tải lên “Chuẩn hóa CSDL”/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Tạo đề AI từ tài liệu này/ })).toHaveAttribute(
      "href",
      "/quiz-generator?subjectId=subject-1&documentId=doc-1",
    );
  });

  it("rejects unsupported files and files exceeding 50 MB in the upload dialog", async () => {
    render(<DocumentsPage />);
    await screen.findByText("chuan-hoa.pdf");

    fireEvent.click(screen.getByRole("button", { name: "Tải tài liệu" }));
    const docxFile = new File(["docx"], "bai-giang.docx", {
      type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    });
    fireEvent.change(screen.getByLabelText("Chọn tệp PDF, TXT hoặc ảnh"), {
      target: { files: [docxFile] },
    });
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Chỉ chấp nhận tệp PDF, TXT hoặc ảnh PNG/JPG/WEBP hợp lệ.",
    );
    fireEvent.click(screen.getByRole("button", { name: "Tải lên" }));
    expect(api.uploadSubjectDocument).not.toHaveBeenCalled();

    const oversizedFile = new File(["%PDF-1.7"], "qua-lon.pdf", { type: "application/pdf" });
    Object.defineProperty(oversizedFile, "size", { value: 51 * 1024 * 1024 });
    fireEvent.change(screen.getByLabelText("Chọn tệp PDF, TXT hoặc ảnh"), {
      target: { files: [oversizedFile] },
    });
    expect(await screen.findByRole("alert")).toHaveTextContent(/vượt quá giới hạn 50 MB/);
    fireEvent.click(screen.getByRole("button", { name: "Tải lên" }));
    expect(api.uploadSubjectDocument).not.toHaveBeenCalled();
  });

  it("previews content and deletes a document", async () => {
    render(<DocumentsPage />);
    await screen.findByText("chuan-hoa.pdf");

    fireEvent.click(screen.getByRole("button", { name: "Xem nội dung Chuẩn hóa CSDL" }));
    expect(await screen.findByTitle("Xem trước tệp chuan-hoa.pdf")).toHaveAttribute(
      "data-file-url",
      "/api/documents/doc-1/file",
    );
    expect(screen.getByRole("link", { name: "Tải file gốc" })).toHaveAttribute(
      "href",
      "/api/documents/doc-1/file?download=true",
    );
    fireEvent.click(screen.getByRole("button", { name: "Giả lập hỏi AI từ PDF" }));
    expect(await screen.findByText(/Đoạn đang chọn \(trang 2\)/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Nội dung trích xuất" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Close" }));

    fireEvent.click(screen.getByRole("button", { name: "Xóa Chuẩn hóa CSDL" }));
    fireEvent.click(screen.getByRole("button", { name: "Xóa tài liệu" }));

    await waitFor(() => expect(api.deleteDocument).toHaveBeenCalledWith("doc-1"));
  });
});
