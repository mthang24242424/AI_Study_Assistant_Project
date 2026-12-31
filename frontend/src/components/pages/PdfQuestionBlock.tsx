import { ArrowDown, ArrowUp, EyeOff } from "lucide-react";
import { MathFigure } from "@/components/ui/MathFigure";
import { OPTION_KEYS, type DraftQuestion } from "@/components/pages/PdfExportEditorPanels";
import {
  ALIGN_CLASS,
  RichEditable,
  type PaletteStyle,
} from "@/components/pages/PdfPreviewHeader";
import type { WordFormatState } from "@/components/pages/PdfWordToolbar";
import type { AlignTarget } from "@/lib/pdf-export-helpers";
import { A4_WIDTH_PX, MARGIN_X_PX } from "@/lib/pdf-pagination";
import { richHtmlToPlainText } from "@/lib/pdf-rich-text";
import type { PdfOptionLayout, PdfPageMargin } from "@/types/quiz";

interface PdfQuestionBlockProps {
  question: DraftQuestion;
  originalIndex: number;
  displayIndex: number;
  totalQuestions: number;
  prefixLabel: string;
  optionLayout: PdfOptionLayout;
  answerMode: boolean;
  palette: PaletteStyle;
  wordFormat: WordFormatState;
  bodyPx: number;
  bodyStyle: React.CSSProperties;
  calloutStyle: React.CSSProperties;
  showExplanation: boolean;
  showSourceReference: boolean;
  isLastOnPage: boolean;
  onFocusTarget: (target: AlignTarget) => void;
  onMoveQuestion: (originalIndex: number, direction: -1 | 1) => void;
  onPatchQuestion: (id: string, patch: Partial<DraftQuestion>) => void;
  onPatchOption: (id: string, key: "A" | "B" | "C" | "D", value: string) => void;
}

function shouldUseTwoColumns(
  question: DraftQuestion,
  optionLayout: PdfOptionLayout,
  pageMargin: PdfPageMargin,
  bodyPx: number,
): boolean {
  if (optionLayout === "SINGLE") return false;
  if (optionLayout === "TWO_COLUMN") return true;
  const contentWidthPx = A4_WIDTH_PX - 2 * MARGIN_X_PX[pageMargin];
  const colTextWidthPx = (contentWidthPx - 19 - 21) / 2 - 24;
  const maxChars = Math.max(18, Math.floor(colTextWidthPx / (bodyPx * 0.465)));
  return OPTION_KEYS.every((key) => {
    const text = richHtmlToPlainText(question.options[key]);
    return !text.includes("\n") && !text.includes("\r") && text.length <= maxChars;
  });
}

