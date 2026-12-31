import { describe, expect, it } from "vitest";

import { hasMathMarkup, splitMathSegments } from "./MathText";

describe("splitMathSegments", () => {
  it("parses inline inequalities starting with a digit like $0 < m < 4$", () => {
    expect(splitMathSegments("$0 < m < 4$")).toEqual([
      { kind: "inline", value: "0 < m < 4" },
    ]);
  });

  it("parses arithmetic, single numbers, and display math", () => {
    expect(splitMathSegments("Kết quả $1 + 2 = 3$ và $11$")).toEqual([
      { kind: "text", value: "Kết quả " },
      { kind: "inline", value: "1 + 2 = 3" },
      { kind: "text", value: " và " },
      { kind: "inline", value: "11" },
    ]);
    expect(splitMathSegments("$$x^2 + 1$$")).toEqual([
      { kind: "display", value: "x^2 + 1" },
    ]);
  });

  it("parses \\(...\\) inline and \\[...\\] display delimiters", () => {
    expect(splitMathSegments("Cho \\(f(x) = \\frac{1}{x}\\) và \\[I = \\int_0^1 x\\,dx\\]")).toEqual([
      { kind: "text", value: "Cho " },
      { kind: "inline", value: "f(x) = \\frac{1}{x}" },
      { kind: "text", value: " và " },
      { kind: "display", value: "I = \\int_0^1 x\\,dx" },
    ]);
  });

  it("detects math markup across supported delimiters", () => {
    expect(hasMathMarkup("Giá trị $x$")).toBe(true);
    expect(hasMathMarkup("Cho \\(a + b\\)")).toBe(true);
    expect(hasMathMarkup("Tính \\[x^2\\]")).toBe(true);
    expect(hasMathMarkup("Văn bản thuần tiếng Việt")).toBe(false);
    expect(hasMathMarkup(null)).toBe(false);
  });

  it("handles multi-line Vietnamese math text cleanly", () => {
    const input = "Cho hàm số $y = f(x)$.\n- Với $x < 0$ thì $f'(x) > 0$.";
    expect(splitMathSegments(input)).toEqual([
      { kind: "text", value: "Cho hàm số " },
      { kind: "inline", value: "y = f(x)" },
      { kind: "text", value: ".\n- Với " },
      { kind: "inline", value: "x < 0" },
      { kind: "text", value: " thì " },
      { kind: "inline", value: "f'(x) > 0" },
      { kind: "text", value: "." },
    ]);
  });

  it("keeps plain currency ranges as text", () => {
    expect(splitMathSegments("Giá từ $5 đến $10")).toEqual([
      { kind: "text", value: "Giá từ $" },
      { kind: "text", value: "5 đến $" },
      { kind: "text", value: "10" },
    ]);
    expect(splitMathSegments("Mua $100 và $200")).toEqual([
      { kind: "text", value: "Mua $" },
      { kind: "text", value: "100 và $" },
      { kind: "text", value: "200" },
    ]);
  });
});
