import {
  apiClient,
  clearCachedCsrfToken,
  ensureCsrfToken,
} from "@/lib/api-client";
import type { QuizDetail } from "@/types/quiz";
import type {
  AppendQuestionsGeneratePayload,
  ConfirmAppendQuestionsPayload,
  ConfirmQuizPayload,
  GeneratedQuestion,
  GenerateQuizPayload,
  QuizGenerationBatchStatus,
  QuizGenerationProgressEvent,
  QuizGenerationStage,
  QuizPreview,
  SavedQuiz,
} from "@/types/quiz-generation";

export interface QuizGenerationStreamOptions {
  onEvent?: ((event: QuizGenerationProgressEvent) => void) | undefined;
  signal?: AbortSignal | undefined;
}

export class QuizGenerationStreamError extends Error {
  readonly status: number | null;
  readonly code: string | null;
  readonly retryAt?: string | undefined;

  constructor(
    message: string,
    status: number | null = null,
    code: string | null = null,
    retryAt?: string,
  ) {
    super(message);
    this.name = "QuizGenerationStreamError";
    this.status = status;
    this.code = code;
    if (retryAt !== undefined) {
      this.retryAt = retryAt;
    }
  }
}

export interface SseFrame {
  event: string;
  data: string;
}

interface StreamErrorPayload {
  status?: number;
  code?: string;
  message?: string;
  retry_at?: string;
}

export function parseSseChunkBuffer(buffer: string): {
  frames: SseFrame[];
  remainder: string;
} {
  const normalized = buffer.replace(/\r\n/g, "\n");
  const blocks = normalized.split("\n\n");
  const remainder = blocks.pop() ?? "";
  const frames: SseFrame[] = [];

  for (const rawBlock of blocks) {
    const lines = rawBlock.split("\n");
    let eventName = "message";
    const dataLines: string[] = [];

    for (const line of lines) {
      if (!line || line.startsWith(":")) {
        continue;
      }
      if (line.startsWith("event:")) {
        eventName = line.slice("event:".length).trim() || "message";
      } else if (line.startsWith("data:")) {
        const value = line.slice("data:".length);
        dataLines.push(value.startsWith(" ") ? value.slice(1) : value);
      }
    }

    if (dataLines.length > 0) {
      frames.push({
        event: eventName,
        data: dataLines.join("\n"),
      });
    }
  }

  return { frames, remainder };
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null;
}

function parseJsonUnknown(raw: string): unknown {
  try {
    return JSON.parse(raw) as unknown;
  } catch {
    return null;
  }
}

function asStreamErrorPayload(raw: string): StreamErrorPayload | null {
  const parsed = parseJsonUnknown(raw);
  if (!isRecord(parsed)) {
    return null;
  }
  return {
    ...(typeof parsed["status"] === "number" ? { status: parsed["status"] } : {}),
    ...(typeof parsed["code"] === "string" ? { code: parsed["code"] } : {}),
    ...(typeof parsed["message"] === "string" ? { message: parsed["message"] } : {}),
    ...(typeof parsed["retry_at"] === "string" ? { retry_at: parsed["retry_at"] } : {}),
  };
}

const VALID_STAGES = new Set<string>([
  "PREPARING",
  "SLICING_PDF",
  "UPLOADING_FILES",
  "GENERATING",
  "VERIFYING",
  "TOPPING_UP",
  "FINALIZING",
  "COMPLETED",
]);

const VALID_BATCH_STATUSES = new Set<string>([
  "PENDING",
  "GENERATING",
  "RETRYING",
  "VERIFYING",
  "DONE",
  "FAILED",
]);

function isStage(value: unknown): value is QuizGenerationStage {
  return typeof value === "string" && VALID_STAGES.has(value);
}

function isBatchStatus(value: unknown): value is QuizGenerationBatchStatus {
  return typeof value === "string" && VALID_BATCH_STATUSES.has(value);
}

