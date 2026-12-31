// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  generateQuizPreview,
  parseSseChunkBuffer,
  QuizGenerationStreamError,
} from "@/lib/quiz-generation-api";
import type { QuizGenerationProgressEvent } from "@/types/quiz-generation";

function makeReadableStream(chunks: string[]): ReadableStream<Uint8Array> {
  const encoder = new TextEncoder();
  return new ReadableStream<Uint8Array>({
    start(controller) {
      for (const chunk of chunks) {
        controller.enqueue(encoder.encode(chunk));
      }
      controller.close();
    },
  });
}

describe("parseSseChunkBuffer", () => {
  it("parses complete SSE frames, ignores heartbeat comments, and preserves remainder", () => {
    const raw =
      ": heartbeat\n\n" +
      'event: progress\ndata: {"stage":"GENERATING","message":"Đang tạo"}\n\n' +
      "event: result\ndata: {\"previewId\":\"abc";

    const { frames, remainder } = parseSseChunkBuffer(raw);
    expect(frames).toEqual([
      {
        event: "progress",
        data: '{"stage":"GENERATING","message":"Đang tạo"}',
      },
    ]);
    expect(remainder).toBe('event: result\ndata: {"previewId":"abc');
  });

  it("normalizes CRLF line endings", () => {
    const { frames, remainder } = parseSseChunkBuffer(
      'event: progress\r\ndata: {"stage":"COMPLETED","message":"Xong"}\r\n\r\n',
    );
    expect(frames).toHaveLength(1);
    expect(frames[0]?.event).toBe("progress");
    expect(remainder).toBe("");
  });
});

describe("generateQuizPreview streaming", () => {
  afterEach(() => {
    vi.restoreAllMocks();
    document.cookie = "XSRF-TOKEN=; max-age=0";
  });

  it("dispatches incremental progress events and resolves with final result", async () => {
    document.cookie = "XSRF-TOKEN=test-csrf-token";
    const events: QuizGenerationProgressEvent[] = [];
    const payload = {
      subjectId: "subj-1",
      documentIds: ["doc-1"],
      numberOfQuestions: 20,
      difficulty: "HARD" as const,
    };
    const preview = {
      previewId: "preview-123",
      expiresAt: "2026-12-30T10:00:00Z",
      questions: [],
    };

    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(
          makeReadableStream([
            ": heartbeat\n\n",
            'event: progress\ndata: {"stage":"PREPARING","message":"Đang chuẩn bị","percent":5}\n\n',
            'event: progress\ndata: {"stage":"GENERATING","message":"Đang sinh","percent":50,"batchIndex":0,"totalBatches":2,"batchStatus":"GENERATING"}\n\n',
            `event: result\ndata: ${JSON.stringify(preview)}\n\n`,
          ]),
          {
            status: 200,
            headers: { "Content-Type": "text/event-stream" },
          },
        ),
      ),
    );

    const result = await generateQuizPreview(payload, {
      onEvent: (evt) => events.push(evt),
    });

    expect(result).toEqual(preview);
    expect(events).toHaveLength(2);
    expect(events[0]?.stage).toBe("PREPARING");
    expect(events[1]?.batchStatus).toBe("GENERATING");
  });

  it("throws QuizGenerationStreamError on SSE error event", async () => {
    document.cookie = "XSRF-TOKEN=test-csrf-token";
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(
          makeReadableStream([
            'event: progress\ndata: {"stage":"PREPARING","message":"Bắt đầu","percent":2}\n\n',
            'event: error\ndata: {"status":429,"code":"AI_RATE_LIMITED","message":"Giới hạn","retry_at":"2026-12-30T10:00:30Z"}\n\n',
          ]),
          {
            status: 200,
            headers: { "Content-Type": "text/event-stream" },
          },
        ),
      ),
    );

    await expect(
      generateQuizPreview(
        {
          subjectId: "subj-1",
          sourceText: "a".repeat(200),
          numberOfQuestions: 20,
          difficulty: "HARD",
        },
        { onEvent: () => {} },
      ),
    ).rejects.toMatchObject({
      name: QuizGenerationStreamError.name,
      status: 429,
      code: "AI_RATE_LIMITED",
      retryAt: "2026-12-30T10:00:30Z",
    });
  });
});
