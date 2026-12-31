export function escapeHtml(plain: string): string {
  return plain
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function unescapeBasicEntities(text: string): string {
  return text
    .replace(/&nbsp;/gi, " ")
    .replace(/&quot;/gi, '"')
    .replace(/&gt;/gi, ">")
    .replace(/&lt;/gi, "<")
    .replace(/&amp;/gi, "&");
}

export function plainTextToRichHtml(plain: string): string {
  if (!plain) return "";
  return escapeHtml(plain).replace(/\r?\n/g, "<br>");
}

const FRAC_PATTERN = /\\[dt]?frac\{([^{}]+)\}\{([^{}]+)\}/g;
const SQRT_INDEX_PATTERN = /\\sqrt\[([^[\]]+)\]\{([^{}]+)\}/g;
const SQRT_PATTERN = /\\sqrt\{([^{}]+)\}/g;
const SIMPLE_SQRT_ARG = /^[A-Za-z0-9]+$/;
const VECTOR_PATTERN = /\\(?:overrightarrow|vec)\{([^{}]+)\}/g;
const WIDEHAT_PATTERN = /\\widehat\{([^{}]+)\}/g;
const OVERLINE_PATTERN = /\\overline\{([^{}]+)\}/g;
const TEXT_CMD_PATTERN = /\\(?:text|mathrm|textbf|mathbf)\{([^{}]+)\}/g;
const MATHBB_PATTERN = /\\mathbb\{([A-Z])\}/g;
const DISPLAY_MATH_PATTERN = /\$\$([\s\S]{1,400}?)\$\$/g;
const INLINE_MATH_PATTERN = /\$([^$\n]{1,300}?)\$/g;
const SUB_BRACED = /_\{([^{}]+)\}/g;
const SUB_SINGLE = /_(?:([0-9+-])|([ni])(?![a-zA-Z]))/g;
const SUP_BRACED = /\^\{([^{}]+)\}/g;
const SUP_SINGLE = /\^(?:([0-9+-])|(n)(?![a-zA-Z]))/g;
const HAS_MATH_SYNTAX = /[=<>+\-*/^_\\|()[\]{};:≤≥≠∈∉⊂⊃∪∩∞π°'α-ωΑ-ΩΔ√∫∑]/;
const CURRENCY_RANGE_PATTERN =
  /^\d+(?:[.,]\d+)?\s+(?:và|hoặc|đến|tới|đ|vnd|usd|đô|triệu|nghìn|tỷ|k)\b/i;

const LATEX_SYMBOLS: Array<[string, string]> = [
  ["\\rightleftharpoons", "⇌"],
  ["\\leftrightarrow", "⇌"],
  ["\\overrightarrow", "→"],
  ["\\Leftrightarrow", "⇔"],
  ["\\Rightarrow", "⇒"],
  ["\\rightarrow", "→"],
  ["\\leftarrow", "←"],
  ["\\setminus", "\\"],
  ["\\parallel", "∥"],
  ["\\degree", "°"],
  ["\\approx", "≈"],
  ["\\forall", "∀"],
  ["\\exists", "∃"],
  ["\\subset", "⊂"],
  ["\\lambda", "λ"],
  ["\\alpha", "α"],
  ["\\beta", "β"],
  ["\\gamma", "γ"],
  ["\\delta", "δ"],
  ["\\Delta", "Δ"],
  ["\\theta", "θ"],
  ["\\sigma", "σ"],
  ["\\omega", "ω"],
  ["\\Omega", "Ω"],
  ["\\times", "×"],
  ["\\cdot", "·"],
  ["\\notin", "∉"],
  ["\\infty", "∞"],
  ["\\angle", "∠"],
  ["\\equiv", "≡"],
  ["\\cdots", "..."],
  ["\\ldots", "..."],
  ["\\dots", "..."],
  ["\\qquad", "   "],
  ["\\quad", "  "],
  ["\\right", ""],
  ["\\left", ""],
  ["\\sqrt", "√"],
  ["\\perp", "⊥"],
  ["\\leq", "≤"],
  ["\\geq", "≥"],
  ["\\neq", "≠"],
  ["\\cup", "∪"],
  ["\\cap", "∩"],
  ["\\int", "∫"],
  ["\\sum", "∑"],
  ["\\sin", "sin"],
  ["\\cos", "cos"],
  ["\\tan", "tan"],
  ["\\cot", "cot"],
  ["\\log", "log"],
  ["\\lim", "lim"],
  ["\\max", "max"],
  ["\\min", "min"],
  ["\\div", ":"],
  ["\\vec", "→"],
  ["\\pm", "±"],
  ["\\mu", "μ"],
  ["\\pi", "π"],
  ["\\to", "→"],
  ["\\le", "≤"],
  ["\\ge", "≥"],
  ["\\ne", "≠"],
  ["\\in", "∈"],
  ["\\ln", "ln"],
  ["\\!", ""],
  ["\\:", " "],
];

const LATEX_SYMBOL_ENTRIES = LATEX_SYMBOLS.map(
  ([key, value]): [RegExp, string] => [
    new RegExp(`${key.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")}(?![a-zA-Z])`, "g"),
    value,
  ],
);

const MATHBB_MAP: Record<string, string> = {
  R: "ℝ",
  Z: "ℤ",
  N: "ℕ",
  Q: "ℚ",
};

const SUBSCRIPT_MAP: Record<string, string> = {
  "0": "₀",
  "1": "₁",
  "2": "₂",
  "3": "₃",
  "4": "₄",
  "5": "₅",
  "6": "₆",
  "7": "₇",
  "8": "₈",
  "9": "₉",
  "+": "₊",
  "-": "₋",
  n: "ₙ",
  i: "ᵢ",
};

const SUPERSCRIPT_MAP: Record<string, string> = {
  "0": "⁰",
  "1": "¹",
  "2": "²",
  "3": "³",
  "4": "⁴",
  "5": "⁵",
  "6": "⁶",
  "7": "⁷",
  "8": "⁸",
  "9": "⁹",
  "+": "⁺",
  "-": "⁻",
  n: "ⁿ",
};

function stripControlChars(input: string): string {
  const replaced = input.replaceAll("\u0008eta", "β");
  let out = "";
  for (let i = 0; i < replaced.length; i++) {
    const code = replaced.charCodeAt(i);
    if (
      code <= 0x08 ||
      code === 0x0b ||
      code === 0x0c ||
      (code >= 0x0e && code <= 0x1f)
    ) {
      continue;
    }
    out += replaced[i];
  }
  return out;
}

function formatFracPart(part: string, isDenominator: boolean): string {
  if (!part) return part;
  if (part.startsWith("(") && part.endsWith(")")) return part;
  if (isDenominator) {
    return /[+\-*/\s]/.test(part) ? `(${part})` : part;
  }
  const strippedLeadingMinus = part.startsWith("-") ? part.slice(1).trim() : part;
  return /[+-]/.test(strippedLeadingMinus) ? `(${part})` : part;
}

function replaceLatexCommands(text: string): string {
  let result = text
    .replace(VECTOR_PATTERN, "→$1")
    .replace(WIDEHAT_PATTERN, "∠$1")
    .replace(OVERLINE_PATTERN, (_m, arg: string) => {
      const trimmed = arg.trim();
      return trimmed === "A" ? "Ā" : `${trimmed}'`;
    })
    .replace(TEXT_CMD_PATTERN, "$1")
    .replace(MATHBB_PATTERN, (_m, letter: string) => MATHBB_MAP[letter] ?? letter);

  for (let pass = 0; pass < 3; pass++) {
    const next = result
      .replace(SQRT_INDEX_PATTERN, "$1√($2)")
      .replace(SQRT_PATTERN, (_m, arg: string) => {
        const trimmed = arg.trim();
        return SIMPLE_SQRT_ARG.test(trimmed) ? `√${trimmed}` : `√(${trimmed})`;
      });
    if (next === result) break;
    result = next;
  }

  for (let pass = 0; pass < 4; pass++) {
    let changed = false;
    result = result.replace(FRAC_PATTERN, (_m, num: string, den: string) => {
      changed = true;
      return `${formatFracPart(num.trim(), false)}/${formatFracPart(den.trim(), true)}`;
    });
    if (!changed) break;
  }

  result = result
    .replaceAll("^\\circ", "°")
    .replaceAll("\\{", "{")
    .replaceAll("\\}", "}")
    .replaceAll("\\,", " ")
    .replaceAll("\\;", " ");

  for (const [pattern, replacement] of LATEX_SYMBOL_ENTRIES) {
    result = result.replace(pattern, replacement);
  }
  return result;
}

function mapScriptChars(chars: string, superscript: boolean): string {
  const table = superscript ? SUPERSCRIPT_MAP : SUBSCRIPT_MAP;
  let out = "";
  for (let i = 0; i < chars.length; i++) {
    const ch = chars[i];
    out += table[ch] ?? ch;
  }
  return out;
}

function convertMathScripts(math: string): string {
  return math
    .replace(SUB_BRACED, (_m, raw: string) =>
      /^[0-9+\-ni]+$/.test(raw) ? mapScriptChars(raw, false) : `_${raw}`,
    )
    .replace(SUB_SINGLE, (_m, digitOrSign?: string, letter?: string) =>
      mapScriptChars(digitOrSign ?? letter ?? "", false),
    )
    .replace(SUP_BRACED, (_m, raw: string) =>
      /^[0-9+\-n]+$/.test(raw) ? mapScriptChars(raw, true) : `^(${raw})`,
    )
    .replace(SUP_SINGLE, (_m, digitOrSign?: string, letter?: string) =>
      mapScriptChars(digitOrSign ?? letter ?? "", true),
    );
}

function convertMathSpans(input: string, pattern: RegExp): string {
  return input.replace(pattern, (full, inner: string) => {
    if (inner.startsWith(" ") || inner.endsWith(" ")) {
      return full;
    }
    if (!HAS_MATH_SYNTAX.test(inner) && CURRENCY_RANGE_PATTERN.test(inner)) {
      return full;
    }
    const decoded = inner
      .replaceAll("&lt;", "<")
      .replaceAll("&gt;", ">")
      .replaceAll("&amp;", "&");
    return convertMathScripts(replaceLatexCommands(decoded));
  });
}

export function sanitizeLatexForPlainText(raw: string): string {
  if (!raw) return "";
  let result = stripControlChars(raw);
  result = convertMathSpans(result, DISPLAY_MATH_PATTERN);
  result = convertMathSpans(result, INLINE_MATH_PATTERN);
  result = replaceLatexCommands(result);
  result = convertMathScripts(result);
  return result;
}

const ALLOWED_TAG_PATTERN = /<\/?(?:b|strong|i|em|u|sup|sub)\s*>|<br\s*\/?>/gi;

export function richHtmlToPlainText(html: string): string {
  if (!html) return "";
  const withNewlines = html.replace(/<br\s*\/?>/gi, "\n");
  const stripped = withNewlines.replace(ALLOWED_TAG_PATTERN, "");
  return unescapeBasicEntities(stripped);
}

const TAG_NORMALIZATION: Record<string, string> = {
  b: "b",
  strong: "b",
  i: "i",
  em: "i",
  u: "u",
  sup: "sup",
  sub: "sub",
};

const BLOCK_TAGS = new Set(["div", "p"]);

function serializeChildren(parent: Node, singleLine: boolean): string {
  let out = "";
  const children = parent.childNodes;
  for (let i = 0; i < children.length; i++) {
    const child = children[i];
    if (
      child instanceof HTMLElement &&
      BLOCK_TAGS.has(child.tagName.toLowerCase()) &&
      out.length > 0 &&
      !out.endsWith("<br>")
    ) {
      out += singleLine ? " " : "<br>";
    }
    out += serializeRichNode(child, singleLine);
  }
  return out;
}

export function serializeRichNode(node: Node, singleLine = false): string {
  if (node.nodeType === Node.TEXT_NODE) {
    const raw = node.textContent ?? "";
    const text = singleLine ? raw.replace(/\r?\n/g, " ") : raw;
    return escapeHtml(text);
  }
  if (!(node instanceof HTMLElement)) {
    return "";
  }
  const tag = node.tagName.toLowerCase();
  if (tag === "br") {
    return singleLine ? " " : "<br>";
  }
  if (tag === "script" || tag === "style") {
    return "";
  }
  const inner = serializeChildren(node, singleLine);
  const normalizedTag = TAG_NORMALIZATION[tag];
  if (normalizedTag) {
    return inner ? `<${normalizedTag}>${inner}</${normalizedTag}>` : "";
  }
  return inner;
}

export function serializeRichElement(element: HTMLElement, singleLine = false): string {
  const html = serializeChildren(element, singleLine);
  if (singleLine) {
    return html.replace(/<br\s*\/?>/gi, " ");
  }
  return html.replace(/(?:<br>)+$/i, "");
}
