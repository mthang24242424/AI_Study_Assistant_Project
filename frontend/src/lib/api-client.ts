import {
  AxiosHeaders,
  create,
  isAxiosError,
  type AxiosError,
  type InternalAxiosRequestConfig,
} from "axios";
import type {
  ApiErrorResponse,
  CsrfResponse,
  ParsedApiError,
} from "@/types/auth";

interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _csrfRetry?: boolean;
}

const MUTATING_METHODS = new Set(["post", "put", "patch", "delete"]);
const AUTH_PUBLIC_PATH_PATTERN = /\/auth\/(login|register|csrf)$/;

let csrfPromise: Promise<string | null> | null = null;
let cachedCsrfToken: string | null = null;
let unauthorizedHandler: (() => void) | null = null;

export const apiClient = create({
  baseURL: "/api",
  withCredentials: true,
  headers: {
    "Content-Type": "application/json",
  },
});

export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

export function readCookie(name: string): string | null {
  if (typeof document === "undefined") {
    return null;
  }

  const encodedName = `${encodeURIComponent(name)}=`;
  const cookies = document.cookie ? document.cookie.split("; ") : [];
  for (const entry of cookies) {
    if (entry.startsWith(encodedName)) {
      return decodeURIComponent(entry.slice(encodedName.length));
    }
  }
  return null;
}

export function clearCachedCsrfToken(): void {
  cachedCsrfToken = null;
}

async function fetchCsrfFromServer(): Promise<string | null> {
  const response = await apiClient.get<CsrfResponse>("/auth/csrf");
  const cookieToken = readCookie("XSRF-TOKEN");
  const resolved = cookieToken ?? response.data?.token ?? null;
  cachedCsrfToken = resolved;
  return resolved;
}

export async function ensureCsrfToken(forceRefresh = false): Promise<string | null> {
  if (!forceRefresh) {
    const existing = readCookie("XSRF-TOKEN") ?? cachedCsrfToken;
    if (existing) {
      return existing;
    }
  }

  if (!csrfPromise) {
    csrfPromise = fetchCsrfFromServer().finally(() => {
      csrfPromise = null;
    });
  }

  return csrfPromise;
}

function attachCsrfHeader(
  config: InternalAxiosRequestConfig,
  token: string,
): void {
  const headers = AxiosHeaders.from(config.headers);
  headers.set("X-XSRF-TOKEN", token);
  config.headers = headers;
}

apiClient.interceptors.request.use(async (config) => {
  const method = config.method?.toLowerCase();
  if (method && MUTATING_METHODS.has(method)) {
    const token = await ensureCsrfToken();
    if (token) {
      attachCsrfHeader(config, token);
    }
  }
  return config;
});

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError<ApiErrorResponse>) => {
    const config = error.config as RetryableRequestConfig | undefined;
    const status = error.response?.status;
    const method = config?.method?.toLowerCase();

    if (
      status === 403 &&
      config &&
      !config._csrfRetry &&
      method &&
      MUTATING_METHODS.has(method)
    ) {
      config._csrfRetry = true;
      clearCachedCsrfToken();
      const freshToken = await ensureCsrfToken(true);
      if (freshToken) {
        attachCsrfHeader(config, freshToken);
        return apiClient(config);
      }
    }

    const requestUrl = config?.url ?? "";
    if (status === 401 && !AUTH_PUBLIC_PATH_PATTERN.test(requestUrl)) {
      unauthorizedHandler?.();
    }

    return Promise.reject(error);
  },
);

function normalizeFieldErrors(
  raw: Record<string, string> | undefined,
): Record<string, string> {
  if (!raw) {
    return {};
  }

  const normalized: Record<string, string> = {};
  for (const [key, value] of Object.entries(raw)) {
    if (key === "fullName") {
      normalized["full_name"] = value;
    } else {
      normalized[key] = value;
    }
  }
  return normalized;
}

export function extractApiError(error: unknown): ParsedApiError {
  if (!isAxiosError<ApiErrorResponse>(error)) {
    return {
      status: null,
      code: null,
      message: "Đã xảy ra lỗi không xác định. Vui lòng thử lại.",
      fieldErrors: {},
    };
  }

  if (!error.response) {
    return {
      status: null,
      code: null,
      message: "Không thể kết nối đến máy chủ. Kiểm tra Backend hoặc mạng của bạn.",
      fieldErrors: {},
    };
  }

  const data = error.response.data;
  const status = error.response.status;
  const code = data?.code ?? null;
  const message =
    data?.message?.trim() ||
    (status >= 500
      ? "Máy chủ đang gặp sự cố. Vui lòng thử lại sau."
      : "Yêu cầu không hợp lệ.");

  return {
    status,
    code,
    message,
    fieldErrors: normalizeFieldErrors(data?.field_errors),
  };
}
