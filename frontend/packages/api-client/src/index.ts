import { fetchPlatformApi, requestPlatformApi } from "@barezen/shared-utils";
import type {
  LoginRequest,
  LoginResponse,
  PlatformEnvironmentResponse,
  PriceView,
  ProductDetailView,
  ProductView,
  ServiceStatusResponse,
  TenantView,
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

export async function getTenants(
  apiBase: string,
  accessToken?: string,
): Promise<TenantView[]> {
  return requestPlatformApi<TenantView[]>(apiBase, "/admin-api/v1/tenants", {
    headers: authHeaders(accessToken),
  });
}

export async function createTenant(
  apiBase: string,
  request: { name: string; slug: string },
  accessToken?: string,
): Promise<TenantView> {
  return requestPlatformApi<TenantView>(apiBase, "/admin-api/v1/tenants", {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}

function authHeaders(accessToken?: string): Record<string, string> {
  return accessToken ? { Authorization: `Bearer ${accessToken}` } : {};
}

export async function getProducts(
  apiBase: string,
  accessToken?: string,
): Promise<ProductView[]> {
  return requestPlatformApi<ProductView[]>(apiBase, "/admin-api/v1/catalog/products", {
    headers: authHeaders(accessToken),
  });
}

export async function createProduct(
  apiBase: string,
  request: { code: string; name: string; description?: string },
  accessToken?: string,
): Promise<ProductView> {
  return requestPlatformApi<ProductView>(apiBase, "/admin-api/v1/catalog/products", {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}

export async function getProductDetail(
  apiBase: string,
  productId: string,
  accessToken?: string,
): Promise<ProductDetailView> {
  return requestPlatformApi<ProductDetailView>(
    apiBase,
    `/admin-api/v1/catalog/products/${productId}/detail`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createPlan(
  apiBase: string,
  productId: string,
  request: { code: string; name: string; billingInterval: string; intervalCount: number },
  accessToken?: string,
): Promise<{ id: string }> {
  return requestPlatformApi(
    apiBase,
    `/admin-api/v1/catalog/products/${productId}/plans`,
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function createPrice(
  apiBase: string,
  planId: string,
  request: { currency: string; unitAmount: number; type: string },
  accessToken?: string,
): Promise<PriceView> {
  return requestPlatformApi<PriceView>(apiBase, `/admin-api/v1/catalog/plans/${planId}/prices`, {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}
