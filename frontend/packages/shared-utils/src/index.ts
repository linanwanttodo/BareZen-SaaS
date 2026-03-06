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
 * 请求统一响应结构并解包。
 */
export async function fetchPlatformApi<T>(baseURL: string, path: string): Promise<T> {
  const response = await fetch(baseURL + path, {
    headers: { Accept: "application/json" },
  });
  if (!response.ok) {
    throw new Error(`请求失败: HTTP ${response.status}`);
  }
  const payload = (await response.json()) as { data: T | null; error: ApiErrorShape | null };
  if (payload.error) {
    throw new PlatformApiError(payload.error);
  }
  if (payload.data === null) {
    throw new Error("响应缺少数据");
  }
  return payload.data;
}
