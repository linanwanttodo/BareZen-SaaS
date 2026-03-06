/**
 * 平台服务状态，与后端 PlatformServiceStatus 契约一致。
 */
export type PlatformServiceStatus = "UP" | "DOWN" | "UNKNOWN";

/**
 * 单个服务的状态项。
 */
export interface ServiceStatusItem {
  name: string;
  status: PlatformServiceStatus;
  checkedAt: string;
}

/**
 * 服务状态聚合响应。
 */
export interface ServiceStatusResponse {
  services: ServiceStatusItem[];
  checkedAt: string;
}

/**
 * 平台环境信息。
 */
export interface PlatformEnvironmentResponse {
  environment: string;
  apiBase: string;
  docsUrl: string;
}

/**
 * 统一错误结构，与后端 ApiError 一致。
 */
export interface ApiError {
  code: string;
  message: string;
  traceId: string | null;
  timestamp: string;
  details: Record<string, string> | null;
}

/**
 * 统一响应包装。
 */
export interface ApiResponse<T> {
  data: T | null;
  error: ApiError | null;
}
