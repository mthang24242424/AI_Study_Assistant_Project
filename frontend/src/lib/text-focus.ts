const MAX_DEFAULT_CHARS = 60_000;

const HEADING_PATTERN =
  /^(?:chương|bài|phần|mục|chapter|unit|lesson)\s+[\dIVXLCDM]+(?:[.:–\-\s].*)?$/i;

const SYNTHESIS_INTENT_PATTERN =
  /(?:tổng\s*hợp|tất\s*cả|toàn\s*bộ|cả\s*\d+\s*(?:chương|bài|phần)|all\s*chapters?)/i;

export function extractDocumentHeadings(rawText: string, limit = 12): string[] {
  const headings: string[] = [];
  const seen = new Set<string>();
  for (const rawLine of rawText.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (line.length < 4 || line.length > 120) continue;
    if (!HEADING_PATTERN.test(line)) continue;
    const key = line.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    headings.push(line);
    if (headings.length >= limit) break;
  }
  return headings;
}

function cutCleanly(raw: string, budget: number): string {
  const chars = Array.from(raw.trim());
  if (chars.length <= budget) return raw.trim();
  const sliced = chars.slice(0, budget).join("");
  const lastBreak = Math.max(sliced.lastIndexOf("\n"), sliced.lastIndexOf(". "));
  return lastBreak > budget * 0.65 ? sliced.slice(0, lastBreak + 1).trim() : sliced.trim();
}

function sampleBalancedDocument(normalized: string, maxChars: number): string {
  const headings = extractDocumentHeadings(normalized, 12);
  if (headings.length >= 2) {
    const perSection = Math.max(800, Math.floor((maxChars - headings.length * 8) / headings.length));
    const lower = normalized.toLowerCase();
    const parts: string[] = [];
    for (let i = 0; i < headings.length; i++) {
      const heading = headings[i]!;
      const start = lower.indexOf(heading.toLowerCase());
      if (start === -1) continue;
      const nextHeading = headings[i + 1];
      const nextStart = nextHeading ? lower.indexOf(nextHeading.toLowerCase(), start + heading.length) : -1;
      const sectionBody =
        nextStart > start ? normalized.slice(start, nextStart) : normalized.slice(start);
      parts.push(cutCleanly(sectionBody, perSection));
    }
    if (parts.length > 0) {
      return cutCleanly(parts.join("\n\n"), maxChars);
    }
  }

  const total = normalized.length;
  const sliceSize = Math.floor((maxChars - 24) / 3);
  const first = cutCleanly(normalized.slice(0, sliceSize + 200), sliceSize);
  const midStart = Math.max(0, Math.floor(total / 2) - Math.floor(sliceSize / 2));
  const middle = cutCleanly(normalized.slice(midStart, midStart + sliceSize + 200), sliceSize);
  const endStart = Math.max(0, total - sliceSize - 200);
  const last = cutCleanly(normalized.slice(endStart), sliceSize);
  return cutCleanly([first, middle, last].filter(Boolean).join("\n\n...\n\n"), maxChars);
}

export function extractFocusedSection(
  rawText: string,
  focusQuery: string,
  maxChars = MAX_DEFAULT_CHARS,
): {
  text: string;
  originalLength: number;
  trimmed: boolean;
  matchedFocus: boolean;
} {
  const normalized = rawText.trim();
  const totalChars = Array.from(normalized).length;
  const query = focusQuery.trim();

  if (!query || SYNTHESIS_INTENT_PATTERN.test(query)) {
    if (totalChars <= maxChars) {
      return { text: normalized, originalLength: totalChars, trimmed: false, matchedFocus: true };
    }
    return {
      text: sampleBalancedDocument(normalized, maxChars),
      originalLength: totalChars,
      trimmed: true,
      matchedFocus: true,
    };
  }

  const topics = query
    .split(/[,;\n]+/)
    .map((item) => item.trim())
    .filter(Boolean);

  const lower = normalized.toLowerCase();
  const perTopicBudget = Math.max(600, Math.floor((maxChars - topics.length * 8) / topics.length));
  const matchedParts: string[] = [];

  for (const topic of topics) {
    const matchIndex = lower.indexOf(topic.toLowerCase());
    if (matchIndex === -1) continue;
    const lineStart = normalized.lastIndexOf("\n", matchIndex);
    const startOffset = lineStart >= 0 ? lineStart + 1 : Math.max(0, matchIndex - 200);
    matchedParts.push(cutCleanly(normalized.slice(startOffset), perTopicBudget));
  }

  if (matchedParts.length === 0) {
    return { text: "", originalLength: totalChars, trimmed: false, matchedFocus: false };
  }

  const combined = cutCleanly(matchedParts.join("\n\n"), maxChars);
  return {
    text: combined,
    originalLength: totalChars,
    trimmed: Array.from(combined).length < totalChars,
    matchedFocus: true,
  };
}