function isGeneratedQuestion(value: unknown): value is GeneratedQuestion {
  return (
    isRecord(value) &&
    typeof value["question_text"] === "string" &&
    isRecord(value["options"]) &&
    typeof value["correct_answer"] === "string" &&
    typeof value["explanation"] === "string"
  );
}

function asProgressEvent(raw: string): QuizGenerationProgressEvent | null {
  const parsed = parseJsonUnknown(raw);
  if (!isRecord(parsed) || !isStage(parsed["stage"]) || typeof parsed["message"] !== "string") {
    return null;
  }
  return {
    stage: parsed["stage"],
    message: parsed["message"],
    ...(typeof parsed["percent"] === "number" ? { percent: parsed["percent"] } : {}),
    ...(typeof parsed["completedQuestions"] === "number"
      ? { completedQuestions: parsed["completedQuestions"] }
      : {}),
    ...(typeof parsed["targetQuestions"] === "number"
      ? { targetQuestions: parsed["targetQuestions"] }
      : {}),
    ...(typeof parsed["batchIndex"] === "number" ? { batchIndex: parsed["batchIndex"] } : {}),
    ...(typeof parsed["totalBatches"] === "number" ? { totalBatches: parsed["totalBatches"] } : {}),
    ...(isBatchStatus(parsed["batchStatus"]) ? { batchStatus: parsed["batchStatus"] } : {}),
    ...(typeof parsed["batchLabel"] === "string" ? { batchLabel: parsed["batchLabel"] } : {}),
    ...(typeof parsed["batchQuestions"] === "number"
      ? { batchQuestions: parsed["batchQuestions"] }
      : {}),
    ...(typeof parsed["batchTargetQuestions"] === "number"
      ? { batchTargetQuestions: parsed["batchTargetQuestions"] }
      : {}),
    ...(typeof parsed["verifiedFixed"] === "number"
      ? { verifiedFixed: parsed["verifiedFixed"] }
      : {}),
    ...(typeof parsed["verifiedRejected"] === "number"
      ? { verifiedRejected: parsed["verifiedRejected"] }
      : {}),
    ...(typeof parsed["sampleQuestion"] === "string"
      ? { sampleQuestion: parsed["sampleQuestion"] }
      : {}),
    ...(typeof parsed["timestamp"] === "string" ? { timestamp: parsed["timestamp"] } : {}),
  };
}

function asQuizPreview(raw: string): QuizPreview | null {
  const parsed = parseJsonUnknown(raw);
  if (
    !isRecord(parsed) ||
    typeof parsed["previewId"] !== "string" ||
    typeof parsed["expiresAt"] !== "string" ||
    !Array.isArray(parsed["questions"])
  ) {
    return null;
  }
  return {
    previewId: parsed["previewId"],
    expiresAt: parsed["expiresAt"],
    questions: parsed["questions"].filter(isGeneratedQuestion),
  };
}

async function openStreamResponse(
  path: string,
  payload: unknown,
  signal: AbortSignal | undefined,
  csrfRetried = false,
): Promise<Response> {
  const token = await ensureCsrfToken(csrfRetried);
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    Accept: "text/event-stream",
  };
  if (token) {
    headers["X-XSRF-TOKEN"] = token;
  }

  const init: RequestInit = {
    method: "POST",
    credentials: "include",
    headers,
    body: JSON.stringify(payload),
    ...(signal ? { signal } : {}),
  };

  const response = await fetch(`/api${path}`, init);
  if (response.status === 403 && !csrfRetried) {
    clearCachedCsrfToken();
    return openStreamResponse(path, payload, signal, true);
  }
  return response;
}

