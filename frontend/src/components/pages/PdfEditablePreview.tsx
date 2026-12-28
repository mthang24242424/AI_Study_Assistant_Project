import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { Info } from "lucide-react";
import type { DraftQuestion } from "@/components/pages/PdfExportEditorPanels";
import {
  ALIGN_CLASS,
  PALETTES,
  PdfPreviewHeader,
  RichEditable,
} from "@/components/pages/PdfPreviewHeader";
import { PdfQuestionBlock } from "@/components/pages/PdfQuestionBlock";
import type { WordFormatState } from "@/components/pages/PdfWordToolbar";
import type { AlignTarget, BlockAligns } from "@/lib/pdf-export-helpers";
import {
  A4_HEIGHT_PX,
  FOOTER_BOTTOM_OFFSET_PX,
  MARGIN_BOTTOM_NO_FOOTER_PX,
  MARGIN_BOTTOM_WITH_FOOTER_PX,
  MARGIN_TOP_PX,
  MARGIN_X_PX,
  computeUsablePageHeightPx,
  getPaginationSignature,
  paginatePdfBlocks,
  type PdfPageSlice,
} from "@/lib/pdf-pagination";
import type {
  PdfAccentTheme,
  PdfExamHeaderOptions,
  PdfExportMode,
  PdfOptionLayout,
} from "@/types/quiz";

interface PdfEditablePreviewProps {
  mode: PdfExportMode;
  headerKicker: string;
  title: string;
  subtitle: string;
  metaLine: string;
  studentInfoText: string;
  questionPrefix: string;
  answerKeyTitle: string;
  footerText: string;
  showStudentInfo: boolean;
  optionLayout: PdfOptionLayout;
  accentTheme: PdfAccentTheme;
  wordFormat: WordFormatState;
  blockAligns: BlockAligns;
  examHeader: Required<PdfExamHeaderOptions>;
  showExplanation: boolean;
  showSourceReference: boolean;
  showAnswerKeyTable: boolean;
  showFooter: boolean;
  draftQuestions: DraftQuestion[];
  onPageCountChange?: (pageCount: number) => void;
  onFocusTarget: (target: AlignTarget) => void;
  onHeaderKickerChange: (value: string) => void;
  onTitleChange: (value: string) => void;
  onSubtitleChange: (value: string) => void;
  onMetaLineChange: (value: string) => void;
  onStudentInfoTextChange: (value: string) => void;
  onExamHeaderChange: (patch: Partial<PdfExamHeaderOptions>) => void;
  onAnswerKeyTitleChange: (value: string) => void;
  onFooterTextChange: (value: string) => void;
  onPatchQuestion: (id: string, patch: Partial<DraftQuestion>) => void;
  onPatchOption: (id: string, key: "A" | "B" | "C" | "D", value: string) => void;
  onMoveQuestion: (originalIndex: number, direction: -1 | 1) => void;
}

