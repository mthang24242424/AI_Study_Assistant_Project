// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { useState, type ReactNode } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { DocumentPreviewDialog } from "@/components/pages/DocumentPreviewDialog";

const destroyLoadingTask = vi.fn().mockResolvedValue(undefined);
const cancelRender = vi.fn();
const cancelTextLayer = vi.fn();

vi.mock("@tanstack/react-router", () => ({
  Link: ({ to, children, ...props }: { to: string; children: ReactNode }) => (
    <a href={to} {...props}>
      {children}
    </a>
  ),
}));

vi.mock("pdfjs-dist/build/pdf.worker.min.mjs?url", () => ({
  default: "/assets/pdf.worker.min.mjs",
}));

vi.mock("pdfjs-dist", () => ({
  GlobalWorkerOptions: { workerSrc: "" },
  getDocument: () => ({
    promise: Promise.resolve({
      numPages: 1,
      getPage: () =>
        Promise.resolve({
          getViewport: ({ scale }: { scale: number }) => ({
            width: 500 * scale,
            height: 700 * scale,
            scale,
            userUnit: 1,
          }),
          render: () => ({ promise: Promise.resolve(), cancel: cancelRender }),
          getTextContent: () => Promise.resolve({ items: [] }),
        }),
    }),
    destroy: destroyLoadingTask,
  }),
  TextLayer: class {
    render() {
      return Promise.resolve();
    }
    cancel() {
      cancelTextLayer();
    }
  },
}));

const sampleDoc = {
  id: "doc-drive-1",
  subject_id: "sub-1",
  title: "BTVN_SS6",
  file_name: "BTVN_SS6.pdf",
  file_type: "PDF" as const,
  file_size: 12000,
  storage_provider: "GOOGLE_DRIVE" as const,
  drive_file_id: "abc",
  drive_web_view_link: "https://drive.google.com/file/d/abc/view",
  created_at: "2026-12-29T00:00:00Z",
  updated_at: "2026-12-29T00:00:00Z",
};

function Harness() {
  const [open, setOpen] = useState(true);
  return (
    <div>
      <button type="button" onClick={() => setOpen(true)}>
        Mở lại
      </button>
      <DocumentPreviewDialog
        open={open}
        onOpenChange={setOpen}
        previewing={sampleDoc}
        content=""
        contentLoading={false}
        contentError=""
      />
    </div>
  );
}

describe("DocumentPreviewDialog with PdfSelectionViewer", () => {
  afterEach(() => {
    cleanup();
    vi.clearAllMocks();
    vi.unstubAllGlobals();
  });

  it("closes cleanly via the X button without rendering inline style tags or throwing", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        status: 200,
        arrayBuffer: () => Promise.resolve(new Uint8Array([37, 80, 68, 70]).buffer),
      }),
    );

    const { container } = render(<Harness />);
    expect(await screen.findByText("BTVN_SS6")).toBeInTheDocument();
    expect(document.body.querySelector("[role='dialog'] style")).toBeNull();

    await waitFor(() => expect(screen.getByText("/ 1")).toBeInTheDocument());

    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(destroyLoadingTask).toHaveBeenCalled();
    expect(container).toBeInTheDocument();
  });
});
