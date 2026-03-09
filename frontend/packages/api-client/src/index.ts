import { fetchPlatformApi, requestPlatformApi } from "@barezen/shared-utils";
import type {
  LoginRequest,
  LoginResponse,
  PlatformEnvironmentResponse,
  ServiceStatusResponse,
} from "@barezen/shared-types";

/**
 * 平台状态与环境 API。
 *
 * 只包含网关已实现的 /platform-api/v1 端点。
 */
export async function getPlatformEnvironment(
  apiBase: string,
): Promise<PlatformEnvironmentResponse> {
  return fetchPlatformApi<PlatformEnvironmentResponse>(
    apiBase,
    "/platform-api/v1/system/environment",
  );
}

export async function getServiceStatus(apiBase: string): Promise<ServiceStatusResponse> {
  return fetchPlatformApi<ServiceStatusResponse>(
    apiBase,
    "/platform-api/v1/system/services",
  );
}

export async function login(
  apiBase: string,
  request: LoginRequest,
): Promise<LoginResponse> {
  return requestPlatformApi<LoginResponse>(apiBase, "/platform-api/v1/auth/login", {
    method: "POST",
    body: JSON.stringify(request),
  });
}
