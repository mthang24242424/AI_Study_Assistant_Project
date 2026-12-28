import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from "react";
import { LoaderCircle, RotateCcw, Send, Sparkles, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { extractApiError } from "@/lib/api-client";
import { askDocumentAi, type DocumentChatMessage } from "@/lib/document-api";

interface ChatEntry extends DocumentChatMessage {
  id: string;
  quotedText?: string;
}

interface DocumentAiChatPanelProps {
  documentId: string;
  documentTitle: string;
  selectedText: string;
  selectedPage: number | null;
  currentPage: number | null;
  getPageImage?: () => string | null;
  onClearSelectedText: () => void;
  onClose: () => void;
}

const QUICK_PROMPTS = [
  "Giải thích dễ hiểu đoạn này",
  "Trả lời câu hỏi này giúp mình",
  "Cho ví dụ minh họa",
];

function cleanLatexUnits(raw: string): string {
  return raw
    .replace(/\$([^$]+)\$/g, (_, inner: string) =>
      inner
        .replace(/\\text\{([^}]*)\}/g, "$1")
        .replace(/\\mathrm\{([^}]*)\}/g, "$1")
        .replace(/\\mu/g, "μ")
        .replace(/\\AA/g, "Å")
        .replace(/\\times/g, "×")
        .replace(/\\pm/g, "±")
        .replace(/\\leq?/g, "≤")
        .replace(/\\geq?/g, "≥")
        .replace(/\\rightarrow|\\to/g, "→")
        .replace(/\\ /g, " ")
        .replace(/\\/g, "")
        .replace(/\s+/g, " ")
        .trim(),
    );
}

