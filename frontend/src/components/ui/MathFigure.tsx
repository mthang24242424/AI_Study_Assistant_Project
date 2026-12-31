import { useMemo } from "react";
import { MathText } from "@/components/ui/MathText";
import { compileMathExpr } from "@/lib/math-expr";
import type {
  FunctionGraphFigure,
  GeometryFigure,
  GraphExtraCurve,
  QuestionFigure,
  VariationTableFigure,
} from "@/types/figure";

const EXTRA_CURVE_COLORS = ["#059669", "#d97706", "#dc2626", "#7c3aed"] as const;

interface NormalizedExtraCurve {
  expression: string;
  label: string;
  dashed: boolean;
}

function normalizeExtraCurves(
  raw: FunctionGraphFigure["extra_expressions"],
): NormalizedExtraCurve[] {
  if (!raw || raw.length === 0) return [];
  const out: NormalizedExtraCurve[] = [];
  for (const item of raw) {
    if (typeof item === "string") {
      const expr = item.trim();
      if (expr) out.push({ expression: expr, label: "", dashed: false });
    } else if (item && typeof item === "object") {
      const expr = (item as GraphExtraCurve).expression?.trim() ?? "";
      if (expr) {
        out.push({
          expression: expr,
          label: item.label?.trim() ?? "",
          dashed: Boolean(item.dashed),
        });
      }
    }
  }
  return out;
}

function buildGraphCurvePath(
  expression: string,
  asymptotesX: number[],
  xMin: number,
  xMax: number,
  yMin: number,
  yMax: number,
  pad: number,
  innerW: number,
  innerH: number,
): string {
  const fn = compileMathExpr(expression);
  if (!fn) return "";
  const samples = 320;
  const ySpan = yMax - yMin;
  const yLimitTop = yMax + ySpan * 0.25;
  const yLimitBot = yMin - ySpan * 0.25;

  let d = "";
  let penDown = false;
  let prevY = 0;

  for (let i = 0; i <= samples; i++) {
    const x = xMin + (i / samples) * (xMax - xMin);
    const nearAsymptote = asymptotesX.some((ax) => Math.abs(x - ax) < (xMax - xMin) / samples);
    if (nearAsymptote) {
      penDown = false;
      continue;
    }
    const y = fn(x);
    if (!Number.isFinite(y) || y > yLimitTop || y < yLimitBot) {
      penDown = false;
      continue;
    }
    if (penDown && Math.abs(y - prevY) > ySpan * 0.85) {
      penDown = false;
    }
    const sx = (pad + ((x - xMin) / (xMax - xMin)) * innerW).toFixed(2);
    const sy = (pad + ((yMax - y) / (yMax - yMin)) * innerH).toFixed(2);
    d += penDown ? ` L ${sx} ${sy}` : ` M ${sx} ${sy}`;
    penDown = true;
    prevY = y;
  }
  return d.trim();
}

function buildShadedRegionPath(
  exprA: string,
  exprB: string | null,
  range: number[] | null | undefined,
  xMin: number,
  xMax: number,
  yMin: number,
  yMax: number,
  pad: number,
  innerW: number,
  innerH: number,
): string {
  if (!range || range.length !== 2) return "";
  const rawA = range[0];
  const rawB = range[1];
  if (!Number.isFinite(rawA) || !Number.isFinite(rawB) || rawA >= rawB) return "";
  const sa = Math.max(xMin, rawA);
  const sb = Math.min(xMax, rawB);
  if (sa >= sb) return "";

  const fnA = compileMathExpr(exprA);
  const fnB = exprB ? compileMathExpr(exprB) : () => 0;
  if (!fnA || !fnB) return "";

  const steps = 100;
  const upper: string[] = [];
  const lower: string[] = [];
  for (let i = 0; i <= steps; i++) {
    const x = sa + (i / steps) * (sb - sa);
    const ya = fnA(x);
    const yb = fnB(x);
    if (!Number.isFinite(ya) || !Number.isFinite(yb)) continue;
    const sx = (pad + ((x - xMin) / (xMax - xMin)) * innerW).toFixed(2);
    const syA = (pad + ((yMax - ya) / (yMax - yMin)) * innerH).toFixed(2);
    const syB = (pad + ((yMax - yb) / (yMax - yMin)) * innerH).toFixed(2);
    upper.push(`${sx} ${syA}`);
    lower.push(`${sx} ${syB}`);
  }
  if (upper.length < 2) return "";
  const reversedLower = lower.toReversed();
  return `M ${upper.join(" L ")} L ${reversedLower.join(" L ")} Z`;
}

