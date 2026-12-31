import { useEffect, useRef, useState } from "react";
import {
  Cloud,
  Download,
  ExternalLink,
  LoaderCircle,
  MessageSquareText,
  RotateCcw,
  Sparkles,
  ZoomIn,
  ZoomOut,
} from "lucide-react";
import { Link } from "@tanstack/react-router";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { DocumentAiChatPanel } from "@/components/pages/DocumentAiChatPanel";
import { PdfSelectionViewer } from "@/components/pages/PdfSelectionViewer";
import { getDocumentFileUrl } from "@/lib/document-api";
import { isImageFileType } from "@/lib/document-helpers";
import type { StudyDocument } from "@/types/document";

export function DocumentPreviewDialog({
  open,
  onOpenChange,
  previewing,
  content,
  contentLoading,
  contentError,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  previewing: (StudyDocument & { subject_name?: string }) | null;
  content: string;
  contentLoading: boolean;
  contentError: string;
}) {
  const [chatOpen, setChatOpen] = useState(false);
  const [selectedText, setSelectedText] = useState("");
  const [selectedPage, setSelectedPage] = useState<number | null>(null);
  const [currentPdfPage, setCurrentPdfPage] = useState<number>(1);
  const [imageZoom, setImageZoom] = useState<number>(1);
  const [textFloatingAsk, setTextFloatingAsk] = useState<{ text: string; top: number; left: number } | null>(null);
  const textContainerRef = useRef<HTMLDivElement>(null);
  const capturePageImageRef = useRef<(() => string | null) | null>(null);
  const isPdf = previewing?.file_type === "PDF";
  const isImg = isImageFileType(previewing?.file_type);
  const isDrive = previewing?.storage_provider === "GOOGLE_DRIVE";

  useEffect(() => {
    if (open) {
      setChatOpen(isImg);
      setSelectedText("");
      setSelectedPage(null);
      setCurrentPdfPage(1);
      setImageZoom(1);
      setTextFloatingAsk(null);
    }
  }, [open, previewing?.id, isImg]);

  function handleAskSelection(text: string, pageNumber: number | null) {
    setSelectedText(text);
    setSelectedPage(pageNumber);
    setChatOpen(true);
  }

  useEffect(() => {
    const container = textContainerRef.current;
    if (!container) return;
    function handleTextMouseUp() {
      const target = textContainerRef.current;
      if (!target) return;
      const selection = window.getSelection();
      const picked = selection?.toString().trim() ?? "";
      if (!selection || selection.rangeCount === 0 || picked.length < 2) {
        setTextFloatingAsk(null);
        return;
      }
      const range = selection.getRangeAt(0);
      if (!target.contains(range.commonAncestorContainer)) {
        setTextFloatingAsk(null);
        return;
      }
      const rect = range.getBoundingClientRect();
      const containerRect = target.getBoundingClientRect();
      setTextFloatingAsk({
        text: picked,
        top: Math.max(8, rect.top - containerRect.top + target.scrollTop - 40),
        left: Math.max(8, rect.left - containerRect.left + target.scrollLeft + rect.width / 2 - 44),
      });
    }
    container.addEventListener("mouseup", handleTextMouseUp);
    return () => container.removeEventListener("mouseup", handleTextMouseUp);
  }, [open, contentLoading, contentError, content]);

  const fileUrl = previewing ? getDocumentFileUrl(previewing.id) : "";
  const downloadUrl = previewing ? getDocumentFileUrl(previewing.id, true) : "";

  const renderTextView = () =>
    contentLoading ? (
      <div className="flex items-center gap-2 py-8 text-sm text-muted-foreground">
        <LoaderCircle className="size-4 animate-spin" /> Đang tải nội dung…
      </div>
    ) : contentError ? (
      <p role="alert" className="text-sm text-destructive">
        {contentError}
      </p>
    ) : (
      <div ref={textContainerRef} className="relative">
        <pre className="h-[60vh] overflow-auto whitespace-pre-wrap break-words rounded-xl bg-muted/50 p-4 text-sm leading-6 text-ink">
          {content}
        </pre>
        {textFloatingAsk && (
          <button
            type="button"
            style={{ top: textFloatingAsk.top, left: textFloatingAsk.left }}
            onMouseDown={(event) => {
              event.preventDefault();
              event.stopPropagation();
            }}
            onClick={() => {
              const picked = textFloatingAsk.text;
              setTextFloatingAsk(null);
              window.getSelection()?.removeAllRanges();
              handleAskSelection(picked, null);
            }}
            className="absolute z-20 inline-flex items-center gap-1.5 rounded-full bg-primary px-3 py-1.5 text-xs font-semibold text-primary-foreground shadow-lg transition hover:bg-primary/90"
          >
            <Sparkles className="size-3.5" />
            Hỏi AI
          </button>
        )}
      </div>
    );

  const renderImageView = () => (
    <div className="space-y-2">
      <div className="flex items-center justify-end gap-1">
        <Button
          type="button"
          variant="outline"
          size="icon"
          className="size-8"
          aria-label="Thu nhỏ ảnh"
          onClick={() => setImageZoom((z) => Math.max(0.5, Number((z - 0.25).toFixed(2))))}
        >
          <ZoomOut className="size-4" />
        </Button>
        <span className="min-w-12 text-center text-xs text-muted-foreground">
          {Math.round(imageZoom * 100)}%
        </span>
        <Button
          type="button"
          variant="outline"
          size="icon"
          className="size-8"
          aria-label="Phóng to ảnh"
          onClick={() => setImageZoom((z) => Math.min(3, Number((z + 0.25).toFixed(2))))}
        >
          <ZoomIn className="size-4" />
        </Button>
        <Button
          type="button"
          variant="ghost"
          size="icon"
          className="size-8"
          aria-label="Đặt lại tỉ lệ ảnh"
          onClick={() => setImageZoom(1)}
        >
          <RotateCcw className="size-3.5" />
        </Button>
      </div>
      <div className="flex h-[58vh] items-center justify-center overflow-auto rounded-xl border bg-muted/40 p-4">
        <img
          src={fileUrl}
          alt={previewing?.title ?? "Ảnh tài liệu"}
          style={{ transform: `scale(${imageZoom})`, transformOrigin: "center" }}
          className="max-h-full max-w-full rounded-lg object-contain transition-transform"
        />
      </div>
    </div>
  );

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent
        className={`max-h-[92vh] overflow-y-auto ${chatOpen ? "sm:max-w-6xl" : "sm:max-w-4xl"}`}
      >
        <DialogHeader>
          <DialogTitle className="flex flex-wrap items-center gap-2">
            {previewing?.title ?? "Xem tài liệu"}
            {isDrive && (
              <span className="inline-flex items-center gap-1 rounded-full bg-accent px-2 py-0.5 text-[11px] font-medium text-primary">
                <Cloud className="size-3" /> Google Drive
              </span>
            )}
          </DialogTitle>
          <DialogDescription>
            {previewing?.file_name}
            {previewing?.subject_name ? ` · ${previewing.subject_name}` : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="flex flex-wrap items-center justify-between gap-2 border-b pb-3">
          <p className="text-xs text-muted-foreground">
            {isPdf
              ? "Bôi đen đoạn văn trên PDF để hỏi AI, hoặc bấm nút Hỏi AI để đặt câu hỏi bất kỳ."
              : isImg
                ? "AI có thể đọc trực tiếp chữ, công thức, sơ đồ và bảng biểu trong ảnh này."
                : "Bôi đen nội dung văn bản để hỏi AI, hoặc bấm nút Hỏi AI."}
          </p>
          <Button
            type="button"
            variant={chatOpen ? "default" : "outline"}
            size="sm"
            onClick={() => setChatOpen((prev) => !prev)}
          >
            <MessageSquareText />
            {chatOpen ? "Ẩn chat AI" : "Hỏi AI"}
          </Button>
        </div>

        <div className={`grid gap-4 ${chatOpen ? "lg:grid-cols-[minmax(0,1fr)_360px]" : ""}`}>
          <div className="min-w-0">
            {previewing && isPdf ? (
              <PdfSelectionViewer
                fileUrl={fileUrl}
                fileName={previewing.file_name}
                onAskSelection={(text, pageNumber) => handleAskSelection(text, pageNumber)}
                onPageChange={setCurrentPdfPage}
                capturePageImageRef={capturePageImageRef}
              />
            ) : previewing && isImg ? (
              renderImageView()
            ) : (
              renderTextView()
            )}
          </div>
          {chatOpen && previewing && (
            <DocumentAiChatPanel
              documentId={previewing.id}
              documentTitle={previewing.title}
              selectedText={selectedText}
              selectedPage={selectedPage}
              currentPage={isPdf ? currentPdfPage : null}
              isImageDocument={isImg}
              {...(isPdf
                ? { getPageImage: () => capturePageImageRef.current?.() ?? null }
                : {})}
              onClearSelectedText={() => {
                setSelectedText("");
                setSelectedPage(null);
              }}
              onClose={() => setChatOpen(false)}
            />
          )}
        </div>

        {previewing && (
          <DialogFooter className="flex-wrap gap-2 sm:justify-between">
            <div className="flex flex-wrap gap-2">
              {isDrive && previewing.drive_web_view_link && (
                <Button asChild variant="outline">
                  <a href={previewing.drive_web_view_link} target="_blank" rel="noreferrer">
                    <Cloud /> Mở trên Drive
                  </a>
                </Button>
              )}
              <Button asChild variant="outline">
                <a href={fileUrl} target="_blank" rel="noreferrer">
                  <ExternalLink /> Mở tab mới
                </a>
              </Button>
              <Button asChild variant="outline">
                <a href={downloadUrl} download={previewing.file_name}>
                  <Download /> Tải file gốc
                </a>
              </Button>
            </div>
            <Button asChild>
              <Link
                to="/quiz-generator"
                search={{ subjectId: previewing.subject_id, documentId: previewing.id }}
                onClick={() => onOpenChange(false)}
              >
                <Sparkles /> Tạo đề AI từ tài liệu này
              </Link>
            </Button>
          </DialogFooter>
        )}
      </DialogContent>
    </Dialog>
  );
}
