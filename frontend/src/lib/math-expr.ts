/**
 * Safe recursive-descent math expression evaluator (no eval / new Function).
 * Supports +, -, *, /, ^, unary +/-, implicit multiplication (2x, 3(x+1)),
 * constants (pi, e), and functions (sin, cos, tan, cot, sqrt, cbrt, abs, ln, log, exp).
 */

type Token =
  | { type: "num"; value: number }
  | { type: "id"; value: string }
  | { type: "op"; value: string }
  | { type: "lparen" }
  | { type: "rparen" };

const FUNCTIONS = new Set([
  "sin",
  "cos",
  "tan",
  "cot",
  "sqrt",
  "cbrt",
  "abs",
  "ln",
  "log",
  "exp",
]);

function normalizeExpression(raw: string): string {
  return raw
    .trim()
    .replace(/^\s*y\s*=\s*/i, "")
    .replace(/^\s*f\s*\(\s*x\s*\)\s*=\s*/i, "")
    .replace(/[−–—]/g, "-")
    .replace(/\\cdot/g, "*")
    .replace(/\\times/g, "*")
    .replace(/\\pi/g, "pi")
    .replace(/×/g, "*")
    .replace(/·/g, "*")
    .replace(/π/g, "pi")
    .replace(/\s+/g, "");
}

function tokenize(expr: string): Token[] | null {
  const raw: Token[] = [];
  let i = 0;
  while (i < expr.length) {
    const ch = expr[i]!;
    if ((ch >= "0" && ch <= "9") || ch === ".") {
      let end = i;
      while (end < expr.length && ((expr[end]! >= "0" && expr[end]! <= "9") || expr[end] === ".")) {
        end++;
      }
      const value = Number.parseFloat(expr.slice(i, end));
      if (!Number.isFinite(value)) return null;
      raw.push({ type: "num", value });
      i = end;
    } else if ((ch >= "a" && ch <= "z") || (ch >= "A" && ch <= "Z")) {
      let end = i;
      while (end < expr.length && ((expr[end]! >= "a" && expr[end]! <= "z") || (expr[end]! >= "A" && expr[end]! <= "Z"))) {
        end++;
      }
      const ident = expr.slice(i, end).toLowerCase();
      raw.push({ type: "id", value: ident });
      i = end;
    } else if (ch === "+" || ch === "-" || ch === "*" || ch === "/" || ch === "^") {
      raw.push({ type: "op", value: ch });
      i++;
    } else if (ch === "(") {
      raw.push({ type: "lparen" });
      i++;
    } else if (ch === ")") {
      raw.push({ type: "rparen" });
      i++;
    } else {
      return null;
    }
  }

  // Insert implicit multiplication tokens (e.g., 2x -> 2*x, 2(x+1) -> 2*(x+1), )( -> )*(, xsin(x) -> x*sin(x))
  const tokens: Token[] = [];
  for (let idx = 0; idx < raw.length; idx++) {
    const current = raw[idx]!;
    const prev = tokens[tokens.length - 1];
    if (prev) {
      const prevEndsValue =
        prev.type === "num" ||
        prev.type === "rparen" ||
        (prev.type === "id" && !FUNCTIONS.has(prev.value));
      const currStartsValue =
        current.type === "num" || current.type === "lparen" || current.type === "id";
      if (prevEndsValue && currStartsValue) {
        tokens.push({ type: "op", value: "*" });
      }
    }
    tokens.push(current);
  }
  return tokens;
}

class Parser {
  private pos = 0;
  constructor(
    private readonly tokens: Token[],
    private readonly x: number,
  ) {}

  parse(): number {
    const value = this.parseAddSub();
    if (this.pos !== this.tokens.length) return Number.NaN;
    return value;
  }

  private peek(): Token | undefined {
    return this.tokens[this.pos];
  }

  private consume(): Token {
    return this.tokens[this.pos++]!;
  }

  private parseAddSub(): number {
    let left = this.parseMulDiv();
    while (true) {
      const tok = this.peek();
      if (tok?.type === "op" && (tok.value === "+" || tok.value === "-")) {
        this.consume();
        const right = this.parseMulDiv();
        left = tok.value === "+" ? left + right : left - right;
      } else {
        break;
      }
    }
    return left;
  }

  private parseMulDiv(): number {
    let left = this.parseUnary();
    while (true) {
      const tok = this.peek();
      if (tok?.type === "op" && (tok.value === "*" || tok.value === "/")) {
        this.consume();
        const right = this.parseUnary();
        left = tok.value === "*" ? left * right : left / right;
      } else {
        break;
      }
    }
    return left;
  }

  private parseUnary(): number {
    const tok = this.peek();
    if (tok?.type === "op" && tok.value === "-") {
      this.consume();
      return -this.parseUnary();
    }
    if (tok?.type === "op" && tok.value === "+") {
      this.consume();
      return this.parseUnary();
    }
    return this.parsePower();
  }

  private parsePower(): number {
    const base = this.parsePrimary();
    const tok = this.peek();
    if (tok?.type === "op" && tok.value === "^") {
      this.consume();
      const exponent = this.parseUnary();
      return Math.pow(base, exponent);
    }
    return base;
  }

  private parsePrimary(): number {
    const tok = this.peek();
    if (!tok) return Number.NaN;

    if (tok.type === "num") {
      this.consume();
      return tok.value;
    }

    if (tok.type === "lparen") {
      this.consume();
      const val = this.parseAddSub();
      if (this.peek()?.type !== "rparen") return Number.NaN;
      this.consume();
      return val;
    }

    if (tok.type === "id") {
      this.consume();
      if (tok.value === "x") return this.x;
      if (tok.value === "pi") return Math.PI;
      if (tok.value === "e") return Math.E;
      if (FUNCTIONS.has(tok.value)) {
        if (this.peek()?.type !== "lparen") return Number.NaN;
        this.consume();
        const arg = this.parseAddSub();
        if (this.peek()?.type !== "rparen") return Number.NaN;
        this.consume();
        switch (tok.value) {
          case "sin": return Math.sin(arg);
          case "cos": return Math.cos(arg);
          case "tan": return Math.tan(arg);
          case "cot": return 1 / Math.tan(arg);
          case "sqrt": return Math.sqrt(arg);
          case "cbrt": return Math.cbrt(arg);
          case "abs": return Math.abs(arg);
          case "ln": return Math.log(arg);
          case "log": return Math.log10(arg);
          case "exp": return Math.exp(arg);
          default: return Number.NaN;
        }
      }
      return Number.NaN;
    }

    return Number.NaN;
  }
}

export function compileMathExpr(raw: string): ((x: number) => number) | null {
  const normalized = normalizeExpression(raw);
  if (!normalized) return null;
  const tokens = tokenize(normalized);
  if (!tokens || tokens.length === 0) return null;
  return (x: number) => {
    try {
      return new Parser(tokens, x).parse();
    } catch {
      return Number.NaN;
    }
  };
}

export function evaluateMathExpr(raw: string, x: number): number {
  const fn = compileMathExpr(raw);
  return fn ? fn(x) : Number.NaN;
}