export function PdfQuestionBlock({
  question,
  originalIndex,
  displayIndex,
  totalQuestions,
  prefixLabel,
  optionLayout,
  answerMode,
  palette,
  wordFormat,
  bodyPx,
  bodyStyle,
  calloutStyle,
  showExplanation,
  showSourceReference,
  isLastOnPage,
  onFocusTarget,
  onMoveQuestion,
  onPatchQuestion,
  onPatchOption,
}: PdfQuestionBlockProps) {
  const twoColumn = shouldUseTwoColumns(question, optionLayout, wordFormat.pageMargin, bodyPx);
  const showCallout = answerMode && (showExplanation || showSourceReference);

  return (
    <section
      className={`group relative ${
        wordFormat.showQuestionDivider && !isLastOnPage
          ? "mb-[11px] border-b border-slate-200/80 pb-[8px]"
          : isLastOnPage
            ? "mb-0"
            : "mb-[13px]"
      }`}
    >
      <div className="absolute -top-3 right-0 z-10 flex items-center gap-0.5 rounded-md border border-slate-200 bg-white/95 p-0.5 opacity-0 shadow-sm transition-opacity focus-within:opacity-100 group-hover:opacity-100">
        <button
          type="button"
          aria-label={`Đưa câu ${displayIndex} lên`}
          disabled={originalIndex === 0}
          onClick={() => onMoveQuestion(originalIndex, -1)}
          className="rounded p-1 text-slate-600 hover:bg-slate-100 disabled:opacity-35"
        >
          <ArrowUp className="size-3.5" />
        </button>
        <button
          type="button"
          aria-label={`Đưa câu ${displayIndex} xuống`}
          disabled={originalIndex === totalQuestions - 1}
          onClick={() => onMoveQuestion(originalIndex, 1)}
          className="rounded p-1 text-slate-600 hover:bg-slate-100 disabled:opacity-35"
        >
          <ArrowDown className="size-3.5" />
        </button>
        <button
          type="button"
          aria-label={`Ẩn câu ${displayIndex} khỏi bản PDF`}
          onClick={() => onPatchQuestion(question.id, { selected: false })}
          className="rounded p-1 text-slate-600 hover:bg-red-50 hover:text-red-600"
        >
          <EyeOff className="size-3.5" />
        </button>
      </div>

      <div
        className={`flex items-start gap-1 ${
          question.align === "CENTER"
            ? "justify-center"
            : question.align === "RIGHT"
              ? "justify-end"
              : ""
        }`}
        style={bodyStyle}
      >
        <span
          className="shrink-0 whitespace-nowrap py-0 font-bold"
          style={{ color: palette.accent }}
        >
          {prefixLabel} {displayIndex}.
        </span>
        <RichEditable
          value={question.content}
          onChange={(value) => onPatchQuestion(question.id, { content: value })}
          onFocus={() => onFocusTarget(`question:${question.id}`)}
          ariaLabel={`Sửa nội dung câu ${displayIndex}`}
          placeholder="Nhập nội dung câu hỏi…"
          className={`${wordFormat.boldQuestions ? "font-semibold" : "font-normal"} text-[#111827] ${ALIGN_CLASS[question.align]}`}
        />
      </div>

      {question.figure && (
        <div className="my-2 pl-[19px]">
          <MathFigure figure={question.figure} />
        </div>
      )}

      <div
        className={`mt-[6px] pl-[19px] ${twoColumn ? "grid grid-cols-1 gap-x-[21px] gap-y-[4px] sm:grid-cols-2" : "space-y-[4px]"}`}
        style={bodyStyle}
      >
        {OPTION_KEYS.map((key) => {
          const isCorrect = answerMode && question.correctAnswer === key;
          return (
            <div
              key={key}
              className="flex items-start gap-1 rounded px-1 py-0"
              style={isCorrect ? { backgroundColor: palette.answerBg } : undefined}
            >
              {answerMode ? (
                <button
                  type="button"
                  title="Nhấp để chọn làm đáp án đúng"
                  onClick={() => onPatchQuestion(question.id, { correctAnswer: key })}
                  className="shrink-0 cursor-pointer rounded px-0.5 py-0 font-bold hover:underline"
                  style={{ color: isCorrect ? palette.answerText : "#111827" }}
                >
                  {key}.
                </button>
              ) : (
                <span className="shrink-0 py-0 font-bold text-[#111827]">{key}.</span>
              )}
              <RichEditable
                value={question.options[key]}
                onChange={(value) => onPatchOption(question.id, key, value)}
                ariaLabel={`Sửa phương án ${key} câu ${displayIndex}`}
                placeholder={`Nội dung phương án ${key}`}
                className={isCorrect ? "font-semibold" : "text-[#111827]"}
                style={isCorrect ? { color: palette.answerText } : undefined}
              />
            </div>
          );
        })}
      </div>

      {showCallout && (
        <div
          className="ml-[19px] mt-[9px] space-y-1 rounded-r px-[13px] py-[9px]"
          style={{
            ...calloutStyle,
            backgroundColor: palette.answerBg,
            borderLeft: `3px solid ${palette.answerAccent}`,
          }}
        >
          <div className="flex flex-wrap items-center gap-1.5">
            <span className="font-bold" style={{ color: palette.answerText }}>
              Đáp án đúng:
            </span>
            {OPTION_KEYS.map((key) => {
              const active = question.correctAnswer === key;
              return (
                <button
                  key={key}
                  type="button"
                  onClick={() => onPatchQuestion(question.id, { correctAnswer: key })}
                  className={`cursor-pointer rounded px-1.5 py-0.5 text-xs font-bold transition-colors ${
                    active
                      ? "text-white"
                      : "border border-slate-300 bg-white text-slate-700 hover:bg-slate-50"
                  }`}
                  style={active ? { backgroundColor: palette.answerAccent } : undefined}
                >
                  {key}
                </button>
              );
            })}
          </div>

          {showExplanation && (
            <div className="flex items-start gap-1">
              <span className="shrink-0 whitespace-nowrap py-0.5 font-bold text-[#111827]">
                Giải thích:
              </span>
              <RichEditable
                value={question.explanation}
                onChange={(value) => onPatchQuestion(question.id, { explanation: value })}
                ariaLabel={`Sửa giải thích câu ${displayIndex}`}
                placeholder="Thêm giải thích (tùy chọn)…"
                className="text-[#111827]"
              />
            </div>
          )}

          {showSourceReference && (
            <div className="flex items-start gap-1 text-[12px] text-[#4b5563]">
              <span className="shrink-0 whitespace-nowrap py-0.5 font-bold">Tham chiếu:</span>
              <RichEditable
                singleLine
                value={question.sourceReference}
                onChange={(value) => onPatchQuestion(question.id, { sourceReference: value })}
                ariaLabel={`Sửa tham chiếu câu ${displayIndex}`}
                placeholder="Thêm nguồn tham chiếu (tùy chọn)…"
                className="text-[#4b5563]"
              />
            </div>
          )}
        </div>
      )}
    </section>
  );
}
