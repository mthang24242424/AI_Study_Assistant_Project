import { useEffect, useRef, type ClipboardEvent, type KeyboardEvent } from "react";
import { Plus } from "lucide-react";
import { richHtmlToPlainText, serializeRichElement } from "@/lib/pdf-rich-text";
import type { AlignTarget, BlockAligns } from "@/lib/pdf-export-helpers";
import type {
  PdfAccentTheme,
  PdfExamHeaderOptions,
  PdfHeaderAlign,
  PdfHeaderStyle,
} from "@/types/quiz";

export interface PaletteStyle {
  accent: string;
  headerBg: string;
  answerBg: string;
  answerAccent: string;
  answerText: string;
}

export const PALETTES: Record<PdfAccentTheme, PaletteStyle> = {
  INDIGO: {
    accent: "#1e3a8a",
    headerBg: "#f8fafc",
    answerBg: "#ecfdf5",
    answerAccent: "#059669",
    answerText: "#065f46",
  },
  EMERALD: {
    accent: "#065f46",
    headerBg: "#f0fdf4",
    answerBg: "#ecfdf5",
    answerAccent: "#059669",
    answerText: "#065f46",
  },
  MONOCHROME: {
    accent: "#1f2937",
    headerBg: "#ffffff",
    answerBg: "#f5f6f8",
    answerAccent: "#374151",
    answerText: "#111827",
  },
};

export const ALIGN_CLASS: Record<PdfHeaderAlign, string> = {
  LEFT: "text-left",
  CENTER: "text-center",
  RIGHT: "text-right",
};

const EDITABLE_FIELD_CLASS =
  "w-full min-w-0 break-words rounded bg-transparent px-0.5 py-0 ring-1 ring-transparent transition-colors hover:bg-black/[0.03] hover:ring-slate-300/80 focus:bg-white focus:outline-none focus:ring-2 focus:ring-primary/25";

export function RichEditable({
  value,
  onChange,
  onFocus,
  ariaLabel,
  placeholder,
  className = "",
  singleLine = false,
  style,
}: {
  value: string;
  onChange: (nextHtml: string) => void;
  onFocus?: () => void;
  ariaLabel: string;
  placeholder?: string;
  className?: string;
  singleLine?: boolean;
  style?: React.CSSProperties;
}) {
  const ref = useRef<HTMLDivElement | null>(null);
  const lastHtmlRef = useRef<string | null>(null);

  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (lastHtmlRef.current !== value) {
      el.innerHTML = value;
      lastHtmlRef.current = value;
    }
  }, [value]);

  function handleInput() {
    const el = ref.current;
    if (!el) return;
    const serialized = serializeRichElement(el, singleLine);
    lastHtmlRef.current = serialized;
    onChange(serialized);
  }

  function handleKeyDown(event: KeyboardEvent<HTMLDivElement>) {
    if (singleLine && event.key === "Enter") {
      event.preventDefault();
    }
  }

  function handlePaste(event: ClipboardEvent<HTMLDivElement>) {
    event.preventDefault();
    const raw = event.clipboardData.getData("text/plain");
    const text = singleLine ? raw.replace(/\r?\n/g, " ") : raw;
    if (typeof document.execCommand === "function") {
      document.execCommand("insertText", false, text);
    }
  }

  const isEmpty = richHtmlToPlainText(value).trim() === "";

  return (
    <div className="relative min-w-0 flex-1">
      {isEmpty && placeholder && (
        <span
          aria-hidden="true"
          className={`pointer-events-none absolute inset-0 truncate px-0.5 py-0 text-slate-400/90 ${className}`}
          style={{ fontWeight: 400, textTransform: "none" }}
        >
          {placeholder}
        </span>
      )}
      <div
        ref={ref}
        role="textbox"
        tabIndex={0}
        contentEditable
        suppressContentEditableWarning
        aria-label={ariaLabel}
        aria-multiline={!singleLine}
        style={style}
        onFocus={onFocus}
        onInput={handleInput}
        onKeyDown={handleKeyDown}
        onPaste={handlePaste}
        className={`${EDITABLE_FIELD_CLASS} whitespace-pre-wrap ${className}`}
      />
    </div>
  );
}

