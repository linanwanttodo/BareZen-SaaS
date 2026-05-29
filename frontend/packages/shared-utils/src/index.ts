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

const ZERO_DECIMAL_CURRENCIES = new Set(["JPY", "KRW", "VND", "CLP", "ISK"]);
const THREE_DECIMAL_CURRENCIES = new Set(["BHD", "KWD", "JOD", "TND"]);

/**
 * 货币最小单位换算因子：默认两位小数，零小数与三位小数币种单独处理。
 */
export function minorUnitFactor(currency: string): number {
  const code = (currency ?? "").trim().toUpperCase();
  if (ZERO_DECIMAL_CURRENCIES.has(code)) {
    return 1;
  }
  if (THREE_DECIMAL_CURRENCIES.has(code)) {
    return 1000;
  }
  return 100;
}

/**
 * 把最小货币单位金额格式化为带货币符号的本地化字符串。
 */
export function formatMinorAmount(amount: number, currency: string): string {
  const code = (currency ?? "").trim().toUpperCase() || "CNY";
  const value = amount / minorUnitFactor(code);
  try {
    return new Intl.NumberFormat("zh-CN", { style: "currency", currency: code }).format(value);
  } catch {
    return `${value.toFixed(ZERO_DECIMAL_CURRENCIES.has(code) ? 0 : 2)} ${code}`;
  }
}

/**
 * 统一日期时间展示。
 */
export function formatDateTime(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return date.toLocaleString("zh-CN");
}
