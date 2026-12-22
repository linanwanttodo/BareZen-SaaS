export * from "./tabRefresh";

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
let unauthorizedRefresher: (() => Promise<boolean>) | null = null;
let accessTokenProvider: (() => string | null) | null = null;

/**
 * 注册当前访问令牌提供器：续期后重试请求时用新令牌替换旧 Authorization 头。
 */
export function setAccessTokenProvider(provider: (() => string | null) | null): void {
  accessTokenProvider = provider;
}

/**
 * 注册全局未认证处理。触发一次后由调用方决定清理会话并跳转登录。
 */
export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

/**
 * 注册 401 时的续期回调：返回 true 表示已续期，可重试原请求。
 * 数据请求不再因为访问令牌过期被直接踢回登录页。
 */
export function setUnauthorizedRefresher(refresher: (() => Promise<boolean>) | null): void {
  unauthorizedRefresher = refresher;
}

async function retryOnUnauthorized<T>(run: () => Promise<T>): Promise<T> {
  try {
    return await run();
  } catch (error) {
    if (error instanceof PlatformApiError && error.code === "COMMON_UNAUTHORIZED"
        && unauthorizedRefresher) {
      const refreshed = await unauthorizedRefresher();
      if (refreshed) {
        return await run();
      }
    }
    if (error instanceof PlatformApiError && error.code === "COMMON_UNAUTHORIZED") {
      unauthorizedHandler?.();
    }
    throw error;
  }
}

export class PlatformApiError extends Error {
  readonly code: string;
  readonly traceId: string | null;
  /** HTTP 状态码；网络中断或超时等拿不到响应时为空。 */
  readonly status: number | null;

  constructor(error: ApiErrorShape, status: number | null = null) {
    super(error.message);
    this.name = "PlatformApiError";
    this.code = error.code;
    this.status = status;
    this.traceId = error.traceId;
  }
}

/**
 * 权限不足判定：403 或统一错误码 COMMON_FORBIDDEN 都算，其余交给网络或业务错误分支。
 */
export function isForbiddenError(error: unknown): boolean {
  return error instanceof PlatformApiError
    && (error.status === 403 || error.code === "COMMON_FORBIDDEN");
}

/**
 * 非统一错误响应判定：网关或代理返回了非 JSON 错误页，后端没有给出可读信息。
 * 这类失败应显示服务不可用文案，不能把合成状态码直接展示给用户。
 */
export function isUpstreamFailure(error: unknown): boolean {
  return error instanceof PlatformApiError && error.code === "COMMON_UPSTREAM_ERROR";
}

/**
 * 分页列表结果：条目与响应头里的总数、页码信息。
 */
export interface PagedResult<T> {
  items: T[];
  total: number | null;
  page: number | null;
  pageSize: number | null;
}

/**
 * 请求分页列表并解包。总数、页码来自响应头 X-Total-Count / X-Page / X-Page-Size；
 * 服务端未返回时为 null，调用方自行回退。
 */
export async function requestPlatformApiPage<T>(
  baseURL: string,
  path: string,
  init: RequestInit = {},
): Promise<PagedResult<T>> {
  const response = await retryOnUnauthorized(
    () => fetchPlatformEnvelope(baseURL, path, init));
  const parseHeader = (name: string) => {
    const value = response.headers.get(name);
    if (value === null || value.trim() === "" || Number.isNaN(Number(value))) {
      return null;
    }
    return Number(value);
  };
  const items = await extractEnvelopeData<T[]>(response);
  if (!Array.isArray(items)) {
    throw new Error("分页响应缺少列表数据");
  }
  return {
    items,
    total: parseHeader("X-Total-Count"),
    page: parseHeader("X-Page"),
    pageSize: parseHeader("X-Page-Size"),
  };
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
  return retryOnUnauthorized(async () => {
    const response = await fetchPlatformEnvelope(baseURL, path, init);
    return extractEnvelopeData<T>(response, options);
  });
}

async function fetchPlatformEnvelope(
  baseURL: string,
  path: string,
  init: RequestInit = {},
): Promise<Response> {
  const headers = new Headers(init.headers);
  headers.set("Accept", "application/json");
  if (init.body !== undefined && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  if (headers.has("Authorization") && accessTokenProvider) {
    const token = accessTokenProvider();
    if (token) {
      headers.set("Authorization", `Bearer ${token}`);
    }
  }

  return fetch(baseURL + path, {
    signal: init.signal ?? AbortSignal.timeout(10_000),
    ...init,
    headers,
  });
}

async function extractEnvelopeData<T>(
  response: Response,
  options: { allowNullData?: boolean } = {},
): Promise<T> {
  let payload: ApiEnvelope<T> | null = null;
  try {
    payload = (await response.json()) as ApiEnvelope<T>;
  } catch {
    payload = null;
  }

  const errorPayload = payload?.error;
  if (errorPayload && typeof errorPayload === "object" && typeof errorPayload.code === "string") {
    throw new PlatformApiError(errorPayload, response.status);
  }
  if (!response.ok) {
    throw new PlatformApiError(
      {
        code: "COMMON_UPSTREAM_ERROR",
        message: `请求失败: HTTP ${response.status}`,
        traceId: null,
        timestamp: new Date().toISOString(),
        details: null,
      },
      response.status,
    );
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