function formatLegendText(label: string): string {
  if (label.includes("$")) return label;
  return /[\\^_]/.test(label) ? `$${label}$` : label;
}

function FunctionGraphSvg({ figure }: { figure: FunctionGraphFigure }) {
  const xMin = figure.x_min ?? -4;
  const xMax = figure.x_max ?? 4;
  const yMin = figure.y_min ?? -4;
  const yMax = figure.y_max ?? 4;

  const width = 340;
  const height = 260;
  const pad = 28;
  const innerW = width - pad * 2;
  const innerH = height - pad * 2;

  const mapX = (x: number) => pad + ((x - xMin) / (xMax - xMin)) * innerW;
  const mapY = (y: number) => pad + ((yMax - y) / (yMax - yMin)) * innerH;

  const extraCurves = useMemo(
    () => normalizeExtraCurves(figure.extra_expressions),
    [figure.extra_expressions],
  );

  const pathData = useMemo(
    () =>
      buildGraphCurvePath(
        figure.expression,
        figure.asymptotes_x ?? [],
        xMin,
        xMax,
        yMin,
        yMax,
        pad,
        innerW,
        innerH,
      ),
    [figure.expression, figure.asymptotes_x, xMin, xMax, yMin, yMax, innerW, innerH],
  );

  const extraPaths = useMemo(
    () =>
      extraCurves.map((curve) => ({
        ...curve,
        d: buildGraphCurvePath(
          curve.expression,
          figure.asymptotes_x ?? [],
          xMin,
          xMax,
          yMin,
          yMax,
          pad,
          innerW,
          innerH,
        ),
      })),
    [extraCurves, figure.asymptotes_x, xMin, xMax, yMin, yMax, innerW, innerH],
  );

  const shadedPath = useMemo(
    () =>
      buildShadedRegionPath(
        figure.expression,
        extraCurves[0]?.expression ?? null,
        figure.shade_x_range,
        xMin,
        xMax,
        yMin,
        yMax,
        pad,
        innerW,
        innerH,
      ),
    [figure.expression, extraCurves, figure.shade_x_range, xMin, xMax, yMin, yMax, innerW, innerH],
  );

  const legendItems = extraPaths.filter((item) => item.label.length > 0);

  const xAxisY = Math.min(height - pad, Math.max(pad, mapY(0)));
  const yAxisX = Math.min(width - pad, Math.max(pad, mapX(0)));
  const clipId = `graph-clip-${figure.expression.length}-${xMin}-${xMax}`;

  const xTickStep = Math.max(1, Math.ceil((xMax - xMin) / 8));
  const yTickStep = Math.max(1, Math.ceil((yMax - yMin) / 6));
  const xTicks: number[] = [];
  for (let gx = Math.ceil(xMin); gx <= Math.floor(xMax); gx++) {
    if (gx !== 0 && gx % xTickStep === 0 && gx > xMin + 0.15 && gx < xMax - 0.15) {
      xTicks.push(gx);
    }
  }
  const yTicks: number[] = [];
  for (let gy = Math.ceil(yMin); gy <= Math.floor(yMax); gy++) {
    if (gy !== 0 && gy % yTickStep === 0 && gy > yMin + 0.15 && gy < yMax - 0.15) {
      yTicks.push(gy);
    }
  }

  return (
    <div className="mx-auto w-full max-w-[360px]">
      <svg
        viewBox={`0 0 ${width} ${height}`}
        className="w-full rounded-xl border bg-white text-slate-900"
        role="img"
        aria-label={figure.caption ?? `Đồ thị hàm số y = ${figure.expression}`}
      >
        <defs>
          <clipPath id={clipId}>
            <rect x={pad} y={pad} width={innerW} height={innerH} />
          </clipPath>
        </defs>

        {/* Grid */}
      {Array.from({ length: Math.floor(xMax) - Math.ceil(xMin) + 1 }, (_, i) => Math.ceil(xMin) + i).map((gx) => (
        <line
          key={`gx-${gx}`}
          x1={mapX(gx)}
          y1={pad}
          x2={mapX(gx)}
          y2={height - pad}
          stroke="#e2e8f0"
          strokeWidth={0.75}
        />
      ))}
      {Array.from({ length: Math.floor(yMax) - Math.ceil(yMin) + 1 }, (_, i) => Math.ceil(yMin) + i).map((gy) => (
        <line
          key={`gy-${gy}`}
          x1={pad}
          y1={mapY(gy)}
          x2={width - pad}
          y2={mapY(gy)}
          stroke="#e2e8f0"
          strokeWidth={0.75}
        />
      ))}

      {/* Shaded region (drawn behind axes & curves) */}
      {shadedPath && (
        <path
          d={shadedPath}
          fill="rgba(79, 70, 229, 0.14)"
          stroke="none"
          clipPath={`url(#${clipId})`}
        />
      )}

      {/* Axes */}
      <line x1={pad - 6} y1={xAxisY} x2={width - pad + 10} y2={xAxisY} stroke="#1e293b" strokeWidth={1.3} />
      <polygon points={`${width - pad + 14},${xAxisY} ${width - pad + 7},${xAxisY - 3.5} ${width - pad + 7},${xAxisY + 3.5}`} fill="#1e293b" />
      <text x={width - pad + 14} y={xAxisY + 14} fontSize="11" fontStyle="italic" fill="#1e293b">x</text>

      <line x1={yAxisX} y1={height - pad + 6} x2={yAxisX} y2={pad - 10} stroke="#1e293b" strokeWidth={1.3} />
      <polygon points={`${yAxisX},${pad - 14} ${yAxisX - 3.5},${pad - 7} ${yAxisX + 3.5},${pad - 7}`} fill="#1e293b" />
      <text x={yAxisX + 8} y={pad - 8} fontSize="11" fontStyle="italic" fill="#1e293b">y</text>

      {xMin <= 0 && xMax >= 0 && yMin <= 0 && yMax >= 0 && (
        <text x={yAxisX - 11} y={xAxisY + 13} fontSize="10" fill="#334155">O</text>
      )}

      {/* Axis ticks & labels */}
      {xTicks.map((tx) => {
        const px = mapX(tx);
        const labelY = height - pad - xAxisY < 16 ? xAxisY - 6 : xAxisY + 12;
        return (
          <g key={`tx-${tx}`}>
            <line x1={px} y1={xAxisY - 3} x2={px} y2={xAxisY + 3} stroke="#1e293b" strokeWidth={0.9} />
            <text x={px} y={labelY} fontSize="9" textAnchor="middle" fill="#334155">{tx}</text>
          </g>
        );
      })}
      {yTicks.map((ty) => {
        const py = mapY(ty);
        const placeRight = yAxisX - pad < 18;
        return (
          <g key={`ty-${ty}`}>
            <line x1={yAxisX - 3} y1={py} x2={yAxisX + 3} y2={py} stroke="#1e293b" strokeWidth={0.9} />
            <text
              x={placeRight ? yAxisX + 6 : yAxisX - 6}
              y={py + 3}
              fontSize="9"
              textAnchor={placeRight ? "start" : "end"}
              fill="#334155"
            >
              {ty}
            </text>
          </g>
        );
      })}

      {/* Asymptotes */}
      {(figure.asymptotes_x ?? []).map((ax, i) => (
        <line
          key={`ax-${i}`}
          x1={mapX(ax)}
          y1={pad}
          x2={mapX(ax)}
          y2={height - pad}
          stroke="#64748b"
          strokeWidth={1}
          strokeDasharray="4 4"
        />
      ))}
      {(figure.asymptotes_y ?? []).map((ay, i) => (
        <line
          key={`ay-${i}`}
          x1={pad}
          y1={mapY(ay)}
          x2={width - pad}
          y2={mapY(ay)}
          stroke="#64748b"
          strokeWidth={1}
          strokeDasharray="4 4"
        />
      ))}

      {/* Curves */}
      {pathData && (
        <path
          d={pathData}
          fill="none"
          stroke="#4f46e5"
          strokeWidth={2}
          clipPath={`url(#${clipId})`}
        />
      )}
      {extraPaths.map((curve, idx) =>
        curve.d ? (
          <path
            key={`extra-${idx}`}
            d={curve.d}
            fill="none"
            stroke={EXTRA_CURVE_COLORS[idx % EXTRA_CURVE_COLORS.length]}
            strokeWidth={1.8}
            strokeDasharray={curve.dashed ? "5 4" : undefined}
            clipPath={`url(#${clipId})`}
          />
        ) : null,
      )}

      {/* Key points */}
      {(figure.graph_points ?? []).map((pt, i) => {
        const px = mapX(pt.x);
        const py = mapY(pt.y);
        return (
          <g key={`pt-${i}`}>
            <line x1={px} y1={py} x2={px} y2={xAxisY} stroke="#94a3b8" strokeWidth={0.8} strokeDasharray="3 3" />
            <line x1={px} y1={py} x2={yAxisX} y2={py} stroke="#94a3b8" strokeWidth={0.8} strokeDasharray="3 3" />
            <circle cx={px} cy={py} r={3} fill="#4f46e5" />
            {pt.label && (
              <text x={px + 6} y={py - 6} fontSize="10" fill="#1e293b">
                {pt.label}
              </text>
            )}
          </g>
        );
      })}
      </svg>
      {legendItems.length > 0 && (
        <div className="mt-1.5 flex flex-wrap items-center justify-center gap-x-4 gap-y-1 text-xs text-slate-700">
          {legendItems.map((item, idx) => {
            const colorIndex = extraPaths.indexOf(item);
            const color = EXTRA_CURVE_COLORS[colorIndex % EXTRA_CURVE_COLORS.length];
            return (
              <span key={`legend-${idx}`} className="inline-flex items-center gap-1.5">
                <svg width="16" height="6" viewBox="0 0 16 6" aria-hidden="true">
                  <line
                    x1="0"
                    y1="3"
                    x2="16"
                    y2="3"
                    stroke={color}
                    strokeWidth="2"
                    strokeDasharray={item.dashed ? "4 3" : undefined}
                  />
                </svg>
                <MathText text={formatLegendText(item.label)} />
              </span>
            );
          })}
        </div>
      )}
    </div>
  );
}