async function streamQuizGenerationRequest(
  path: string,
  payload: unknown,
  options: QuizGenerationStreamOptions,
): Promise<QuizPreview> {
  const response = await openStreamResponse(path, payload, options.signal);

  if (!response.ok) {
    const rawError = await response.text().catch(() => "");
    const parsed = asStreamErrorPayload(rawError);
    throw new QuizGenerationStreamError(
      parsed?.message?.trim() ||
        (response.status >= 500
          ? "Máy chủ đang gặp sự cố. Vui lòng thử lại sau."
          : "Không thể bắt đầu tạo đề."),
      parsed?.status ?? response.status,
      parsed?.code ?? null,
      parsed?.retry_at,
    );
  }

  if (!response.body) {
    throw new QuizGenerationStreamError(
      "Trình duyệt không hỗ trợ đọc luồng tiến trình từ máy chủ.",
      502,
      "STREAM_UNSUPPORTED",
    );
  }

  const reader = response.body.getReader();
  const decoder = new TextDecoder("utf-8");
  let buffer = "";
  let finalResult: QuizPreview | null = null;

  const dispatchFrame = (frame: SseFrame) => {
    if (frame.event === "progress") {
      const event = asProgressEvent(frame.data);
      if (event && options.onEvent) {
        options.onEvent(event);
      }
      return;
    }
    if (frame.event === "result") {
      const result = asQuizPreview(frame.data);
      if (result) {
        finalResult = result;
      }
      return;
    }
    if (frame.event === "error") {
      const errPayload = asStreamErrorPayload(frame.data);
      throw new QuizGenerationStreamError(
        errPayload?.message?.trim() || "Đã xảy ra lỗi khi AI đang tạo đề.",
        errPayload?.status ?? 502,
        errPayload?.code ?? "AI_PROVIDER_ERROR",
        errPayload?.retry_at,
      );
    }
  };

  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) {
        buffer += decoder.decode();
        break;
      }
      buffer += decoder.decode(value, { stream: true });
      const { frames, remainder } = parseSseChunkBuffer(buffer);
      buffer = remainder;
      for (const frame of frames) {
        dispatchFrame(frame);
      }
    }

    if (buffer.trim()) {
      const { frames } = parseSseChunkBuffer(`${buffer}\n\n`);
      for (const frame of frames) {
        dispatchFrame(frame);
      }
    }
  } finally {
    reader.releaseLock();
  }

  if (!finalResult) {
    throw new QuizGenerationStreamError(
      "Kết nối theo dõi tiến trình bị ngắt trước khi nhận kết quả bộ đề. Vui lòng thử lại.",
      502,
      "STREAM_INTERRUPTED",
    );
  }

  return finalResult;
}

export async function generateQuizPreview(
  payload: GenerateQuizPayload,
  options?: QuizGenerationStreamOptions,
): Promise<QuizPreview> {
  if (options?.onEvent) {
    return streamQuizGenerationRequest("/quizzes/generate/stream", payload, options);
  }
  const response = await apiClient.post<QuizPreview>("/quizzes/generate", payload);
  return response.data;
}

export async function confirmQuizPreview(
  subjectId: string,
  payload: ConfirmQuizPayload,
): Promise<SavedQuiz> {
  const response = await apiClient.post<SavedQuiz>(
    "/subjects/" + subjectId + "/quizzes",
    payload,
  );
  return response.data;
}

export async function generateAdditionalQuestions(
  quizId: string,
  payload: AppendQuestionsGeneratePayload,
  options?: QuizGenerationStreamOptions,
): Promise<QuizPreview> {
  if (options?.onEvent) {
    return streamQuizGenerationRequest(
      `/quizzes/${quizId}/questions/generate/stream`,
      payload,
      options,
    );
  }
  const response = await apiClient.post<QuizPreview>(
    `/quizzes/${quizId}/questions/generate`,
    payload,
  );
  return response.data;
}

export async function confirmAppendQuestions(
  quizId: string,
  payload: ConfirmAppendQuestionsPayload,
): Promise<QuizDetail> {
  const response = await apiClient.post<QuizDetail>(
    `/quizzes/${quizId}/questions/append`,
    payload,
  );
  return response.data;
}
