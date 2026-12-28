import type { PdfPageMargin } from "@/types/quiz";

// 96 DPI equivalents of PDFBox A4 geometry (1pt = 4/3px)
export const A4_WIDTH_PX = 794;
export const A4_HEIGHT_PX = 1123;
export const MARGIN_TOP_PX = 59; // 44pt
export const MARGIN_BOTTOM_WITH_FOOTER_PX = 72; // 54pt
export const MARGIN_BOTTOM_NO_FOOTER_PX = 56; // 42pt
export const FOOTER_BOTTOM_OFFSET_PX = 24;

export const MARGIN_X_PX: Record<PdfPageMargin, number> = {
  NARROW: 43, // 32pt
  NORMAL: 61, // 46pt
  WIDE: 80, // 60pt
};

export interface PdfPageSlice {
  pageNumber: number;
  hasHeader: boolean;
  questionIds: string[];
  hasAnswerKey: boolean;
}

export interface PaginatePdfBlocksInput {
  headerHeight: number;
  questions: { id: string; height: number }[];
  answerKeyHeight: number;
  usableHeight: number;
}

export function computeUsablePageHeightPx(showFooter: boolean): number {
  return (
    A4_HEIGHT_PX -
    MARGIN_TOP_PX -
    (showFooter ? MARGIN_BOTTOM_WITH_FOOTER_PX : MARGIN_BOTTOM_NO_FOOTER_PX)
  );
}

export function paginatePdfBlocks({
  headerHeight,
  questions,
  answerKeyHeight,
  usableHeight,
}: PaginatePdfBlocksInput): PdfPageSlice[] {
  const safeUsable = Math.max(1, usableHeight);
  const pages: PdfPageSlice[] = [
    { pageNumber: 1, hasHeader: true, questionIds: [], hasAnswerKey: false },
  ];
  let current = pages[0];
  let used = Math.max(0, headerHeight);

  for (const question of questions) {
    const qHeight = Math.max(0, question.height);
    if (used > 0 && used + qHeight > safeUsable && (current.hasHeader || current.questionIds.length > 0)) {
      current = {
        pageNumber: pages.length + 1,
        hasHeader: false,
        questionIds: [],
        hasAnswerKey: false,
      };
      pages.push(current);
      used = 0;
    }
    current.questionIds.push(question.id);
    used += qHeight;
  }

  if (answerKeyHeight > 0) {
    if (used > 0 && used + answerKeyHeight > safeUsable) {
      current = {
        pageNumber: pages.length + 1,
        hasHeader: false,
        questionIds: [],
        hasAnswerKey: true,
      };
      pages.push(current);
    } else {
      current.hasAnswerKey = true;
    }
  }

  return pages;
}

export function getPaginationSignature(pages: PdfPageSlice[]): string {
  return pages
    .map((page) => `${page.questionIds.join(",")}|${page.hasAnswerKey ? 1 : 0}`)
    .join("||");
}
