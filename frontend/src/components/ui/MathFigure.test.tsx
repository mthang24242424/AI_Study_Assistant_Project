// @vitest-environment jsdom
import "@testing-library/jest-dom/vitest";
import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { MathFigure } from "@/components/ui/MathFigure";
import { MathText } from "@/components/ui/MathText";

describe("MathText and MathFigure", () => {
  afterEach(() => cleanup());

  it("renders inline LaTeX with KaTeX and preserves plain currency text", () => {
    const { container } = render(<MathText text="Giá trị là $\frac{a\sqrt{6}}{4}$" />);
    expect(container.querySelector(".katex")).toBeInTheDocument();

    const currency = render(<MathText text="giá $5 và $10" />);
    expect(currency.container.querySelector(".katex")).not.toBeInTheDocument();
    expect(screen.getByText("giá $5 và $10")).toBeInTheDocument();
  });

  it("renders function_graph, variation_table, and geometry figures", () => {
    const { rerender, container } = render(
      <MathFigure
        figure={{
          type: "function_graph",
          expression: "x^3 - 3*x",
          x_min: -3,
          x_max: 3,
          y_min: -4,
          y_max: 4,
          caption: "Đồ thị $y = x^3 - 3x$",
        }}
      />,
    );
    expect(container.querySelector("svg path")).toBeInTheDocument();

    rerender(
      <MathFigure
        figure={{
          type: "variation_table",
          x_values: ["-\\infty", "0", "2", "+\\infty"],
          y_prime_marks: ["0", "0"],
          y_prime_signs: ["+", "-", "+"],
          y_values: ["-\\infty", "1", "-3", "+\\infty"],
          y_arrows: ["up", "down", "up"],
        }}
      />,
    );
    expect(container.querySelector("table")).toBeInTheDocument();

    rerender(
      <MathFigure
        figure={{
          type: "geometry",
          vertices: [
            { id: "A", x: 0, y: 0 },
            { id: "B", x: 4, y: 0 },
            { id: "C", x: 0, y: 3 },
          ],
          segments: [
            { from: "A", to: "B" },
            { from: "B", to: "C" },
            { from: "C", to: "A", dashed: true },
          ],
          right_angles: [{ vertex: "A", p1: "B", p2: "C" }],
        }}
      />,
    );
    expect(container.querySelectorAll("svg line")).toHaveLength(3);
  });

  it("renders function_graph with extra_expressions, dashed line, shade_x_range, and legend", () => {
    const { container } = render(
      <MathFigure
        figure={{
          type: "function_graph",
          expression: "x^2 - 4*x + 3",
          extra_expressions: [
            { expression: "x - 1", label: "y = x - 1", dashed: false },
            { expression: "2", label: "y = 2", dashed: true },
          ],
          shade_x_range: [1, 4],
          x_min: -1,
          x_max: 5,
          y_min: -2,
          y_max: 5,
          graph_points: [
            { x: 1, y: 0 },
            { x: 4, y: 3 },
          ],
        }}
      />,
    );

    const paths = container.querySelectorAll("svg path");
    // 1 shaded region + 1 main curve + 2 extra curves
    expect(paths.length).toBeGreaterThanOrEqual(4);
    expect(container.querySelector('svg path[stroke-dasharray="5 4"]')).toBeInTheDocument();
    expect(container.querySelector('svg path[fill="rgba(79, 70, 229, 0.14)"]')).toBeInTheDocument();
    expect(screen.getByText(/y = x - 1|x - 1/)).toBeInTheDocument();
    expect(screen.getByText(/y = 2/)).toBeInTheDocument();
  });
});
