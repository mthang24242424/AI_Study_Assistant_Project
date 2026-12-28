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
