import { renderToString } from "katex";
import { Fragment, useMemo } from "react";

interface TextSegment {
  kind: "text" | "inline" | "display";
  value: string;
}

export function hasMathMarkup(text: string | null | undefined): boolean {
  if (!text) return false;
  return text.includes("$") || text.includes("\\(") || text.includes("\\[");
}

function findNextDelimiter(input: string, from: number): { index: number; type: "dollar" | "paren" | "bracket" } | null {
  const dollarIdx = input.indexOf("$", from);
  const parenIdx = input.indexOf("\\(", from);
  const bracketIdx = input.indexOf("\\[", from);

  let best: { index: number; type: "dollar" | "paren" | "bracket" } | null = null;
  if (dollarIdx >= 0) best = { index: dollarIdx, type: "dollar" };
  if (parenIdx >= 0 && (!best || parenIdx < best.index)) best = { index: parenIdx, type: "paren" };
  if (bracketIdx >= 0 && (!best || bracketIdx < best.index)) best = { index: bracketIdx, type: "bracket" };
  return best;
}

export function splitMathSegments(input: string): TextSegment[] {
  const segments: TextSegment[] = [];
  let cursor = 0;

  while (cursor < input.length) {
    const next = findNextDelimiter(input, cursor);
    if (!next) {
      segments.push({ kind: "text", value: input.slice(cursor) });
      break;
    }

    const { index: delimIdx, type } = next;

    // Display math \[...\]
    if (type === "bracket") {
      const closeIdx = input.indexOf("\\]", delimIdx + 2);
      if (closeIdx > delimIdx + 2) {
        if (delimIdx > cursor) {
          segments.push({ kind: "text", value: input.slice(cursor, delimIdx) });
        }
        segments.push({ kind: "display", value: input.slice(delimIdx + 2, closeIdx).trim() });
        cursor = closeIdx + 2;
        continue;
      }
      segments.push({ kind: "text", value: input.slice(cursor, delimIdx + 2) });
      cursor = delimIdx + 2;
      continue;
    }

    // Inline math \(...\)
    if (type === "paren") {
      const closeIdx = input.indexOf("\\)", delimIdx + 2);
      if (closeIdx > delimIdx + 2) {
        const inner = input.slice(delimIdx + 2, closeIdx).trim();
        if (inner.length > 0) {
          if (delimIdx > cursor) {
            segments.push({ kind: "text", value: input.slice(cursor, delimIdx) });
          }
          segments.push({ kind: "inline", value: inner });
          cursor = closeIdx + 2;
          continue;
        }
      }
      segments.push({ kind: "text", value: input.slice(cursor, delimIdx + 2) });
      cursor = delimIdx + 2;
      continue;
    }

    // Display math $$...$$
    if (input[delimIdx + 1] === "$") {
      const closeIdx = input.indexOf("$$", delimIdx + 2);
      if (closeIdx > delimIdx + 2) {
        if (delimIdx > cursor) {
          segments.push({ kind: "text", value: input.slice(cursor, delimIdx) });
        }
        segments.push({ kind: "display", value: input.slice(delimIdx + 2, closeIdx).trim() });
        cursor = closeIdx + 2;
        continue;
      }
    }

    // Inline math $...$ (avoid matching currency like "$5 và $10")
    const nextChar = input[delimIdx + 1];
    if (nextChar && nextChar !== " " && nextChar !== "\n" && nextChar !== "$") {
      const closeIdx = findClosingInlineDollar(input, delimIdx + 1);
      if (closeIdx > delimIdx + 1) {
        const inner = input.slice(delimIdx + 1, closeIdx);
        const hasMathSyntax = /[=<>+\-*/^_\\|()[\]{}≤≥≠∈∉⊂⊃∪∩∞π°]/.test(inner);
        const looksLikeCurrency =
          !hasMathSyntax &&
          /^\d+(?:[.,]\d+)?(?:\s+(?:và|hoặc|đến|tới|đ|vnd|usd|đô|triệu|nghìn|tỷ|k)\b|\s+\p{L})/iu.test(
            inner,
          );
        if (!looksLikeCurrency && !inner.endsWith(" ")) {
          if (delimIdx > cursor) {
            segments.push({ kind: "text", value: input.slice(cursor, delimIdx) });
          }
          segments.push({ kind: "inline", value: inner });
          cursor = closeIdx + 1;
          continue;
        }
      }
    }

    segments.push({ kind: "text", value: input.slice(cursor, delimIdx + 1) });
    cursor = delimIdx + 1;
  }

  return segments;
}

function findClosingInlineDollar(input: string, from: number): number {
  for (let i = from; i < input.length; i++) {
    const ch = input[i];
    if (ch === "\n") return -1;
    if (ch === "\\" && i + 1 < input.length) {
      i++;
      continue;
    }
    if (ch === "$") return i;
  }
  return -1;
}

export function MathText({ text, className }: { text: string; className?: string }) {
  const rendered = useMemo(() => {
    if (!hasMathMarkup(text)) return null;
    return splitMathSegments(text).map((seg, idx) => {
      if (seg.kind === "text") {
        return <Fragment key={idx}>{seg.value}</Fragment>;
      }
      const html = renderToString(seg.value, {
        displayMode: seg.kind === "display",
        throwOnError: false,
        strict: false,
      });
      if (seg.kind === "display") {
        return (
          <span
            key={idx}
            className="my-2 block overflow-x-auto text-center"
            dangerouslySetInnerHTML={{ __html: html }}
          />
        );
      }
      return <span key={idx} dangerouslySetInnerHTML={{ __html: html }} />;
    });
  }, [text]);

  if (!text) return null;
  if (!rendered) {
    return className ? <span className={className}>{text}</span> : <>{text}</>;
  }
  return <span className={className}>{rendered}</span>;
}