function renderInlineMarkdown(text: string, keyPrefix: string) {
  const cleaned = cleanLatexUnits(text);
  const parts = cleaned.split(/(\*\*[^*]+\*\*|\*[^*\n]+\*|`[^`]+`)/g);
  return parts.map((part, index) => {
    const key = `${keyPrefix}-${index}`;
    if (part.startsWith("**") && part.endsWith("**") && part.length > 4) {
      return (
        <strong key={key} className="font-semibold text-ink">
          {part.slice(2, -2)}
        </strong>
      );
    }
    if (part.startsWith("*") && part.endsWith("*") && part.length > 2) {
      return (
        <em key={key} className="italic">
          {part.slice(1, -1)}
        </em>
      );
    }
    if (part.startsWith("`") && part.endsWith("`") && part.length > 2) {
      return (
        <code key={key} className="rounded bg-muted px-1 py-0.5 font-mono text-[11px]">
          {part.slice(1, -1)}
        </code>
      );
    }
    return <span key={key}>{part}</span>;
  });
}

function FormattedAssistantMessage({ content }: { content: string }) {
  const lines = content.split(/\r?\n/);
  return (
    <div className="space-y-1.5 break-words">
      {lines.map((line, index) => {
        const trimmed = line.trim();
        if (!trimmed) {
          return <div key={`sp-${index}`} className="h-1" />;
        }
        if (/^[-*_]{3,}$/.test(trimmed)) {
          return <hr key={`hr-${index}`} className="my-2 border-border" />;
        }
        const headingMatch = trimmed.match(/^#{1,4}\s+(.+)$/);
        if (headingMatch?.[1]) {
          return (
            <p key={`h-${index}`} className="pt-1 font-semibold text-ink">
              {renderInlineMarkdown(headingMatch[1], `h-${index}`)}
            </p>
          );
        }
        const indentMatch = line.match(/^(\s*)[*-]\s+(.+)$/);
        if (indentMatch?.[2]) {
          const nested = (indentMatch[1]?.length ?? 0) >= 2;
          return (
            <div key={`b-${index}`} className={`flex gap-2 ${nested ? "pl-4" : "pl-1"}`}>
              <span className="mt-0.5 shrink-0 text-primary">{nested ? "◦" : "•"}</span>
              <span className="min-w-0 flex-1">{renderInlineMarkdown(indentMatch[2], `b-${index}`)}</span>
            </div>
          );
        }
        const numberedMatch = trimmed.match(/^(\d+)\.\s+(.+)$/);
        if (numberedMatch?.[1] && numberedMatch[2]) {
          return (
            <div key={`n-${index}`} className="flex gap-1.5 pl-1">
              <span className="shrink-0 font-medium text-ink">{numberedMatch[1]}.</span>
              <span className="min-w-0 flex-1">{renderInlineMarkdown(numberedMatch[2], `n-${index}`)}</span>
            </div>
          );
        }
        return (
          <p key={`p-${index}`}>{renderInlineMarkdown(trimmed, `p-${index}`)}</p>
        );
      })}
    </div>
  );
}

export function DocumentAiChatPanel({
  documentId,
  documentTitle,
  selectedText,
  selectedPage,
  currentPage,
  getPageImage,
  onClearSelectedText,
  onClose,
}: DocumentAiChatPanelProps) {
  const [messages, setMessages] = useState<ChatEntry[]>([]);
  const [input, setInput] = useState("");
  const [sending, setSending] = useState(false);
  const [error, setError] = useState("");
  const scrollRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    setMessages([]);
    setInput("");
    setError("");
  }, [documentId]);

  useEffect(() => {
    if (selectedText) {
      inputRef.current?.focus();
    }
  }, [selectedText]);

  useEffect(() => {
    const container = scrollRef.current;
    if (container && typeof container.scrollTo === "function") {
      container.scrollTo({
        top: container.scrollHeight,
        behavior: "smooth",
      });
    }
  }, [messages, sending]);

  async function sendQuestion(customQuestion?: string) {
    const trimmedQuestion = (customQuestion ?? input).trim();
    const quoted = selectedText.trim();
    if ((!trimmedQuestion && !quoted) || sending) return;

    const displayQuestion = trimmedQuestion || "Giải thích đoạn văn này giúp mình.";
    const history: DocumentChatMessage[] = messages.map((item) => ({
      role: item.role,
      content: item.content,
    }));

    const userEntry: ChatEntry = {
      id: `${Date.now()}-user`,
      role: "user",
      content: displayQuestion,
      ...(quoted ? { quotedText: quoted } : {}),
    };

    setMessages((prev) => [...prev, userEntry]);
    setInput("");
    onClearSelectedText();
    setError("");
    setSending(true);

    try {
      const pageImageBase64 = getPageImage?.() ?? null;
      const effectivePage = selectedPage ?? currentPage;
      const response = await askDocumentAi(documentId, {
        ...(quoted ? { selected_text: quoted } : {}),
        ...(effectivePage ? { page_number: effectivePage } : {}),
        ...(pageImageBase64 ? { page_image_base64: pageImageBase64 } : {}),
        question: displayQuestion,
        history,
      });
      setMessages((prev) => [
        ...prev,
        {
          id: `${Date.now()}-assistant`,
          role: "assistant",
          content: response.answer,
        },
      ]);
    } catch (cause) {
      setError(extractApiError(cause).message);
    } finally {
      setSending(false);
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void sendQuestion();
  }

  function handleKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === "Enter" && !event.shiftKey) {
      event.preventDefault();
      void sendQuestion();
    }
  }

  return (
    <aside className="flex h-[65vh] flex-col overflow-hidden rounded-xl border bg-card">
      <div className="flex items-center justify-between gap-2 border-b px-3.5 py-2.5">
        <div className="min-w-0">
          <p className="flex items-center gap-1.5 text-sm font-semibold text-ink">
            <Sparkles className="size-4 text-primary" />
            Trợ lý AI
          </p>
          <p className="truncate text-[11px] text-muted-foreground">{documentTitle}</p>
        </div>
        <div className="flex items-center gap-1">
          {messages.length > 0 && (
            <Button
              type="button"
              variant="ghost"
              size="icon"
              className="size-7"
              aria-label="Cuộc trò chuyện mới"
              title="Cuộc trò chuyện mới"
              onClick={() => {
                setMessages([]);
                setError("");
              }}
            >
              <RotateCcw className="size-3.5" />
            </Button>
          )}
          <Button
            type="button"
            variant="ghost"
            size="icon"
            className="size-7"
            aria-label="Đóng khung chat AI"
            onClick={onClose}
          >
            <X className="size-4" />
          </Button>
        </div>
      </div>

      <div ref={scrollRef} className="flex-1 space-y-3 overflow-y-auto p-3.5 text-sm">
        {messages.length === 0 ? (
          <div className="rounded-xl bg-muted/50 p-3 text-xs leading-5 text-muted-foreground">
            Bôi đen bất kỳ đoạn nào trong tài liệu rồi bấm <strong className="text-ink">Hỏi AI</strong>, hoặc nhập câu hỏi trực tiếp bên dưới.
          </div>
        ) : (
          messages.map((message) => (
            <div
              key={message.id}
              className={`flex flex-col ${message.role === "user" ? "items-end" : "items-start"}`}
            >
              <div
                className={`max-w-[92%] rounded-2xl px-3.5 py-2.5 text-xs leading-5 ${
                  message.role === "user"
                    ? "bg-primary text-primary-foreground"
                    : "border bg-muted/40 text-ink"
                }`}
              >
                {message.quotedText && (
                  <p className="mb-1.5 line-clamp-3 border-l-2 border-primary-foreground/60 pl-2 text-[11px] italic opacity-90">
                    “{message.quotedText}”
                  </p>
                )}
                {message.role === "assistant" ? (
                  <FormattedAssistantMessage content={message.content} />
                ) : (
                  <p className="whitespace-pre-wrap break-words">{message.content}</p>
                )}
              </div>
            </div>
          ))
        )}
        {sending && (
          <div className="flex items-center gap-2 text-xs text-muted-foreground">
            <LoaderCircle className="size-3.5 animate-spin text-primary" />
            AI đang suy nghĩ…
          </div>
        )}
        {error && (
          <p role="alert" className="rounded-lg bg-destructive/10 px-3 py-2 text-xs text-destructive">
            {error}
          </p>
        )}
      </div>

      <form onSubmit={handleSubmit} className="space-y-2 border-t p-3">
        {currentPage && getPageImage && (
          <p className="text-[11px] text-muted-foreground">
            Đang ở <span className="font-medium text-ink">trang {currentPage}</span> — AI đọc được cả tệp PDF gốc, hình ảnh và đoạn bôi đen.
          </p>
        )}
        {selectedText && (
          <div className="rounded-lg border border-primary/25 bg-accent/40 p-2 text-xs">
            <div className="mb-1 flex items-center justify-between gap-2">
              <span className="font-medium text-primary">
                Đoạn đang chọn{selectedPage ? ` (trang ${selectedPage})` : ""}
              </span>
              <button
                type="button"
                aria-label="Bỏ chọn đoạn văn"
                onClick={onClearSelectedText}
                className="text-muted-foreground hover:text-ink"
              >
                <X className="size-3.5" />
              </button>
            </div>
            <p className="line-clamp-3 whitespace-pre-wrap break-words text-[11px] text-ink">
              “{selectedText}”
            </p>
            <div className="mt-2 flex flex-wrap gap-1.5">
              {QUICK_PROMPTS.map((prompt) => (
                <button
                  key={prompt}
                  type="button"
                  disabled={sending}
                  onClick={() => void sendQuestion(prompt)}
                  className="rounded-full border bg-card px-2.5 py-1 text-[11px] font-medium text-ink transition hover:border-primary/40 hover:text-primary"
                >
                  {prompt}
                </button>
              ))}
            </div>
          </div>
        )}

        <div className="flex items-end gap-2">
          <textarea
            ref={inputRef}
            rows={2}
            value={input}
            onChange={(event) => setInput(event.target.value)}
            onKeyDown={handleKeyDown}
            placeholder={selectedText ? "Hỏi thêm về đoạn này… (Enter để gửi)" : "Nhập câu hỏi… (Enter để gửi)"}
            className="min-h-[42px] max-h-28 flex-1 resize-none rounded-xl border bg-background px-3 py-2 text-xs text-ink outline-none focus:border-primary"
          />
          <Button
            type="submit"
            size="icon"
            disabled={sending || (!input.trim() && !selectedText.trim())}
            aria-label="Gửi câu hỏi"
            className="size-9 shrink-0"
          >
            <Send className="size-4" />
          </Button>
        </div>
      </form>
    </aside>
  );
}
