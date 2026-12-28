import { describe, expect, it } from "vitest";
import {
  computeUsablePageHeightPx,
  getPaginationSignature,
  paginatePdfBlocks,
} from "@/lib/pdf-pagination";

describe("pdf-pagination", () => {
  it("returns one page with header for empty question list", () => {
    const pages = paginatePdfBlocks({
      headerHeight: 160,
      questions: [],
      answerKeyHeight: 0,
      usableHeight: computeUsablePageHeightPx(true),
    });
    expect(pages).toEqual([
      { pageNumber: 1, hasHeader: true, questionIds: [], hasAnswerKey: false },
    ]);
  });

  it("keeps all questions on page 1 when they fit within usableHeight", () => {
    const pages = paginatePdfBlocks({
      headerHeight: 180,
      questions: [
        { id: "q1", height: 200 },
        { id: "q2", height: 220 },
        { id: "q3", height: 180 },
      ],
      answerKeyHeight: 120,
      usableHeight: 992,
    });
    expect(pages).toHaveLength(1);
    expect(pages[0]).toEqual({
      pageNumber: 1,
      hasHeader: true,
      questionIds: ["q1", "q2", "q3"],
      hasAnswerKey: true,
    });
  });

  it("splits overflowing questions cleanly across multiple pages without losing IDs", () => {
    const pages = paginatePdfBlocks({
      headerHeight: 200,
      questions: [
        { id: "q1", height: 350 },
        { id: "q2", height: 350 },
        { id: "q3", height: 400 },
        { id: "q4", height: 450 },
        { id: "q5", height: 600 },
      ],
      answerKeyHeight: 0,
      usableHeight: 992,
    });
    expect(pages).toHaveLength(3);
    expect(pages[0].questionIds).toEqual(["q1", "q2"]);
    expect(pages[1].questionIds).toEqual(["q3", "q4"]);
    expect(pages[2].questionIds).toEqual(["q5"]);
    expect(pages.flatMap((page) => page.questionIds)).toEqual(["q1", "q2", "q3", "q4", "q5"]);
  });

  it("moves answer key table to a new page when remaining space is insufficient", () => {
    const pages = paginatePdfBlocks({
      headerHeight: 180,
      questions: [
        { id: "q1", height: 350 },
        { id: "q2", height: 350 },
      ],
      answerKeyHeight: 150,
      usableHeight: 992,
    });
    expect(pages).toHaveLength(2);
    expect(pages[0].hasAnswerKey).toBe(false);
    expect(pages[1]).toEqual({
      pageNumber: 2,
      hasHeader: false,
      questionIds: [],
      hasAnswerKey: true,
    });
    expect(getPaginationSignature(pages)).toBe("q1,q2|0|||1");
  });
});
