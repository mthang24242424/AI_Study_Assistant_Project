import { describe, expect, it } from "vitest";
import { sanitizeLatexForPlainText } from "@/lib/pdf-rich-text";

describe("sanitizeLatexForPlainText", () => {
  it("converts inline fractions, inequalities, square roots and arrows to readable Unicode", () => {
    expect(sanitizeLatexForPlainText("$N(t) = 1000 + \\frac{100t}{100 + t^2}$")).toBe(
      "N(t) = 1000 + 100t/(100 + t²)",
    );
    expect(sanitizeLatexForPlainText("với $t \\ge 0$")).toBe("với t ≥ 0");
    expect(sanitizeLatexForPlainText("$t = 10\\sqrt{3}$ giây")).toBe("t = 10√3 giây");
    expect(
      sanitizeLatexForPlainText(
        "$N'(t) = \\frac{100(100 - t^2)}{(100 + t^2)^2} = 0 \\Rightarrow t = 10$",
      ),
    ).toBe("N'(t) = (100(100 - t²))/((100 + t²)²) = 0 ⇒ t = 10");
  });

  it("handles setminus, max/min, ellipses and chemical subscripts", () => {
    expect(sanitizeLatexForPlainText("$\\mathbb{R} \\setminus \\{-1\\}$")).toBe("ℝ \\ {-1}");
    expect(sanitizeLatexForPlainText("$S_\\max$ và $S_\\min$")).toBe("S_max và S_min");
    expect(sanitizeLatexForPlainText("$S_{\\max}$")).toBe("S_max");
    expect(sanitizeLatexForPlainText("$1 + 2 + \\cdots + n$")).toBe("1 + 2 + ... + n");
    expect(sanitizeLatexForPlainText("$H_2O$ và $CO_2$")).toBe("H₂O và CO₂");
  });

  it("preserves currency ranges without math syntax", () => {
    expect(sanitizeLatexForPlainText("giá $5 và $10")).toBe("giá $5 và $10");
    expect(sanitizeLatexForPlainText("")).toBe("");
  });
});
