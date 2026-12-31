import { useEffect, useRef, useState, type MutableRefObject } from "react";
import { ChevronLeft, ChevronRight, LoaderCircle, Sparkles, ZoomIn, ZoomOut } from "lucide-react";
import { Button } from "@/components/ui/button";

interface PdfSelectionViewerProps {
  fileUrl: string;
  fileName: string;
  onAskSelection: (selectedText: string, pageNumber: number) => void;
  onPageChange?: (pageNumber: number) => void;
  capturePageImageRef?: MutableRefObject<(() => string | null) | null>;
}

interface FloatingAction {
  text: string;
  top: number;
  left: number;
}

type PdfJsModule = typeof import("pdfjs-dist");
type PdfJsDocument = Awaited<ReturnType<PdfJsModule["getDocument"]>["promise"]>;
type PdfJsLoadingTask = ReturnType<PdfJsModule["getDocument"]>;
type PdfJsTextLayer = InstanceType<PdfJsModule["TextLayer"]>;

const MIN_SCALE = 0.6;
const MAX_SCALE = 2.2;
const SCALE_STEP = 0.2;

export function PdfSelectionViewer({
  fileUrl,
  fileName,
  onAskSelection,
  onPageChange,
  capturePageImageRef,
}: PdfSelectionViewerProps) {
  const containerRef = useRef<HTMLDivElement>(null);
  const pageWrapperRef = useRef<HTMLDivElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const textLayerRef = useRef<HTMLDivElement>(null);
  const pdfDocRef = useRef<PdfJsDocument | null>(null);

  const [numPages, setNumPages] = useState(0);
  const [pageNumber, setPageNumber] = useState(1);
  const [pageInput, setPageInput] = useState("1");
  const [scale, setScale] = useState(1.1);
  const [loadingDoc, setLoadingDoc] = useState(true);
  const [renderingPage, setRenderingPage] = useState(false);
  const [error, setError] = useState("");
  const [floatingAction, setFloatingAction] = useState<FloatingAction | null>(null);

  useEffect(() => {
    setPageInput(String(pageNumber));
    onPageChange?.(pageNumber);
  }, [pageNumber, onPageChange]);

  useEffect(() => {
    if (!capturePageImageRef) return;
    capturePageImageRef.current = () => {
      const sourceCanvas = canvasRef.current;
      if (!sourceCanvas || sourceCanvas.width === 0 || sourceCanvas.height === 0) {
        return null;
      }
      try {
        const maxWidth = 1200;
        if (sourceCanvas.width <= maxWidth) {
          return sourceCanvas.toDataURL("image/jpeg", 0.78);
        }
        const ratio = maxWidth / sourceCanvas.width;
        const scaled = document.createElement("canvas");
        scaled.width = maxWidth;
        scaled.height = Math.round(sourceCanvas.height * ratio);
        const ctx = scaled.getContext("2d");
        if (!ctx) return null;
        ctx.fillStyle = "#ffffff";
        ctx.fillRect(0, 0, scaled.width, scaled.height);
        ctx.drawImage(sourceCanvas, 0, 0, scaled.width, scaled.height);
        return scaled.toDataURL("image/jpeg", 0.78);
      } catch {
        return null;
      }
    };
    return () => {
      capturePageImageRef.current = null;
    };
  }, [capturePageImageRef, numPages, pageNumber]);

  useEffect(() => {
    let cancelled = false;
    let loadingTask: PdfJsLoadingTask | null = null;

    async function loadPdf() {
      setLoadingDoc(true);
      setError("");
      setNumPages(0);
      setPageNumber(1);
      setFloatingAction(null);

      try {
        const [pdfjs, workerModule, response] = await Promise.all([
          import("pdfjs-dist"),
          import("pdfjs-dist/build/pdf.worker.min.mjs?url"),
          fetch(fileUrl, { credentials: "include" }),
        ]);

        if (!response.ok) {
          throw new Error(`Không thể tải tệp PDF (HTTP ${response.status}).`);
        }

        const data = await response.arrayBuffer();
        if (cancelled) return;

        pdfjs.GlobalWorkerOptions.workerSrc = workerModule.default;
        loadingTask = pdfjs.getDocument({ data });
        const doc = await loadingTask.promise;

        if (cancelled) {
          await loadingTask.destroy().catch(() => {});
          return;
        }

        pdfDocRef.current = doc;
        setNumPages(doc.numPages);
      } catch (cause) {
        if (!cancelled) {
          setError(cause instanceof Error ? cause.message : "Không thể hiển thị tệp PDF.");
        }
      } finally {
        if (!cancelled) {
          setLoadingDoc(false);
        }
      }
    }

    void loadPdf();

    return () => {
      cancelled = true;
      pdfDocRef.current = null;
      if (loadingTask) {
        void loadingTask.destroy().catch(() => {});
      }
    };
  }, [fileUrl]);

  useEffect(() => {
    const doc = pdfDocRef.current;
    if (!doc || numPages === 0) return;

    let cancelled = false;
    let renderTask: { promise: Promise<void>; cancel: () => void } | null = null;
    let textLayer: PdfJsTextLayer | null = null;

    async function renderCurrentPage() {
      const canvas = canvasRef.current;
      const textLayerDiv = textLayerRef.current;
      const pageWrapper = pageWrapperRef.current;
      if (!canvas || !textLayerDiv || !pageWrapper || !doc) return;

      setRenderingPage(true);
      setFloatingAction(null);

      try {
        const [pdfjs, page] = await Promise.all([
          import("pdfjs-dist"),
          doc.getPage(pageNumber),
        ]);
        if (cancelled) return;

        const dpr = Math.min(window.devicePixelRatio || 1, 2);
        const viewport = page.getViewport({ scale });
        const context = canvas.getContext("2d");
        if (!context) return;

        canvas.width = Math.floor(viewport.width * dpr);
        canvas.height = Math.floor(viewport.height * dpr);
        canvas.style.width = `${viewport.width}px`;
        canvas.style.height = `${viewport.height}px`;
        pageWrapper.style.width = `${viewport.width}px`;
        pageWrapper.style.height = `${viewport.height}px`;
        context.setTransform(dpr, 0, 0, dpr, 0, 0);

        renderTask = page.render({ canvas, canvasContext: context, viewport });
        await renderTask.promise;
        if (cancelled || !textLayerRef.current) return;

        const scaleFactor = viewport.scale ?? scale;
        const userUnit = viewport.userUnit ?? 1;
        textLayerDiv.innerHTML = "";
        textLayerDiv.style.width = `${viewport.width}px`;
        textLayerDiv.style.height = `${viewport.height}px`;
        textLayerDiv.style.setProperty("--scale-factor", String(scaleFactor));
        textLayerDiv.style.setProperty("--user-unit", String(userUnit));
        textLayerDiv.style.setProperty("--total-scale-factor", String(scaleFactor * userUnit));
        textLayerDiv.style.setProperty("--scale-round-x", "1px");
        textLayerDiv.style.setProperty("--scale-round-y", "1px");

        const textContent = await page.getTextContent();
        if (cancelled || !textLayerRef.current) return;

        textLayer = new pdfjs.TextLayer({
          textContentSource: textContent,
          container: textLayerDiv,
          viewport,
        });
        await textLayer.render();
      } catch (cause) {
        if (!cancelled && !(cause instanceof Error && cause.name === "RenderingCancelledException")) {
          setError("Không thể kết xuất trang PDF này.");
        }
      } finally {
        if (!cancelled) {
          setRenderingPage(false);
        }
      }
    }

    void renderCurrentPage();

    return () => {
      cancelled = true;
      try {
        renderTask?.cancel();
      } catch {
        // Ignore cancellation errors on unmount.
      }
      try {
        textLayer?.cancel();
      } catch {
        // Ignore cancellation errors on unmount.
      }
    };
  }, [numPages, pageNumber, scale]);

  useEffect(() => {
    const container = containerRef.current;
    if (!container) return;

    function handleMouseUp() {
      const target = containerRef.current;
      if (!target) return;

      const selection = window.getSelection();
      const selectedText = selection?.toString().trim() ?? "";
      if (!selection || selection.rangeCount === 0 || selectedText.length < 2) {
        setFloatingAction(null);
        return;
      }

      const range = selection.getRangeAt(0);
      if (!target.contains(range.commonAncestorContainer)) {
        setFloatingAction(null);
        return;
      }

      const rect = range.getBoundingClientRect();
      const containerRect = target.getBoundingClientRect();
      const top = Math.max(8, rect.top - containerRect.top + target.scrollTop - 44);
      const left = Math.min(
        Math.max(8, rect.left - containerRect.left + target.scrollLeft + rect.width / 2 - 48),
        Math.max(8, target.scrollWidth - 110),
      );
      setFloatingAction({ text: selectedText, top, left });
    }

    document.addEventListener("mouseup", handleMouseUp);
    return () => document.removeEventListener("mouseup", handleMouseUp);
  }, []);

  function commitPageInput() {
    const parsed = Number.parseInt(pageInput, 10);
    if (Number.isNaN(parsed)) {
      setPageInput(String(pageNumber));
      return;
    }
    const clamped = Math.min(Math.max(1, parsed), Math.max(1, numPages));
    setPageNumber(clamped);
    setPageInput(String(clamped));
  }

  return (
    <div className="flex flex-col overflow-hidden rounded-xl border bg-muted/30">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b bg-card px-3 py-2 text-xs">
        <div className="flex items-center gap-1.5">
          <Button
            type="button"
            variant="outline"
            size="icon"
            className="size-7"
            disabled={loadingDoc || pageNumber <= 1}
            aria-label="Trang trước"
            onClick={() => setPageNumber((current) => Math.max(1, current - 1))}
          >
            <ChevronLeft className="size-3.5" />
          </Button>
          <div className="flex items-center gap-1 text-muted-foreground">
            <span>Trang</span>
            <input
              aria-label="Số trang"
              value={pageInput}
              onChange={(event) => setPageInput(event.target.value)}
              onBlur={commitPageInput}
              onKeyDown={(event) => {
                if (event.key === "Enter") {
                  event.preventDefault();
                  commitPageInput();
                }
              }}
              className="h-7 w-12 rounded-md border bg-background px-1.5 text-center text-xs text-ink"
            />
            <span>/ {numPages || "—"}</span>
          </div>
          <Button
            type="button"
            variant="outline"
            size="icon"
            className="size-7"
            disabled={loadingDoc || pageNumber >= numPages}
            aria-label="Trang sau"
            onClick={() => setPageNumber((current) => Math.min(numPages, current + 1))}
          >
            <ChevronRight className="size-3.5" />
          </Button>
        </div>

        <p className="hidden text-muted-foreground sm:block">
          Bôi đen văn bản để bấm <span className="font-medium text-primary">Hỏi AI</span>
        </p>

        <div className="flex items-center gap-1">
          <Button
            type="button"
            variant="outline"
            size="icon"
            className="size-7"
            disabled={scale <= MIN_SCALE}
            aria-label="Thu nhỏ"
            onClick={() => setScale((current) => Math.max(MIN_SCALE, Number((current - SCALE_STEP).toFixed(1))))}
          >
            <ZoomOut className="size-3.5" />
          </Button>
          <span className="w-11 text-center font-medium text-ink">{Math.round(scale * 100)}%</span>
          <Button
            type="button"
            variant="outline"
            size="icon"
            className="size-7"
            disabled={scale >= MAX_SCALE}
            aria-label="Phóng to"
            onClick={() => setScale((current) => Math.min(MAX_SCALE, Number((current + SCALE_STEP).toFixed(1))))}
          >
            <ZoomIn className="size-3.5" />
          </Button>
        </div>
      </div>

      <div
        ref={containerRef}
        aria-label={`Xem trước tệp ${fileName}`}
        className="relative h-[60vh] overflow-auto bg-neutral-200/70 p-4 dark:bg-neutral-900"
      >
        {loadingDoc ? (
          <div className="flex h-full items-center justify-center gap-2 text-sm text-muted-foreground">
            <LoaderCircle className="size-4 animate-spin" /> Đang tải tệp PDF…
          </div>
        ) : error ? (
          <div className="flex h-full flex-col items-center justify-center gap-2 text-center text-sm text-destructive">
            <p role="alert">{error}</p>
          </div>
        ) : (
          <div className="mx-auto flex justify-center">
            <div ref={pageWrapperRef} className="relative bg-white shadow-md">
              <canvas ref={canvasRef} className="block" />
              <div ref={textLayerRef} className="pdf-text-layer" />
              {renderingPage && (
                <div className="pointer-events-none absolute right-2 top-2 rounded-full bg-card/90 p-1.5 shadow">
                  <LoaderCircle className="size-3.5 animate-spin text-primary" />
                </div>
              )}
            </div>
          </div>
        )}

        {floatingAction && (
          <button
            type="button"
            style={{ top: floatingAction.top, left: floatingAction.left }}
            onMouseDown={(event) => {
              event.preventDefault();
              event.stopPropagation();
            }}
            onClick={() => {
              const selected = floatingAction.text;
              setFloatingAction(null);
              window.getSelection()?.removeAllRanges();
              onAskSelection(selected, pageNumber);
            }}
            className="absolute z-20 inline-flex items-center gap-1.5 rounded-full bg-primary px-3 py-1.5 text-xs font-semibold text-primary-foreground shadow-lg transition hover:bg-primary/90"
          >
            <Sparkles className="size-3.5" />
            Hỏi AI
          </button>
        )}
      </div>
    </div>
  );
}
