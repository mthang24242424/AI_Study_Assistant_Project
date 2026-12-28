import { useEffect, useState, type MouseEvent } from "react";
import {
  AlignCenter,
  AlignLeft,
  AlignRight,
  Bold,
  Italic,
  RemoveFormatting,
  Subscript,
  Superscript,
  Underline,
} from "lucide-react";
import { Button } from "@/components/ui/button";
import type {
  PdfHeaderAlign,
  PdfHeaderStyle,
  PdfPageMargin,
  PdfStudentInfoStyle,
} from "@/types/quiz";

export interface WordFormatState {
  bodyFontSize: number;
  lineSpacing: number;
  pageMargin: PdfPageMargin;
  headerStyle: PdfHeaderStyle;
  boldQuestions: boolean;
  showQuestionDivider: boolean;
}

interface PdfWordToolbarProps {
  format: WordFormatState;
  studentInfoStyle: PdfStudentInfoStyle;
  activeAlign: PdfHeaderAlign;
  activeAlignLabel: string;
  onFormatChange: (patch: Partial<WordFormatState>) => void;
  onStudentInfoStyleChange: (style: PdfStudentInfoStyle) => void;
  onAlignChange: (align: PdfHeaderAlign) => void;
}

const FONT_SIZES = [9, 9.5, 10, 10.5, 11, 11.5, 12, 13, 14] as const;
const LINE_SPACINGS = [1.15, 1.35, 1.5, 1.75] as const;

const selectClass =
  "h-7 rounded-md border border-input bg-background px-2 text-xs text-ink focus-visible:outline-none focus-visible:ring-1 focus-visible:ring-ring";

type FormatCommand =
  | "bold"
  | "italic"
  | "underline"
  | "superscript"
  | "subscript"
  | "removeFormat";

interface ActiveStates {
  bold: boolean;
  italic: boolean;
  underline: boolean;
  superscript: boolean;
  subscript: boolean;
}

const INITIAL_ACTIVE: ActiveStates = {
  bold: false,
  italic: false,
  underline: false,
  superscript: false,
  subscript: false,
};

function queryState(command: string): boolean {
  if (typeof document === "undefined" || typeof document.queryCommandState !== "function") {
    return false;
  }
  try {
    return document.queryCommandState(command);
  } catch {
    return false;
  }
}

function findEditableAncestor(node: Node | null): HTMLElement | null {
  let current: Node | null = node;
  while (current) {
    if (current instanceof HTMLElement && current.getAttribute("contenteditable") === "true") {
      return current;
    }
    current = current.parentNode;
  }
  return null;
}

function isHeaderAlign(value: string): value is PdfHeaderAlign {
  return value === "LEFT" || value === "CENTER" || value === "RIGHT";
}

function isHeaderStyle(value: string): value is PdfHeaderStyle {
  return (
    value === "CARD" ||
    value === "UNDERLINE" ||
    value === "PLAIN" ||
    value === "OFFICIAL" ||
    value === "SCHOOL_FORM"
  );
}

function isStudentInfoStyle(value: string): value is PdfStudentInfoStyle {
  return value === "STRIP" || value === "PLAIN_EXAM" || value === "SCORE_TABLE";
}

function isPageMargin(value: string): value is PdfPageMargin {
  return value === "NARROW" || value === "NORMAL" || value === "WIDE";
}

function preventFocusLoss(event: MouseEvent<HTMLButtonElement>) {
  event.preventDefault();
}

