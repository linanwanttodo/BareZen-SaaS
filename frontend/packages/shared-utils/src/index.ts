/**
 * 平台 API 客户端。
 *
 * 所有请求走统一响应结构；端点不可用时抛出 ApiError 供 UI 显示 Error 状态，
 * 不用假数据填充。
 */

interface ApiErrorShape {
  code: string;
  message: string;
  traceId: string | null;
  timestamp: string;
  details: Record<string, string> | null;
}

interface ApiEnvelope<T> {
  data: T | null;
  error: ApiErrorShape | null;
}

let unauthorizedHandler: (() => void) | null = null;

/**
 * 注册全局未认证处理。触发一次后由调用方决定清理会话并跳转登录。
 */
export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

export class PlatformApiError extends Error {
  readonly code: string;
  readonly traceId: string | null;

  constructor(error: ApiErrorShape) {
    super(error.message);
    this.name = "PlatformApiError";
    this.code = error.code;
    this.traceId = error.traceId;
  }
}

/**
 * 请求统一响应结构并解包。非 2xx 时优先使用响应体中的统一错误。
 */
export async function requestPlatformApi<T>(
  baseURL: string,
  path: string,
  init: RequestInit = {},
  options: { allowNullData?: boolean } = {},
): Promise<T> {
  const headers = new Headers(init.headers);
  headers.set("Accept", "application/json");
  if (init.body !== undefined && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }

  const response = await fetch(baseURL + path, {
    signal: init.signal ?? AbortSignal.timeout(10_000),
    ...init,
    headers,
  });

  let payload: ApiEnvelope<T> | null = null;
  try {
    payload = (await response.json()) as ApiEnvelope<T>;
  } catch {
    payload = null;
  }

  const errorPayload = payload?.error;
  if (errorPayload && typeof errorPayload === "object" && typeof errorPayload.code === "string") {
    if (errorPayload.code === "COMMON_UNAUTHORIZED") {
      unauthorizedHandler?.();
    }
    throw new PlatformApiError(errorPayload);
  }
  if (!response.ok) {
    throw new Error(`请求失败: HTTP ${response.status}`);
  }
  if (payload === null || payload.data === null) {
    if (options.allowNullData) {
      return null as T;
    }
    throw new Error("响应缺少数据");
  }
  return payload.data;
}

export function fetchPlatformApi<T>(baseURL: string, path: string): Promise<T> {
  return requestPlatformApi<T>(baseURL, path);
}