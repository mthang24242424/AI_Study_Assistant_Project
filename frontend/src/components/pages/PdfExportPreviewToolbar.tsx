import { Check, Download, ExternalLink, Eye, LoaderCircle, Pencil, RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/button";

interface PdfExportPreviewToolbarProps {
  previewView: "edit" | "pdf";
  validationError: string;
  previewLoading: boolean;
  previewError: string;
  previewUrl: string | null;
  downloading: boolean;
  onViewChange: (view: "edit" | "pdf") => void;
  onRefresh: () => void;
  onOpenNewTab: () => void;
  onDownload: () => void;
}

export function PdfExportPreviewToolbar({
  previewView,
  validationError,
  previewLoading,
  previewError,
  previewUrl,
  downloading,
  onViewChange,
  onRefresh,
  onOpenNewTab,
  onDownload,
}: PdfExportPreviewToolbarProps) {
  return (
    <div className="flex shrink-0 flex-wrap items-center justify-between gap-2 border-b bg-background/90 px-4 py-2.5">
      <div className="flex flex-wrap items-center gap-2.5">
        <div className="inline-flex rounded-lg bg-muted p-0.5">
          <Button
            type="button"
            size="sm"
            variant={previewView === "edit" ? "secondary" : "ghost"}
            className={`h-7 px-2.5 text-xs ${previewView === "edit" ? "bg-background shadow-sm" : ""}`}
            onClick={() => onViewChange("edit")}
          >
            <Pencil className="size-3.5" />
            Chỉnh sửa trực tiếp
          </Button>
          <Button
            type="button"
            size="sm"
            variant={previewView === "pdf" ? "secondary" : "ghost"}
            className={`h-7 px-2.5 text-xs ${previewView === "pdf" ? "bg-background shadow-sm" : ""}`}
            onClick={() => onViewChange("pdf")}
          >
            <Eye className="size-3.5" />
            Bản PDF thực tế
          </Button>
        </div>
        <div className="flex items-center gap-1.5 text-xs text-muted-foreground">
          {validationError ? (
            <span className="font-medium text-destructive">{validationError}</span>
          ) : previewView === "pdf" && previewLoading ? (
            <>
              <LoaderCircle className="size-3.5 animate-spin text-primary" />
              <span>Đang tạo bản xem trước…</span>
            </>
          ) : previewView === "pdf" && previewError ? (
            <span className="font-medium text-destructive">{previewError}</span>
          ) : previewView === "pdf" && previewUrl ? (
            <>
              <Check className="size-3.5 text-success" />
              <span>Đã cập nhật xem trước</span>
            </>
          ) : null}
        </div>
      </div>
      <div className="flex flex-wrap items-center gap-2">
        {previewView === "pdf" && (
          <>
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={previewLoading || Boolean(validationError)}
              onClick={onRefresh}
            >
              <RefreshCw className={previewLoading ? "size-3.5 animate-spin" : "size-3.5"} />
              Làm mới
            </Button>
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={!previewUrl}
              onClick={onOpenNewTab}
            >
              <ExternalLink className="size-3.5" />
              Mở tab mới
            </Button>
          </>
        )}
        <Button
          type="button"
          size="sm"
          disabled={downloading || Boolean(validationError)}
          onClick={onDownload}
        >
          {downloading ? (
            <LoaderCircle className="size-3.5 animate-spin" />
          ) : (
            <Download className="size-3.5" />
          )}
          Tải file PDF
        </Button>
      </div>
    </div>
  );
}