interface PdfPreviewHeaderProps {
  headerStyle: PdfHeaderStyle;
  palette: PaletteStyle;
  blockAligns: BlockAligns;
  headerKicker: string;
  title: string;
  subtitle: string;
  metaLine: string;
  studentInfoText: string;
  showStudentInfo: boolean;
  examHeader: Required<PdfExamHeaderOptions>;
  onFocusTarget: (target: AlignTarget) => void;
  onHeaderKickerChange: (value: string) => void;
  onTitleChange: (value: string) => void;
  onSubtitleChange: (value: string) => void;
  onMetaLineChange: (value: string) => void;
  onStudentInfoTextChange: (value: string) => void;
  onExamHeaderChange: (patch: Partial<PdfExamHeaderOptions>) => void;
}

export function PdfPreviewHeader({
  headerStyle,
  palette,
  blockAligns,
  headerKicker,
  title,
  subtitle,
  metaLine,
  studentInfoText,
  showStudentInfo,
  examHeader,
  onFocusTarget,
  onHeaderKickerChange,
  onTitleChange,
  onSubtitleChange,
  onMetaLineChange,
  onStudentInfoTextChange,
  onExamHeaderChange,
}: PdfPreviewHeaderProps) {
  const hasExamCode = richHtmlToPlainText(examHeader.examCode).trim() !== "";

  function renderHeader() {
    if (headerStyle === "OFFICIAL") {
      return (
        <header className="grid grid-cols-[40%_1fr] items-start gap-4">
          <div className="flex flex-col items-center gap-0.5 text-center">
            <RichEditable
              value={examHeader.leftOrg}
              onChange={(value) => onExamHeaderChange({ leftOrg: value })}
              ariaLabel="Sửa tên cơ quan / Sở GD&ĐT"
              placeholder="Tên Sở / Trường…"
              className="text-center text-[12.7px] leading-[17.3px] text-[#111827]"
            />
            {examHeader.leftBadgeStyle === "BOXED" ? (
              <div className="mt-0.5 inline-flex min-w-[116px] max-w-full justify-center border border-[#111827] px-3 py-0.5">
                <RichEditable
                  singleLine
                  value={examHeader.leftBadge}
                  onChange={(value) => onExamHeaderChange({ leftBadge: value })}
                  ariaLabel="Sửa nhãn đóng khung (Đề chính thức)"
                  placeholder="ĐỀ CHÍNH THỨC"
                  className="text-center text-[12.7px] font-bold leading-[17.3px] text-[#111827]"
                />
              </div>
            ) : (
              <>
                <div className="my-1 w-3/5 border-t border-[#111827]" aria-hidden="true" />
                <RichEditable
                  singleLine
                  value={examHeader.leftBadge}
                  onChange={(value) => onExamHeaderChange({ leftBadge: value })}
                  ariaLabel="Sửa nhãn dưới gạch ngang (Đề thi chính thức)"
                  placeholder="ĐỀ THI CHÍNH THỨC"
                  className="text-center text-[12.7px] font-bold leading-[17.3px] text-[#111827]"
                />
              </>
            )}
            <RichEditable
              singleLine
              value={examHeader.leftNote}
              onChange={(value) => onExamHeaderChange({ leftNote: value })}
              ariaLabel="Sửa ghi chú số trang"
              placeholder="+ (Đề thi gồm ... trang)"
              className="text-center text-[12px] italic leading-[16.7px] text-[#111827]"
            />
          </div>

          <div className="flex flex-col items-center gap-0.5 text-center">
            <RichEditable
              value={title}
              onChange={onTitleChange}
              onFocus={() => onFocusTarget("title")}
              ariaLabel="Sửa tiêu đề trực tiếp"
              placeholder="Nhấp để nhập tên kỳ thi…"
              className="text-center text-[14px] font-bold leading-[19.3px] text-[#111827]"
            />
            <RichEditable
              value={subtitle}
              onChange={onSubtitleChange}
              onFocus={() => onFocusTarget("subtitle")}
              ariaLabel="Sửa phụ đề trực tiếp"
              placeholder="+ Nhấp để thêm môn thi…"
              className="text-center text-[13.3px] font-bold leading-[18.7px] text-[#111827]"
            />
            <RichEditable
              value={metaLine}
              onChange={onMetaLineChange}
              onFocus={() => onFocusTarget("meta")}
              ariaLabel="Sửa dòng thông tin đề trực tiếp"
              placeholder="+ Thời gian làm bài…"
              className="text-center text-[12.7px] leading-[18px] text-[#111827]"
            />
            {examHeader.rightDivider && (
              <div className="mt-1 w-2/5 border-t border-[#111827]" aria-hidden="true" />
            )}
          </div>
        </header>
      );
    }

    if (headerStyle === "SCHOOL_FORM") {
      return (
        <header className="space-y-1">
          <RichEditable
            singleLine
            value={headerKicker}
            onChange={onHeaderKickerChange}
            onFocus={() => onFocusTarget("kicker")}
            ariaLabel="Sửa nhãn đầu đề trực tiếp"
            placeholder="+ ĐỀ KIỂM TRA SỐ 1 – MÔN …"
            className={`text-[14px] font-bold leading-snug text-[#111827] ${ALIGN_CLASS[blockAligns.kicker]}`}
          />
          <RichEditable
            singleLine
            value={subtitle}
            onChange={onSubtitleChange}
            onFocus={() => onFocusTarget("subtitle")}
            ariaLabel="Sửa phụ đề trực tiếp"
            placeholder="Trường: …………………………………"
            className={`text-[13px] leading-snug text-[#111827] ${ALIGN_CLASS[blockAligns.subtitle]}`}
          />
          <RichEditable
            singleLine
            value={title}
            onChange={onTitleChange}
            onFocus={() => onFocusTarget("title")}
            ariaLabel="Sửa tiêu đề trực tiếp"
            placeholder="Nhấp để nhập tiêu đề đề kiểm tra…"
            className={`pt-0.5 text-[17.5px] font-bold leading-snug text-[#111827] ${ALIGN_CLASS[blockAligns.title]}`}
          />
          <RichEditable
            value={metaLine}
            onChange={onMetaLineChange}
            onFocus={() => onFocusTarget("meta")}
            ariaLabel="Sửa dòng thông tin đề trực tiếp"
            placeholder="+ Nhấp để thêm thời gian hoặc ghi chú (tùy chọn)…"
            className={`text-[12.5px] leading-relaxed text-[#4b5563] ${ALIGN_CLASS[blockAligns.meta]}`}
          />
        </header>
      );
    }

    const headerContainerClass =
      headerStyle === "CARD"
        ? "overflow-hidden rounded-[2px] border border-[#d1d5db]"
        : headerStyle === "UNDERLINE"
          ? "pb-2"
          : "pb-1";

    const headerContainerStyle: React.CSSProperties =
      headerStyle === "CARD"
        ? { backgroundColor: palette.headerBg }
        : headerStyle === "UNDERLINE"
          ? { borderBottom: `2px solid ${palette.accent}` }
          : {};

    return (
      <header className={headerContainerClass} style={headerContainerStyle}>
        {headerStyle === "CARD" && (
          <div className="h-[3px] w-full" style={{ backgroundColor: palette.accent }} />
        )}
        <div className={`space-y-1 ${headerStyle === "CARD" ? "px-3.5 py-3" : "py-1"}`}>
          <RichEditable
            singleLine
            value={headerKicker}
            onChange={onHeaderKickerChange}
            onFocus={() => onFocusTarget("kicker")}
            ariaLabel="Sửa nhãn đầu đề trực tiếp"
            placeholder="+ Nhấp để thêm nhãn phía trên (để trống nếu muốn ẩn)…"
            className={`text-[11px] font-bold uppercase tracking-wide ${ALIGN_CLASS[blockAligns.kicker]}`}
            style={{ color: palette.accent }}
          />
          <RichEditable
            singleLine
            value={title}
            onChange={onTitleChange}
            onFocus={() => onFocusTarget("title")}
            ariaLabel="Sửa tiêu đề trực tiếp"
            placeholder="Nhấp để nhập tiêu đề đề thi…"
            className={`text-[20px] font-bold leading-snug text-[#111827] ${ALIGN_CLASS[blockAligns.title]}`}
          />
          <RichEditable
            singleLine
            value={subtitle}
            onChange={onSubtitleChange}
            onFocus={() => onFocusTarget("subtitle")}
            ariaLabel="Sửa phụ đề trực tiếp"
            placeholder="+ Nhấp để thêm phụ đề / tên trường / học kì (tùy chọn)…"
            className={`text-[13px] text-[#4b5563] ${ALIGN_CLASS[blockAligns.subtitle]}`}
          />
          <RichEditable
            value={metaLine}
            onChange={onMetaLineChange}
            onFocus={() => onFocusTarget("meta")}
            ariaLabel="Sửa dòng thông tin đề trực tiếp"
            placeholder="+ Nhấp để nhập dòng thông tin đề (môn học, thời gian, mã đề…)"
            className={`text-[12.5px] leading-relaxed text-[#4b5563] ${ALIGN_CLASS[blockAligns.meta]}`}
          />
        </div>
      </header>
    );
  }

  function renderStudentInfo() {
    if (!showStudentInfo) return null;

    if (examHeader.studentInfoStyle === "SCORE_TABLE") {
      return (
        <div className="mt-2 overflow-hidden border border-[#111827]">
          <div className="grid grid-cols-[44%_15%_41%] bg-[#f1f5f9]">
            <div className="border-b border-r border-[#111827] px-1.5 py-1">
              <RichEditable
                singleLine
                value={examHeader.scoreLeftHeader}
                onChange={(value) => onExamHeaderChange({ scoreLeftHeader: value })}
                ariaLabel="Sửa tiêu đề cột thông tin học sinh"
                placeholder="Họ và tên, lớp"
                className="text-center text-[13px] font-bold text-[#111827]"
              />
            </div>
            <div className="border-b border-r border-[#111827] px-1.5 py-1">
              <RichEditable
                singleLine
                value={examHeader.scoreMidHeader}
                onChange={(value) => onExamHeaderChange({ scoreMidHeader: value })}
                ariaLabel="Sửa tiêu đề cột điểm"
                placeholder="Điểm"
                className="text-center text-[13px] font-bold text-[#111827]"
              />
            </div>
            <div className="border-b border-[#111827] px-1.5 py-1">
              <RichEditable
                singleLine
                value={examHeader.scoreRightHeader}
                onChange={(value) => onExamHeaderChange({ scoreRightHeader: value })}
                ariaLabel="Sửa tiêu đề cột nhận xét"
                placeholder="Nhận xét của giáo viên"
                className="text-center text-[13px] font-bold text-[#111827]"
              />
            </div>
          </div>
          <div className="grid min-h-[68px] grid-cols-[44%_15%_41%] bg-white">
            <div className="border-r border-[#111827] px-2 py-1.5">
              <RichEditable
                value={studentInfoText}
                onChange={onStudentInfoTextChange}
                onFocus={() => onFocusTarget("studentInfo")}
                ariaLabel="Sửa dòng thông tin thí sinh trực tiếp"
                placeholder="Họ và tên: …&#10;Lớp: …"
                className={`text-[13px] leading-relaxed text-[#111827] ${ALIGN_CLASS[blockAligns.studentInfo]}`}
              />
            </div>
            <div className="border-r border-[#111827]" aria-label="Ô trống ghi điểm" />
            <div aria-label="Ô trống nhận xét của giáo viên" />
          </div>
        </div>
      );
    }

    if (examHeader.studentInfoStyle === "PLAIN_EXAM") {
      return (
        <div className="mt-2.5 flex items-center justify-between gap-3">
          <RichEditable
            value={studentInfoText}
            onChange={onStudentInfoTextChange}
            onFocus={() => onFocusTarget("studentInfo")}
            ariaLabel="Sửa dòng thông tin thí sinh trực tiếp"
            placeholder="Họ và tên thí sinh: ……   Số báo danh: ……"
            className={`text-[13px] leading-relaxed text-[#111827] ${ALIGN_CLASS[blockAligns.studentInfo]}`}
          />
          {hasExamCode ? (
            <div className="min-w-[116px] shrink-0 border border-[#111827] px-2 py-0.5">
              <RichEditable
                singleLine
                value={examHeader.examCode}
                onChange={(value) => onExamHeaderChange({ examCode: value })}
                ariaLabel="Sửa mã đề"
                placeholder="Mã đề: 101"
                className="text-center text-[12.5px] font-bold text-[#111827]"
              />
            </div>
          ) : (
            <button
              type="button"
              onClick={() => onExamHeaderChange({ examCode: "Mã đề: 101" })}
              className="inline-flex shrink-0 items-center gap-1 rounded border border-dashed border-slate-300 px-2 py-1 text-[11px] font-medium text-muted-foreground transition-colors hover:border-primary/50 hover:text-primary"
            >
              <Plus className="size-3" />
              Thêm mã đề
            </button>
          )}
        </div>
      );
    }

    return (
      <div className="mt-2.5 rounded-[2px] border border-[#d1d5db] bg-white px-2.5 py-1.5">
        <RichEditable
          value={studentInfoText}
          onChange={onStudentInfoTextChange}
          onFocus={() => onFocusTarget("studentInfo")}
          ariaLabel="Sửa dòng thông tin thí sinh trực tiếp"
          placeholder="Nhấp để nhập dòng họ tên, SBD, lớp, ngày làm bài, điểm…"
          className={`text-[12.5px] leading-relaxed text-[#4b5563] ${ALIGN_CLASS[blockAligns.studentInfo]}`}
        />
      </div>
    );
  }

  return (
    <>
      {renderHeader()}
      {renderStudentInfo()}
    </>
  );
}
