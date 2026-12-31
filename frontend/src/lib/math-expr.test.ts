import { describe, expect, it } from "vitest";
import { evaluateMathExpr } from "@/lib/math-expr";

describe("evaluateMathExpr", () => {
  it("evaluates polynomials with implicit multiplication and powers", () => {
    expect(evaluateMathExpr("x^3 - 3x + 1", 2)).toBeCloseTo(3);
    expect(evaluateMathExpr("y = -x^2 + 2x", 1)).toBeCloseTo(1);
    expect(evaluateMathExpr("2(x + 1)", 3)).toBeCloseTo(8);
  });

  it("evaluates rational, trigonometric, and root expressions", () => {
    expect(evaluateMathExpr("(2x - 1)/(x - 1)", 3)).toBeCloseTo(2.5);
    expect(evaluateMathExpr("sin(pi/2) + cos(0)", 0)).toBeCloseTo(2);
    expect(evaluateMathExpr("sqrt(x)", 9)).toBeCloseTo(3);
  });

  it("returns NaN safely on invalid input", () => {
    expect(Number.isNaN(evaluateMathExpr("foo(x)", 1))).toBe(true);
    expect(Number.isNaN(evaluateMathExpr("", 1))).toBe(true);
  });
});