function normalizeVariationSign(rawSign: string, arrow: string): string {
  const s = rawSign.trim().replace(/[−–]/g, "-");
  if (s === "+" || s === "-") return s;
  const a = arrow.trim().toLowerCase();
  if (a.includes("up") || a === "↗") return "+";
  if (a.includes("down") || a === "↘") return "-";
  return "";
}

function VariationTableView({ figure }: { figure: VariationTableFigure }) {
  const xVals = figure.x_values ?? [];
  const marks = figure.y_prime_marks ?? [];
  const signs = figure.y_prime_signs ?? [];
  const yVals = figure.y_values ?? [];
  const arrows = figure.y_arrows ?? [];

  const cols = xVals.length;
  if (cols < 2) return null;

  return (
    <div className="mx-auto overflow-x-auto">
      <table className="mx-auto border-collapse border border-slate-700 bg-white text-sm text-slate-900">
        <tbody>
          <tr className="border-b border-slate-700">
            <th className="w-12 border-r border-slate-700 px-3 py-2 font-serif italic">x</th>
            {xVals.map((val, i) => (
              <td key={`x-${i}`} className="px-4 py-2 text-center">
                <MathText text={val.includes("$") ? val : `$${val}$`} />
              </td>
            ))}
          </tr>
          <tr className="border-b border-slate-700">
            <th className="border-r border-slate-700 px-3 py-2 font-serif italic">y'</th>
            {xVals.map((_, i) => {
              const isEdge = i === 0 || i === cols - 1;
              const mark = !isEdge ? (marks[i - 1] ?? "") : "";
              const signAfter =
                i < cols - 1
                  ? normalizeVariationSign(signs[i] ?? "", arrows[i] ?? "")
                  : "";
              return (
                <td key={`yp-${i}`} className="px-3 py-2 text-center">
                  <div className="flex items-center justify-center gap-4">
                    {mark === "||" ? (
                      <span className="font-bold text-slate-700">‖</span>
                    ) : (
                      <span>{mark}</span>
                    )}
                    {signAfter && <span className="font-semibold">{signAfter}</span>}
                  </div>
                </td>
              );
            })}
          </tr>
          <tr>
            <th className="border-r border-slate-700 px-3 py-4 font-serif italic">y</th>
            {yVals.map((val, i) => {
              const isEdge = i === 0 || i === cols - 1;
              const isDoubleBar = !isEdge && marks[i - 1] === "||";
              const arrow = i < yVals.length - 1 ? (arrows[i] ?? "") : "";
              const isUp = arrow.toLowerCase().includes("up") || arrow === "↗";
              const isDown = arrow.toLowerCase().includes("down") || arrow === "↘";
              const splitParts = isDoubleBar && val.includes("|") ? val.split("|", 2) : null;
              return (
                <td key={`y-${i}`} className="px-4 py-3 text-center align-middle">
                  <div className="flex items-center justify-center gap-2.5">
                    {splitParts ? (
                      <span className="inline-flex items-center gap-2">
                        <MathText
                          text={splitParts[0].trim().includes("$") ? splitParts[0].trim() : `$${splitParts[0].trim()}$`}
                        />
                        <span className="font-bold text-slate-700">‖</span>
                        <MathText
                          text={splitParts[1].trim().includes("$") ? splitParts[1].trim() : `$${splitParts[1].trim()}$`}
                        />
                      </span>
                    ) : isDoubleBar ? (
                      <span className="inline-flex items-center gap-2">
                        <span className="font-bold text-slate-700">‖</span>
                        <MathText text={val.includes("$") ? val : `$${val}$`} />
                      </span>
                    ) : (
                      <MathText text={val.includes("$") ? val : `$${val}$`} />
                    )}
                    {(isUp || isDown) && (
                      <svg width="26" height="22" viewBox="0 0 26 22" aria-hidden="true">
                        {isUp ? (
                          <path d="M2 19 L23 3 M17 3 L23 3 L22 9" fill="none" stroke="#1e293b" strokeWidth="1.5" />
                        ) : (
                          <path d="M2 3 L23 19 M17 19 L23 19 L22 13" fill="none" stroke="#1e293b" strokeWidth="1.5" />
                        )}
                      </svg>
                    )}
                  </div>
                </td>
              );
            })}
          </tr>
        </tbody>
      </table>
    </div>
  );
}