export function PdfWordToolbar({
  format,
  studentInfoStyle,
  activeAlign,
  activeAlignLabel,
  onFormatChange,
  onStudentInfoStyleChange,
  onAlignChange,
}: PdfWordToolbarProps) {
  const [active, setActive] = useState<ActiveStates>(INITIAL_ACTIVE);

  useEffect(() => {
    function syncSelectionState() {
      const selection = window.getSelection();
      const editable = findEditableAncestor(selection?.anchorNode ?? null);
      if (!editable) {
        setActive(INITIAL_ACTIVE);
        return;
      }
      setActive({
        bold: queryState("bold"),
        italic: queryState("italic"),
        underline: queryState("underline"),
        superscript: queryState("superscript"),
        subscript: queryState("subscript"),
      });
    }

    document.addEventListener("selectionchange", syncSelectionState);
    return () => document.removeEventListener("selectionchange", syncSelectionState);
  }, []);

  function runCommand(command: FormatCommand) {
    const selection = window.getSelection();
    const editable =
      findEditableAncestor(selection?.anchorNode ?? null) ??
      (document.activeElement instanceof HTMLElement &&
      document.activeElement.getAttribute("contenteditable") === "true"
        ? document.activeElement
        : null);

    if (typeof document.execCommand === "function") {
      try {
        document.execCommand(command, false);
      } catch {
        return;
      }
    }

    if (editable) {
      editable.dispatchEvent(new Event("input", { bubbles: true }));
    }

    setActive({
      bold: queryState("bold"),
      italic: queryState("italic"),
      underline: queryState("underline"),
      superscript: queryState("superscript"),
      subscript: queryState("subscript"),
    });
  }

  const inlineButtons: {
    command: FormatCommand;
    label: string;
    active: boolean;
    icon: React.ReactNode;
  }[] = [
    { command: "bold", label: "In đậm (Ctrl+B)", active: active.bold, icon: <Bold className="size-3.5" /> },
    { command: "italic", label: "In nghiêng (Ctrl+I)", active: active.italic, icon: <Italic className="size-3.5" /> },
    { command: "underline", label: "Gạch chân (Ctrl+U)", active: active.underline, icon: <Underline className="size-3.5" /> },
    { command: "superscript", label: "Chỉ số trên (X²)", active: active.superscript, icon: <Superscript className="size-3.5" /> },
    { command: "subscript", label: "Chỉ số dưới (X₂)", active: active.subscript, icon: <Subscript className="size-3.5" /> },
    { command: "removeFormat", label: "Xóa định dạng", active: false, icon: <RemoveFormatting className="size-3.5" /> },
  ];

  const alignButtons: { value: PdfHeaderAlign; label: string; icon: React.ReactNode }[] = [
    { value: "LEFT", label: "Căn trái", icon: <AlignLeft className="size-3.5" /> },
    { value: "CENTER", label: "Căn giữa", icon: <AlignCenter className="size-3.5" /> },
    { value: "RIGHT", label: "Căn phải", icon: <AlignRight className="size-3.5" /> },
  ];

  return (
    <div
      role="toolbar"
      aria-label="Thanh định dạng văn bản"
      className="flex shrink-0 flex-wrap items-center gap-1.5 border-b bg-background px-3 py-1.5"
    >
      <div className="inline-flex items-center gap-0.5 rounded-md border bg-muted/30 p-0.5">
        {inlineButtons.map((item) => (
          <Button
            key={item.command}
            type="button"
            variant={item.active ? "secondary" : "ghost"}
            size="icon"
            aria-label={item.label}
            aria-pressed={item.command === "removeFormat" ? undefined : item.active}
            title={item.label}
            className={`size-6 ${item.active ? "bg-primary/15 text-primary hover:bg-primary/20" : ""}`}
            onMouseDown={preventFocusLoss}
            onClick={() => runCommand(item.command)}
          >
            {item.icon}
          </Button>
        ))}
      </div>

      <span className="h-4 w-px bg-border" aria-hidden="true" />

      <div className="inline-flex items-center gap-1.5">
        <select
          aria-label="Cỡ chữ Word"
          className={selectClass}
          value={String(format.bodyFontSize)}
          onChange={(event) => {
            const parsed = Number.parseFloat(event.target.value);
            if (Number.isFinite(parsed)) onFormatChange({ bodyFontSize: parsed });
          }}
        >
          {FONT_SIZES.map((size) => (
            <option key={size} value={String(size)}>
              {size} pt
            </option>
          ))}
        </select>

        <select
          aria-label="Giãn dòng"
          className={selectClass}
          value={String(format.lineSpacing)}
          onChange={(event) => {
            const parsed = Number.parseFloat(event.target.value);
            if (Number.isFinite(parsed)) onFormatChange({ lineSpacing: parsed });
          }}
        >
          {LINE_SPACINGS.map((spacing) => (
            <option key={spacing} value={String(spacing)}>
              Dòng {spacing}
            </option>
          ))}
        </select>
      </div>

      <span className="h-4 w-px bg-border" aria-hidden="true" />

      <div className="inline-flex items-center gap-0.5 rounded-md border bg-muted/30 p-0.5">
        {alignButtons.map((btn) => (
          <Button
            key={btn.value}
            type="button"
            variant={activeAlign === btn.value ? "secondary" : "ghost"}
            size="icon"
            aria-label={btn.label}
            aria-pressed={activeAlign === btn.value}
            title={`${btn.label} (${activeAlignLabel})`}
            className={`size-6 ${activeAlign === btn.value ? "bg-background shadow-sm" : ""}`}
            onMouseDown={preventFocusLoss}
            onClick={() => {
              if (isHeaderAlign(btn.value)) onAlignChange(btn.value);
            }}
          >
            {btn.icon}
          </Button>
        ))}
      </div>
      <span
        className="rounded bg-muted px-1.5 py-0.5 text-[11px] font-medium text-muted-foreground"
        title="Dòng/khối đang áp dụng căn lề"
      >
        {activeAlignLabel}
      </span>

      <select
        aria-label="Kiểu đầu đề"
        className={selectClass}
        value={format.headerStyle}
        onChange={(event) => {
          if (isHeaderStyle(event.target.value)) onFormatChange({ headerStyle: event.target.value });
        }}
      >
        <option value="CARD">Đầu đề: Thẻ khung</option>
        <option value="UNDERLINE">Đầu đề: Gạch chân</option>
        <option value="PLAIN">Đầu đề: Tối giản</option>
        <option value="OFFICIAL">Đầu đề: 2 cột Bộ/Sở</option>
        <option value="SCHOOL_FORM">Đầu đề: Bảng điểm & Lời phê</option>
      </select>

      <select
        aria-label="Kiểu thông tin học sinh"
        className={selectClass}
        value={studentInfoStyle}
        onChange={(event) => {
          if (isStudentInfoStyle(event.target.value)) onStudentInfoStyleChange(event.target.value);
        }}
      >
        <option value="STRIP">Ô HS: Khung ngang</option>
        <option value="PLAIN_EXAM">Ô HS: Dòng + Mã đề</option>
        <option value="SCORE_TABLE">Ô HS: Bảng điểm</option>
      </select>

      <select
        aria-label="Lề trang"
        className={selectClass}
        value={format.pageMargin}
        onChange={(event) => {
          if (isPageMargin(event.target.value)) onFormatChange({ pageMargin: event.target.value });
        }}
      >
        <option value="NARROW">Lề hẹp</option>
        <option value="NORMAL">Lề vừa</option>
        <option value="WIDE">Lề rộng</option>
      </select>

      <span className="h-4 w-px bg-border" aria-hidden="true" />

      <div className="inline-flex items-center gap-1">
        <Button
          type="button"
          size="sm"
          variant={format.boldQuestions ? "secondary" : "outline"}
          aria-pressed={format.boldQuestions}
          className={`h-7 px-2 text-xs ${format.boldQuestions ? "bg-primary/15 text-primary hover:bg-primary/20" : ""}`}
          onClick={() => onFormatChange({ boldQuestions: !format.boldQuestions })}
        >
          Đậm câu hỏi
        </Button>
        <Button
          type="button"
          size="sm"
          variant={format.showQuestionDivider ? "secondary" : "outline"}
          aria-pressed={format.showQuestionDivider}
          className={`h-7 px-2 text-xs ${format.showQuestionDivider ? "bg-primary/15 text-primary hover:bg-primary/20" : ""}`}
          onClick={() => onFormatChange({ showQuestionDivider: !format.showQuestionDivider })}
        >
          Đường kẻ câu
        </Button>
      </div>
    </div>
  );
}