export function PdfEditablePreview({
  mode,
  headerKicker,
  title,
  subtitle,
  metaLine,
  studentInfoText,
  questionPrefix,
  answerKeyTitle,
  footerText,
  showStudentInfo,
  optionLayout,
  accentTheme,
  wordFormat,
  blockAligns,
  examHeader,
  showExplanation,
  showSourceReference,
  showAnswerKeyTable,
  showFooter,
  draftQuestions,
  onPageCountChange,
  onFocusTarget,
  onHeaderKickerChange,
  onTitleChange,
  onSubtitleChange,
  onMetaLineChange,
  onStudentInfoTextChange,
  onExamHeaderChange,
  onAnswerKeyTitleChange,
  onFooterTextChange,
  onPatchQuestion,
  onPatchOption,
  onMoveQuestion,
}: PdfEditablePreviewProps) {
  const palette = PALETTES[accentTheme];
  const answerMode = mode === "answer";
  const prefixLabel = questionPrefix.trim() || "Câu";
  const marginXPx = MARGIN_X_PX[wordFormat.pageMargin];
  const marginBottomPx = showFooter ? MARGIN_BOTTOM_WITH_FOOTER_PX : MARGIN_BOTTOM_NO_FOOTER_PX;
  const usableHeight = computeUsablePageHeightPx(showFooter);
  const bodyPx = Math.round(((wordFormat.bodyFontSize * 4) / 3) * 100) / 100;
  const calloutPx = Math.max(10.67, Math.round(bodyPx * 0.905 * 100) / 100);
  const bodyStyle: React.CSSProperties = {
    fontSize: `${bodyPx}px`,
    lineHeight: wordFormat.lineSpacing,
  };
  const calloutStyle: React.CSSProperties = {
    fontSize: `${calloutPx}px`,
    lineHeight: Math.max(1.32, wordFormat.lineSpacing * 1.03),
  };

  const selectedItems = useMemo(
    () =>
      draftQuestions
        .map((question, originalIndex) => ({ question, originalIndex }))
        .filter((entry) => entry.question.selected),
    [draftQuestions],
  );
  const selectedIdsKey = useMemo(
    () => selectedItems.map((entry) => entry.question.id).join(","),
    [selectedItems],
  );
  const showAnswerSection = answerMode && showAnswerKeyTable && selectedItems.length > 0;

  const nodesRef = useRef<Map<string, HTMLElement>>(new Map());
  const heightsRef = useRef<Map<string, number>>(new Map());

  const [pages, setPages] = useState<PdfPageSlice[]>(() => [
    {
      pageNumber: 1,
      hasHeader: true,
      questionIds: selectedItems.map((entry) => entry.question.id),
      hasAnswerKey: showAnswerSection,
    },
  ]);

  const registerNode = useCallback(
    (key: string) => (el: HTMLElement | null) => {
      if (el) {
        nodesRef.current.set(key, el);
      } else {
        nodesRef.current.delete(key);
      }
    },
    [],
  );

  const recalculate = useCallback(() => {
    for (const [key, node] of nodesRef.current.entries()) {
      const measured = Math.ceil(node.getBoundingClientRect().height);
      if (measured > 0) {
        heightsRef.current.set(key, measured);
      }
    }
    const questionIds = selectedIdsKey ? selectedIdsKey.split(",") : [];
    const nextPages = paginatePdfBlocks({
      headerHeight: heightsRef.current.get("header") ?? 0,
      questions: questionIds.map((id) => ({
        id,
        height: heightsRef.current.get(id) ?? 0,
      })),
      answerKeyHeight: showAnswerSection ? (heightsRef.current.get("answerKey") ?? 0) : 0,
      usableHeight,
    });
    const nextSig = getPaginationSignature(nextPages);
    setPages((prev) => (getPaginationSignature(prev) === nextSig ? prev : nextPages));
  }, [selectedIdsKey, showAnswerSection, usableHeight]);

  useLayoutEffect(() => {
    heightsRef.current.clear();
    recalculate();
  }, [
    recalculate,
    selectedIdsKey,
    wordFormat,
    optionLayout,
    showStudentInfo,
    showFooter,
    showExplanation,
    showSourceReference,
    showAnswerKeyTable,
    mode,
    examHeader.studentInfoStyle,
  ]);

  useEffect(() => {
    if (typeof ResizeObserver === "undefined") return undefined;
    const observer = new ResizeObserver(() => {
      recalculate();
    });
    for (const node of nodesRef.current.values()) {
      observer.observe(node);
    }
    return () => observer.disconnect();
  }, [recalculate, pages, selectedIdsKey, showAnswerSection]);

  const itemById = useMemo(() => {
    const map = new Map<string, { question: DraftQuestion; originalIndex: number; displayIndex: number }>();
    selectedItems.forEach((entry, idx) => {
      map.set(entry.question.id, { ...entry, displayIndex: idx + 1 });
    });
    return map;
  }, [selectedItems]);

  const renderedPages = useMemo<PdfPageSlice[]>(() => {
    const assigned = new Set<string>();
    const normalized = pages.map((page) => {
      const validIds = page.questionIds.filter((id) => {
        if (!itemById.has(id) || assigned.has(id)) return false;
        assigned.add(id);
        return true;
      });
      return { ...page, questionIds: validIds };
    });
    const missing = selectedItems
      .map((entry) => entry.question.id)
      .filter((id) => !assigned.has(id));
    if (normalized.length === 0) {
      return [{ pageNumber: 1, hasHeader: true, questionIds: missing, hasAnswerKey: showAnswerSection }];
    }
    if (missing.length > 0) {
      const lastIdx = normalized.length - 1;
      normalized[lastIdx] = {
        ...normalized[lastIdx],
        questionIds: [...normalized[lastIdx].questionIds, ...missing],
      };
    }
    const hasAnyAnswerKey = normalized.some((page) => page.hasAnswerKey);
    if (showAnswerSection && !hasAnyAnswerKey) {
      normalized[normalized.length - 1] = { ...normalized[normalized.length - 1], hasAnswerKey: true };
    }
    return normalized;
  }, [pages, itemById, selectedItems, showAnswerSection]);

  useEffect(() => {
    onPageCountChange?.(renderedPages.length);
  }, [onPageCountChange, renderedPages.length]);

  const totalPages = renderedPages.length;

  return (
    <div className="h-full overflow-auto bg-slate-200/80 px-4 py-5 sm:px-6">
      <div className="mx-auto mb-4 flex max-w-[794px] flex-wrap items-center justify-between gap-2 rounded-lg border border-primary/20 bg-white/90 px-3 py-2 text-xs text-ink shadow-xs">
        <div className="flex items-center gap-2">
          <Info className="size-3.5 shrink-0 text-primary" />
          <span>
            Bôi đen chữ trên trang rồi bấm <strong>B</strong>, <strong>I</strong>,{" "}
            <strong>U</strong>, <strong>X²</strong>, <strong>X₂</strong> để định dạng như Word.
          </span>
        </div>
        <span
          data-testid="pdf-page-count-badge"
          className="shrink-0 rounded-full bg-primary/10 px-2.5 py-0.5 text-[11px] font-semibold text-primary"
        >
          Khổ A4 · {totalPages} trang
        </span>
      </div>

      <div className="mx-auto flex w-full max-w-[794px] flex-col items-center gap-6 lg:w-[794px]">
        {renderedPages.map((page, pageIndex) => (
          <div key={page.pageNumber} className="w-full">
            <div className="mb-1.5 flex items-center justify-between px-0.5 text-[11px] font-medium text-slate-600">
              <span>Trang {pageIndex + 1}</span>
              <span>
                Trang {pageIndex + 1} / {totalPages}
              </span>
            </div>
            <article
              data-pdf-page={pageIndex + 1}
              className="relative w-full rounded-[2px] border border-slate-300/90 bg-white text-[#111827] shadow-[0_6px_24px_rgba(15,23,42,0.12)]"
              style={{
                minHeight: `${A4_HEIGHT_PX}px`,
                paddingTop: `${MARGIN_TOP_PX}px`,
                paddingBottom: `${marginBottomPx}px`,
                paddingLeft: `${marginXPx}px`,
                paddingRight: `${marginXPx}px`,
              }}
            >
              {page.hasHeader && (
                <div ref={registerNode("header")} className={showStudentInfo ? "pb-[14px]" : "pb-[22px]"}>
                  <PdfPreviewHeader
                    headerStyle={wordFormat.headerStyle}
                    palette={palette}
                    blockAligns={blockAligns}
                    headerKicker={headerKicker}
                    title={title}
                    subtitle={subtitle}
                    metaLine={metaLine}
                    studentInfoText={studentInfoText}
                    showStudentInfo={showStudentInfo}
                    examHeader={examHeader}
                    onFocusTarget={onFocusTarget}
                    onHeaderKickerChange={onHeaderKickerChange}
                    onTitleChange={onTitleChange}
                    onSubtitleChange={onSubtitleChange}
                    onMetaLineChange={onMetaLineChange}
                    onStudentInfoTextChange={onStudentInfoTextChange}
                    onExamHeaderChange={onExamHeaderChange}
                  />
                </div>
              )}

              {pageIndex === 0 && selectedItems.length === 0 ? (
                <div className="rounded-lg border border-dashed border-slate-300 py-10 text-center text-sm text-muted-foreground">
                  Chưa chọn câu hỏi nào. Hãy bật lại câu hỏi ở tab <strong>Câu hỏi</strong> bên
                  trái.
                </div>
              ) : (
                page.questionIds.map((questionId, idxOnPage) => {
                  const entry = itemById.get(questionId);
                  if (!entry) return null;
                  return (
                    <div key={questionId} ref={registerNode(questionId)}>
                      <PdfQuestionBlock
                        question={entry.question}
                        originalIndex={entry.originalIndex}
                        displayIndex={entry.displayIndex}
                        totalQuestions={draftQuestions.length}
                        prefixLabel={prefixLabel}
                        optionLayout={optionLayout}
                        answerMode={answerMode}
                        palette={palette}
                        wordFormat={wordFormat}
                        bodyPx={bodyPx}
                        bodyStyle={bodyStyle}
                        calloutStyle={calloutStyle}
                        showExplanation={showExplanation}
                        showSourceReference={showSourceReference}
                        isLastOnPage={idxOnPage === page.questionIds.length - 1}
                        onFocusTarget={onFocusTarget}
                        onMoveQuestion={onMoveQuestion}
                        onPatchQuestion={onPatchQuestion}
                        onPatchOption={onPatchOption}
                      />
                    </div>
                  );
                })
              )}

              {page.hasAnswerKey && showAnswerSection && (
                <section ref={registerNode("answerKey")} className="mt-4">
                  <RichEditable
                    singleLine
                    value={answerKeyTitle}
                    onChange={onAnswerKeyTitleChange}
                    onFocus={() => onFocusTarget("answerKey")}
                    ariaLabel="Sửa tiêu đề bảng đáp án trực tiếp"
                    placeholder="+ Nhấp để nhập tiêu đề bảng đáp án (để trống nếu muốn ẩn)…"
                    className={`mb-1.5 text-[14px] font-bold ${ALIGN_CLASS[blockAligns.answerKey]}`}
                    style={{ color: palette.accent }}
                  />
                  <div className="grid grid-cols-2 border-l border-t border-[#d1d5db] sm:grid-cols-5">
                    {selectedItems.map(({ question }, idx) => {
                      const rowIndex = Math.floor(idx / 5);
                      return (
                        <div
                          key={question.id}
                          className={`border-b border-r border-[#d1d5db] px-2 py-1.5 text-center text-[12.5px] ${
                            rowIndex % 2 === 0 ? "bg-[#f1f5f9]" : "bg-white"
                          }`}
                        >
                          <span className="font-bold text-[#111827]">
                            {prefixLabel} {idx + 1}:{" "}
                          </span>
                          <span className="font-bold" style={{ color: palette.answerText }}>
                            {question.correctAnswer}
                          </span>
                        </div>
                      );
                    })}
                  </div>
                </section>
              )}

              {showFooter && (
                <footer
                  className="absolute flex items-center justify-between gap-4 border-t border-[#e5e7eb] pt-2"
                  style={{
                    bottom: `${FOOTER_BOTTOM_OFFSET_PX}px`,
                    left: `${marginXPx}px`,
                    right: `${marginXPx}px`,
                  }}
                >
                  <RichEditable
                    singleLine
                    value={footerText}
                    onChange={onFooterTextChange}
                    ariaLabel="Sửa nội dung chân trang trực tiếp"
                    placeholder="+ Nhấp để nhập chân trang trái (để trống nếu muốn ẩn)…"
                    className="text-[11.5px] text-[#4b5563]"
                  />
                  <span className="shrink-0 text-[11.5px] text-[#4b5563]">
                    Trang {pageIndex + 1} / {totalPages}
                  </span>
                </footer>
              )}
            </article>
          </div>
        ))}
      </div>
    </div>
  );
}
