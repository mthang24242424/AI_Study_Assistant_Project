import { describe, expect, it } from "vitest";
import { extractDocumentHeadings, extractFocusedSection } from "@/lib/text-focus";

describe("text-focus", () => {
  it("extracts chapter and lesson headings cleanly", () => {
    const sample = [
      "LỜI NÓI ĐẦU",
      "Chương 1: Giới thiệu chung về thế giới sống",
      "Nội dung mở đầu...",
      "Bài 1: Các cấp độ tổ chức của thế giới sống",
      "Nội dung bài 1...",
      "Chương 2: Thành phần hóa học của tế bào",
    ].join("\n");

    expect(extractDocumentHeadings(sample)).toEqual([
      "Chương 1: Giới thiệu chung về thế giới sống",
      "Bài 1: Các cấp độ tổ chức của thế giới sống",
      "Chương 2: Thành phần hóa học của tế bào",
    ]);
  });

  it("extracts section starting at the matched chapter or keyword", () => {
    const sample =
      "Phần mở đầu dài.\n\nChương 2: Chuẩn hóa dữ liệu\n1NF loại bỏ thuộc tính đa trị.\n2NF loại bỏ phụ thuộc bộ phận.";
    const result = extractFocusedSection(sample, "Chương 2", 500);

    expect(result.matchedFocus).toBe(true);
    expect(result.text.startsWith("Chương 2: Chuẩn hóa dữ liệu")).toBe(true);
    expect(result.text).toContain("2NF loại bỏ phụ thuộc bộ phận");
  });

  it("combines multiple comma-separated chapters in one request", () => {
    const sample = [
      "Chương 1: Tế bào\nTế bào là đơn vị cơ bản.",
      "Chương 2: Quang hợp\nQuang hợp tạo chất hữu cơ.",
      "Chương 3: Hô hấp\nHô hấp giải phóng năng lượng ATP.",
    ].join("\n\n");

    const result = extractFocusedSection(sample, "Chương 1, Chương 2, Chương 3", 1500);
    expect(result.matchedFocus).toBe(true);
    expect(result.text).toContain("Chương 1: Tế bào");
    expect(result.text).toContain("Chương 2: Quang hợp");
    expect(result.text).toContain("Chương 3: Hô hấp");
  });

  it("handles natural-language synthesis phrases like 'tổng hợp cả 3 chương'", () => {
    const sample =
      "Chương 1: Mở đầu\nNội dung 1.\n\nChương 2: Giữa\nNội dung 2.\n\nChương 3: Cuối\nNội dung 3.";
    const result = extractFocusedSection(sample, "tổng hợp cả 3 chương", 1500);
    expect(result.matchedFocus).toBe(true);
    expect(result.text).toContain("Chương 1");
    expect(result.text).toContain("Chương 3");
  });

  it("reports matchedFocus=false when specific keyword is missing", () => {
    const result = extractFocusedSection("Nội dung về mạng máy tính", "Quang hợp", 500);
    expect(result.matchedFocus).toBe(false);
  });
});