function GeometrySvg({ figure }: { figure: GeometryFigure }) {
  const vertices = figure.vertices ?? [];
  const vertexMap = new Map(vertices.map((v) => [v.id, v]));

  const bounds = useMemo(() => {
    const verts = figure.vertices ?? [];
    let minX = Number.POSITIVE_INFINITY;
    let maxX = Number.NEGATIVE_INFINITY;
    let minY = Number.POSITIVE_INFINITY;
    let maxY = Number.NEGATIVE_INFINITY;
    for (const v of verts) {
      minX = Math.min(minX, v.x);
      maxX = Math.max(maxX, v.x);
      minY = Math.min(minY, v.y);
      maxY = Math.max(maxY, v.y);
    }
    for (const c of figure.circles ?? []) {
      minX = Math.min(minX, c.cx - c.r);
      maxX = Math.max(maxX, c.cx + c.r);
      minY = Math.min(minY, c.cy - c.r);
      maxY = Math.max(maxY, c.cy + c.r);
    }
    if (!Number.isFinite(minX)) return { minX: 0, minY: 0, width: 100, height: 100 };
    const spanX = Math.max(1, maxX - minX);
    const spanY = Math.max(1, maxY - minY);
    const padX = spanX * 0.22;
    const padY = spanY * 0.22;
    return {
      minX: minX - padX,
      minY: minY - padY,
      width: spanX + padX * 2,
      height: spanY + padY * 2,
    };
  }, [figure.vertices, figure.circles]);

  const strokeUnit = Math.max(bounds.width, bounds.height) * 0.008;
  const fontSize = Math.max(bounds.width, bounds.height) * 0.065;

  return (
    <svg
      viewBox={`${bounds.minX} ${bounds.minY} ${bounds.width} ${bounds.height}`}
      className="mx-auto w-full max-w-[340px] rounded-xl border bg-white text-slate-900"
      role="img"
      aria-label={figure.caption ?? "Hình vẽ minh họa hình học"}
    >
      {(figure.circles ?? []).map((c, i) => (
        <circle
          key={`c-${i}`}
          cx={c.cx}
          cy={c.cy}
          r={c.r}
          fill="none"
          stroke="#1e293b"
          strokeWidth={strokeUnit}
          strokeDasharray={c.dashed ? `${strokeUnit * 3} ${strokeUnit * 2.5}` : undefined}
        />
      ))}

      {(figure.segments ?? []).map((seg, i) => {
        const a = vertexMap.get(seg.from);
        const b = vertexMap.get(seg.to);
        if (!a || !b) return null;
        return (
          <line
            key={`s-${i}`}
            x1={a.x}
            y1={a.y}
            x2={b.x}
            y2={b.y}
            stroke="#1e293b"
            strokeWidth={strokeUnit}
            strokeDasharray={seg.dashed ? `${strokeUnit * 3} ${strokeUnit * 2.5}` : undefined}
          />
        );
      })}

      {(figure.right_angles ?? []).map((ra, i) => {
        const v = vertexMap.get(ra.vertex);
        const p1 = vertexMap.get(ra.p1);
        const p2 = vertexMap.get(ra.p2);
        if (!v || !p1 || !p2) return null;
        const size = strokeUnit * 4.5;
        const d1 = Math.hypot(p1.x - v.x, p1.y - v.y) || 1;
        const d2 = Math.hypot(p2.x - v.x, p2.y - v.y) || 1;
        const u1x = ((p1.x - v.x) / d1) * size;
        const u1y = ((p1.y - v.y) / d1) * size;
        const u2x = ((p2.x - v.x) / d2) * size;
        const u2y = ((p2.y - v.y) / d2) * size;
        return (
          <path
            key={`ra-${i}`}
            d={`M ${v.x + u1x} ${v.y + u1y} L ${v.x + u1x + u2x} ${v.y + u1y + u2y} L ${v.x + u2x} ${v.y + u2y}`}
            fill="none"
            stroke="#4f46e5"
            strokeWidth={strokeUnit * 0.8}
          />
        );
      })}

      {vertices.map((v) => (
        <g key={v.id}>
          <circle cx={v.x} cy={v.y} r={strokeUnit * 1.4} fill="#1e293b" />
          <text
            x={v.x + (v.label_dx ?? strokeUnit * 3)}
            y={v.y + (v.label_dy ?? -strokeUnit * 2.5)}
            fontSize={fontSize}
            fontWeight="600"
            fill="#1e293b"
          >
            {v.label ?? v.id}
          </text>
        </g>
      ))}
    </svg>
  );
}

export function MathFigure({ figure }: { figure?: QuestionFigure | null }) {
  if (!figure) return null;
  return (
    <figure className="my-3 rounded-2xl border bg-muted/20 p-3">
      {figure.type === "function_graph" && <FunctionGraphSvg figure={figure} />}
      {figure.type === "variation_table" && <VariationTableView figure={figure} />}
      {figure.type === "geometry" && <GeometrySvg figure={figure} />}
      {figure.caption && (
        <figcaption className="mt-2 text-center text-xs text-muted-foreground">
          <MathText text={figure.caption} />
        </figcaption>
      )}
    </figure>
  );
}
