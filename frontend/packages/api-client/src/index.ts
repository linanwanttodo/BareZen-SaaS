import {
  fetchPlatformApi,
  requestPlatformApi,
  requestPlatformApiPage,
} from "@barezen/shared-utils";
import type { PagedResult } from "@barezen/shared-utils";
import type {
  LoginRequest,
  LoginResponse,
  RefreshTokenRequest,
  PlatformEnvironmentResponse,
  CustomerView,
  CheckoutPayResponse,
  CheckoutPublicSessionView,
  EntitlementCheckView,
  EntitlementView,
  FeatureView,
  InvoiceView,
  InvoiceTrendPoint,
  PaymentTrendPoint,
  MeterView,
  NotificationMessageView,
  NotificationTemplateView,
  PlanFeatureView,
  PriceView,
  ProductDetailView,
  PaymentIntentView,
  ProductView,
  RefundView,
  SubscriptionView,
  UsageAggregateView,
  UsageEventView,
  RotatedSecretView,
  WebhookDeliveryView,
  WebhookEndpointView,
  ServiceStatusResponse,
  QueueDepthResponse,
  MemberView,
  TenantView,
  UserView,
  RoleView,
  PermissionView,
  LoginRecordView,
  ApplicationView,
  ApplicationAuditView,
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

/**
 * 平台统计：租户数、客户数、订阅数、账单与支付汇总。
 * 各域统计来自各自服务，任一服务不可用时对应字段为 null。
 */
export interface PlatformStats {
  tenants: number | null;
  activeTenants: number | null;
  customers: number | null;
  activeSubscriptions: number | null;
  invoices: number | null;
  paidByCurrency: Record<string, number> | null;
  payments: number | null;
  succeededPayments: number | null;
}

interface TenantBillingStats {
  invoices: number;
  paidInvoices: number;
  paidByCurrency: Record<string, number>;
}

export async function getPlatformStats(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
): Promise<PlatformStats> {
  const headers = authHeaders(accessToken);
  const safe = async <T>(promise: Promise<T>): Promise<T | null> => {
    try {
      return await promise;
    } catch {
      return null;
    }
  };
  const [tenantStats, subscriptionStats, billingStats, paymentStats] = await Promise.all([
    safe(requestPlatformApi<Record<string, number>>(
      apiBase, "/admin-api/v1/tenants/stats", { headers })),
    safe(requestPlatformApi<Record<string, number>>(
      apiBase,
      `/admin-api/v1/subscriptions/tenants/${encodeURIComponent(tenantId)}/stats`,
      { headers })),
    safe(requestPlatformApi<TenantBillingStats>(
      apiBase,
      `/admin-api/v1/billing/tenants/${encodeURIComponent(tenantId)}/stats`,
      { headers })),
    safe(requestPlatformApi<Record<string, number>>(
      apiBase,
      `/admin-api/v1/payments/tenants/${encodeURIComponent(tenantId)}/stats`,
      { headers })),
  ]);
  return {
    tenants: tenantStats?.total ?? null,
    activeTenants: tenantStats?.active ?? null,
    customers: subscriptionStats?.customers ?? null,
    activeSubscriptions: subscriptionStats?.activeSubscriptions ?? null,
    invoices: billingStats?.invoices ?? null,
    paidByCurrency: billingStats?.paidByCurrency ?? null,
    payments: paymentStats?.intents ?? null,
    succeededPayments: paymentStats?.succeeded ?? null,
  };
}

export async function getServiceStatus(
  apiBase: string,
  accessToken?: string,
): Promise<ServiceStatusResponse> {
  return requestPlatformApi<ServiceStatusResponse>(
    apiBase,
    "/platform-api/v1/system/services",
    { headers: authHeaders(accessToken) },
  );
}

export async function getQueueDepth(
  apiBase: string,
  accessToken?: string,
): Promise<QueueDepthResponse> {
  return requestPlatformApi<QueueDepthResponse>(
    apiBase,
    "/platform-api/v1/system/queues",
    { headers: authHeaders(accessToken) },
  );
}

/**
 * 公开结账会话查询，不要求令牌。
 */
export async function getCheckoutSession(
  apiBase: string,
  sessionId: string,
): Promise<CheckoutPublicSessionView> {
  return requestPlatformApi<CheckoutPublicSessionView>(
    apiBase,
    `/platform-api/v1/checkout/sessions/${encodeURIComponent(sessionId)}`,
  );
}

/**
 * 公开结账支付。金额与币种由服务端从目录读取，客户端不提交。
 */
export async function payCheckoutSession(
  apiBase: string,
  sessionId: string,
  providerReference?: string,
  provider?: string,
  returnUrl?: string,
): Promise<CheckoutPayResponse> {
  return requestPlatformApi<CheckoutPayResponse>(
    apiBase,
    `/platform-api/v1/checkout/sessions/${encodeURIComponent(sessionId)}/pay`,
    {
      method: "POST",
      body: JSON.stringify({
        ...(providerReference ? { providerReference } : {}),
        ...(provider ? { provider } : {}),
        ...(returnUrl ? { returnUrl } : {}),
      }),
    },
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

/**
 * 公开注册。成功只表示请求已受理，需要邮箱验证后才能登录。
 */
export async function register(
  apiBase: string,
  request: { email: string; password: string; displayName: string },
): Promise<{ message: string }> {
  return requestPlatformApi<{ message: string }>(apiBase, "/platform-api/v1/auth/register", {
    method: "POST",
    body: JSON.stringify(request),
  });
}

/**
 * 消费邮箱验证令牌并激活账号。
 */
export async function verifyEmail(apiBase: string, token: string): Promise<void> {
  await requestPlatformApi<null>(apiBase, "/platform-api/v1/auth/verify-email", {
    method: "POST",
    body: JSON.stringify({ token }),
  }, { allowNullData: true });
}

/**
 * 用刷新令牌换取新的访问令牌，旧刷新令牌立即失效。
 */
export async function refreshLogin(
  apiBase: string,
  refreshToken: string,
): Promise<LoginResponse> {
  const body: RefreshTokenRequest = { refreshToken };
  return requestPlatformApi<LoginResponse>(apiBase, "/platform-api/v1/auth/refresh", {
    method: "POST",
    body: JSON.stringify(body),
  });
}

/**
 * 撤销刷新令牌。本地会话无论如何都会被清除。
 */
export async function logoutSession(
  apiBase: string,
  refreshToken: string,
): Promise<void> {
  const body: RefreshTokenRequest = { refreshToken };
  await requestPlatformApi<null>(apiBase, "/platform-api/v1/auth/logout", {
    method: "POST",
    body: JSON.stringify(body),
  }, { allowNullData: true });
}

export async function getUsers(
  apiBase: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<PagedResult<UserView>> {
  return requestPlatformApiPage<UserView>(
    apiBase,
    `/admin-api/v1/identity/users/all?page=${page}&size=${size}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createUser(
  apiBase: string,
  request: { email: string; password: string; displayName: string },
  accessToken?: string,
): Promise<UserView> {
  return requestPlatformApi<UserView>(apiBase, "/admin-api/v1/identity/users", {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}

export async function assignUserRoles(
  apiBase: string,
  userId: string,
  roles: string[],
  accessToken?: string,
): Promise<UserView> {
  return requestPlatformApi<UserView>(
    apiBase,
    `/admin-api/v1/identity/users/${encodeURIComponent(userId)}/roles`,
    { method: "POST", body: JSON.stringify({ roles }), headers: authHeaders(accessToken) },
  );
}

export async function getUserLoginRecords(
  apiBase: string,
  userId: string,
  accessToken?: string,
): Promise<LoginRecordView[]> {
  return requestPlatformApi<LoginRecordView[]>(
    apiBase,
    `/admin-api/v1/identity/users/${encodeURIComponent(userId)}/login-records`,
    { headers: authHeaders(accessToken) },
  );
}

export async function getRoles(
  apiBase: string,
  accessToken?: string,
): Promise<RoleView[]> {
  return requestPlatformApi<RoleView[]>(
    apiBase, "/admin-api/v1/identity/roles", { headers: authHeaders(accessToken) });
}

export async function getPermissions(
  apiBase: string,
  accessToken?: string,
): Promise<PermissionView[]> {
  return requestPlatformApi<PermissionView[]>(
    apiBase, "/admin-api/v1/identity/permissions", { headers: authHeaders(accessToken) });
}

export async function getRolePermissions(
  apiBase: string,
  roleCode: string,
  accessToken?: string,
): Promise<{ role: string; permissions: string[] }> {
  return requestPlatformApi<{ role: string; permissions: string[] }>(
    apiBase,
    `/admin-api/v1/identity/roles/${encodeURIComponent(roleCode)}/permissions`,
    { headers: authHeaders(accessToken) });
}

export async function assignRolePermissions(
  apiBase: string,
  roleCode: string,
  permissions: string[],
  accessToken?: string,
): Promise<{ role: string; permissions: string[] }> {
  return requestPlatformApi<{ role: string; permissions: string[] }>(
    apiBase,
    `/admin-api/v1/identity/roles/${encodeURIComponent(roleCode)}/permissions`,
    { method: "POST", body: JSON.stringify({ permissions }), headers: authHeaders(accessToken) });
}

export async function getTenantMembers(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
): Promise<MemberView[]> {
  return requestPlatformApi<MemberView[]>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/members`,
    { headers: authHeaders(accessToken) },
  );
}

export async function addTenantMember(
  apiBase: string,
  tenantId: string,
  request: { userId: string; role: string },
  accessToken?: string,
): Promise<MemberView> {
  return requestPlatformApi<MemberView>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/members`,
    {
      method: "POST",
      body: JSON.stringify(request),
      headers: authHeaders(accessToken),
    },
  );
}

export async function changeTenantMemberRole(
  apiBase: string,
  tenantId: string,
  memberId: string,
  role: string,
  accessToken?: string,
): Promise<MemberView> {
  return requestPlatformApi<MemberView>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/members/${encodeURIComponent(memberId)}/role`,
    {
      method: "PATCH",
      body: JSON.stringify({ role }),
      headers: authHeaders(accessToken),
    },
  );
}

export async function removeTenantMember(
  apiBase: string,
  tenantId: string,
  memberId: string,
  accessToken?: string,
): Promise<null> {
  return requestPlatformApi<null>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/members/${encodeURIComponent(memberId)}`,
    { method: "DELETE", headers: authHeaders(accessToken) },
    { allowNullData: true },
  );
}

export async function getMyTenants(
  apiBase: string,
  accessToken?: string,
): Promise<TenantView[]> {
  return requestPlatformApi<TenantView[]>(apiBase, "/admin-api/v1/tenants/my", {
    headers: authHeaders(accessToken),
  });
}

export async function getMyTenantApplications(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<ApplicationView[]> {
  const query = `?page=${page}&size=${size}`;
  return requestPlatformApi<ApplicationView[]>(
    apiBase,
    `/admin-api/v1/tenants/my/${encodeURIComponent(tenantId)}/applications${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function getTenantApplications(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<ApplicationView[]> {
  const query = `?page=${page}&size=${size}`;
  return requestPlatformApi<ApplicationView[]>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/applications${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createTenantApplication(
  apiBase: string,
  tenantId: string,
  request: { name: string },
  accessToken?: string,
): Promise<ApplicationView> {
  return requestPlatformApi<ApplicationView>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/applications`,
    {
      method: "POST",
      body: JSON.stringify(request),
      headers: authHeaders(accessToken),
    },
  );
}

export async function getApplicationAudit(
  apiBase: string,
  tenantId: string,
  applicationId: string,
  accessToken?: string,
): Promise<ApplicationAuditView[]> {
  return requestPlatformApi<ApplicationAuditView[]>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/applications/${encodeURIComponent(applicationId)}/audit`,
    { headers: authHeaders(accessToken) },
  );
}

export async function rotateApplicationKey(
  apiBase: string,
  tenantId: string,
  applicationId: string,
  accessToken?: string,
): Promise<ApplicationView> {
  return requestPlatformApi<ApplicationView>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/applications/${encodeURIComponent(applicationId)}/rotate-key`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function disableApplication(
  apiBase: string,
  tenantId: string,
  applicationId: string,
  accessToken?: string,
): Promise<ApplicationView> {
  return requestPlatformApi<ApplicationView>(
    apiBase,
    `/admin-api/v1/tenants/${encodeURIComponent(tenantId)}/applications/${encodeURIComponent(applicationId)}/disable`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function getTenants(
  apiBase: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<TenantView[]> {
  const query = `?page=${page}&size=${size}`;
  return requestPlatformApi<TenantView[]>(apiBase, `/admin-api/v1/tenants${query}`, {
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
  tenantId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<ProductView[]> {
  const query = `?tenantId=${encodeURIComponent(tenantId)}&page=${page}&size=${size}`;
  return requestPlatformApi<ProductView[]>(
    apiBase,
    `/admin-api/v1/catalog/products${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createProduct(
  apiBase: string,
  tenantId: string,
  request: { code: string; name: string; description?: string },
  accessToken?: string,
): Promise<ProductView> {
  return requestPlatformApi<ProductView>(
    apiBase,
    `/admin-api/v1/catalog/products?tenantId=${encodeURIComponent(tenantId)}`, {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}

export async function getProductDetail(
  apiBase: string,
  tenantId: string,
  productId: string,
  accessToken?: string,
): Promise<ProductDetailView> {
  return requestPlatformApi<ProductDetailView>(
    apiBase,
    `/admin-api/v1/catalog/products/${encodeURIComponent(productId)}/detail`
      + `?tenantId=${encodeURIComponent(tenantId)}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createPlan(
  apiBase: string,
  tenantId: string,
  productId: string,
  request: { code: string; name: string; billingInterval: string; intervalCount: number },
  accessToken?: string,
): Promise<{ id: string }> {
  return requestPlatformApi(
    apiBase,
    `/admin-api/v1/catalog/products/${encodeURIComponent(productId)}/plans`
      + `?tenantId=${encodeURIComponent(tenantId)}`,
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function createPrice(
  apiBase: string,
  tenantId: string,
  planId: string,
  request: { currency: string; unitAmount: number; type: string },
  accessToken?: string,
): Promise<PriceView> {
  return requestPlatformApi<PriceView>(
    apiBase,
    `/admin-api/v1/catalog/plans/${encodeURIComponent(planId)}/prices`
      + `?tenantId=${encodeURIComponent(tenantId)}`, {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}

export async function getCustomerByEmail(
  apiBase: string,
  email: string,
  tenantId: string,
  accessToken?: string,
): Promise<CustomerView> {
  const query = `?email=${encodeURIComponent(email)}&tenantId=${encodeURIComponent(tenantId)}`;
  return requestPlatformApi<CustomerView>(
    apiBase,
    `/admin-api/v1/subscriptions/customers${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function getCustomers(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<PagedResult<CustomerView>> {
  const query = `?page=${page}&size=${size}`;
  return requestPlatformApiPage<CustomerView>(
    apiBase,
    `/admin-api/v1/subscriptions/tenants/${encodeURIComponent(tenantId)}/customers${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function updateCustomer(
  apiBase: string,
  customerId: string,
  request: { name: string; externalRef: string | null; status: string },
  accessToken?: string,
): Promise<CustomerView> {
  return requestPlatformApi<CustomerView>(
    apiBase,
    `/admin-api/v1/subscriptions/customers/${encodeURIComponent(customerId)}`,
    {
      method: "PUT",
      body: JSON.stringify(request),
      headers: authHeaders(accessToken),
    },
  );
}

export async function getSubscriptions(
  apiBase: string,
  customerId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<SubscriptionView[]> {
  const query = `?customerId=${encodeURIComponent(customerId)}&page=${page}&size=${size}`;
  return requestPlatformApi<SubscriptionView[]>(
    apiBase,
    `/admin-api/v1/subscriptions/subscriptions${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function cancelSubscription(
  apiBase: string,
  subscriptionId: string,
  atPeriodEnd: boolean,
  accessToken?: string,
): Promise<SubscriptionView> {
  return requestPlatformApi<SubscriptionView>(
    apiBase,
    `/admin-api/v1/subscriptions/subscriptions/${encodeURIComponent(subscriptionId)}/cancel`,
    {
      method: "POST",
      body: JSON.stringify({ atPeriodEnd }),
      headers: authHeaders(accessToken),
    },
  );
}

export async function renewSubscription(
  apiBase: string,
  subscriptionId: string,
  paymentReference: string,
  accessToken?: string,
): Promise<SubscriptionView> {
  return requestPlatformApi<SubscriptionView>(
    apiBase,
    `/admin-api/v1/subscriptions/subscriptions/${encodeURIComponent(subscriptionId)}/renew`,
    {
      method: "POST",
      body: JSON.stringify({ paymentReference }),
      headers: authHeaders(accessToken),
    },
  );
}

export async function resumeSubscription(
  apiBase: string,
  subscriptionId: string,
  accessToken?: string,
): Promise<SubscriptionView> {
  return requestPlatformApi<SubscriptionView>(
    apiBase,
    `/admin-api/v1/subscriptions/subscriptions/${encodeURIComponent(subscriptionId)}/resume`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function pauseSubscription(
  apiBase: string,
  subscriptionId: string,
  accessToken?: string,
): Promise<SubscriptionView> {
  return requestPlatformApi<SubscriptionView>(
    apiBase,
    `/admin-api/v1/subscriptions/subscriptions/${encodeURIComponent(subscriptionId)}/pause`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function resumePausedSubscription(
  apiBase: string,
  subscriptionId: string,
  accessToken?: string,
): Promise<SubscriptionView> {
  return requestPlatformApi<SubscriptionView>(
    apiBase,
    `/admin-api/v1/subscriptions/subscriptions/${encodeURIComponent(subscriptionId)}/resume-pause`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function getPaymentIntents(
  apiBase: string,
  customerId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<PaymentIntentView[]> {
  const query = `?customerId=${encodeURIComponent(customerId)}&page=${page}&size=${size}`;
  return requestPlatformApi<PaymentIntentView[]>(
    apiBase,
    `/admin-api/v1/payments/intents${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createPaymentIntent(
  apiBase: string,
  request: {
    tenantId: string;
    customerId: string;
    subscriptionId?: string;
    amount: number;
    currency: string;
    description?: string;
    idempotencyKey: string;
  },
  accessToken?: string,
): Promise<PaymentIntentView> {
  return requestPlatformApi<PaymentIntentView>(apiBase, "/admin-api/v1/payments/intents", {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}

export async function confirmPaymentIntent(
  apiBase: string,
  intentId: string,
  providerReference: string,
  accessToken?: string,
): Promise<PaymentIntentView> {
  return requestPlatformApi<PaymentIntentView>(
    apiBase,
    `/admin-api/v1/payments/intents/${encodeURIComponent(intentId)}/confirm`,
    {
      method: "POST",
      body: JSON.stringify({ providerReference }),
      headers: authHeaders(accessToken),
    },
  );
}

export async function createRefund(
  apiBase: string,
  intentId: string,
  request: { amount: number; reason?: string; idempotencyKey: string },
  accessToken?: string,
): Promise<RefundView> {
  return requestPlatformApi<RefundView>(
    apiBase,
    `/admin-api/v1/payments/intents/${encodeURIComponent(intentId)}/refunds`,
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function getInvoices(
  apiBase: string,
  customerId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<InvoiceView[]> {
  const query = `?customerId=${encodeURIComponent(customerId)}&page=${page}&size=${size}`;
  return requestPlatformApi<InvoiceView[]>(apiBase, `/admin-api/v1/billing/invoices${query}`, {
    headers: authHeaders(accessToken),
  });
}

/**
 * 近 N 天账单趋势，日期缺失补零。
 */
export async function getInvoiceTrend(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
  days = 14,
): Promise<InvoiceTrendPoint[]> {
  const query = `?days=${days}`;
  return requestPlatformApi<InvoiceTrendPoint[]>(
    apiBase,
    `/admin-api/v1/billing/tenants/${encodeURIComponent(tenantId)}/trends${query}`,
    { headers: authHeaders(accessToken) },
  );
}

/**
 * 近 N 天支付趋势，日期缺失补零。
 */
export async function getPaymentTrend(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
  days = 14,
): Promise<PaymentTrendPoint[]> {
  const query = `?days=${days}`;
  return requestPlatformApi<PaymentTrendPoint[]>(
    apiBase,
    `/admin-api/v1/payments/tenants/${encodeURIComponent(tenantId)}/trends${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function getInvoice(
  apiBase: string,
  invoiceId: string,
  accessToken?: string,
): Promise<InvoiceView> {
  return requestPlatformApi<InvoiceView>(
    apiBase,
    `/admin-api/v1/billing/invoices/${encodeURIComponent(invoiceId)}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createInvoice(
  apiBase: string,
  request: {
    tenantId: string;
    customerId: string;
    subscriptionId?: string;
    currency: string;
    periodStart: string;
    periodEnd: string;
    dueAt: string;
  },
  accessToken?: string,
): Promise<InvoiceView> {
  return requestPlatformApi<InvoiceView>(apiBase, "/admin-api/v1/billing/invoices", {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}

export async function addInvoiceLine(
  apiBase: string,
  invoiceId: string,
  request: { description: string; quantity: number; unitAmount: number },
  accessToken?: string,
): Promise<InvoiceView> {
  return requestPlatformApi<InvoiceView>(
    apiBase,
    `/admin-api/v1/billing/invoices/${encodeURIComponent(invoiceId)}/lines`,
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function finalizeInvoice(
  apiBase: string,
  invoiceId: string,
  accessToken?: string,
): Promise<InvoiceView> {
  return requestPlatformApi<InvoiceView>(
    apiBase,
    `/admin-api/v1/billing/invoices/${encodeURIComponent(invoiceId)}/finalize`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function markInvoicePaid(
  apiBase: string,
  invoiceId: string,
  amount: number,
  accessToken?: string,
): Promise<InvoiceView> {
  return requestPlatformApi<InvoiceView>(
    apiBase,
    `/admin-api/v1/billing/invoices/${encodeURIComponent(invoiceId)}/mark-paid`,
    { method: "POST", body: JSON.stringify({ amount }), headers: authHeaders(accessToken) },
  );
}

export async function voidInvoice(
  apiBase: string,
  invoiceId: string,
  accessToken?: string,
): Promise<InvoiceView> {
  return requestPlatformApi<InvoiceView>(
    apiBase,
    `/admin-api/v1/billing/invoices/${encodeURIComponent(invoiceId)}/void`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function getMeters(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<MeterView[]> {
  const query = `?tenantId=${encodeURIComponent(tenantId)}&page=${page}&size=${size}`;
  return requestPlatformApi<MeterView[]>(apiBase, `/admin-api/v1/usage/meters${query}`, {
    headers: authHeaders(accessToken),
  });
}

export async function createMeter(
  apiBase: string,
  request: { tenantId: string; code: string; name: string; unit: string },
  accessToken?: string,
): Promise<MeterView> {
  return requestPlatformApi<MeterView>(apiBase, "/admin-api/v1/usage/meters", {
    method: "POST",
    body: JSON.stringify(request),
    headers: authHeaders(accessToken),
  });
}

export async function getUsageEvents(
  apiBase: string,
  meterId: string,
  customerId: string,
  from: string,
  to: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<UsageEventView[]> {
  const query = `?meterId=${encodeURIComponent(meterId)}&customerId=${encodeURIComponent(customerId)}`
    + `&from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`
    + `&page=${page}&size=${size}`;
  return requestPlatformApi<UsageEventView[]>(
    apiBase,
    `/admin-api/v1/usage/events${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function getUsageAggregate(
  apiBase: string,
  meterId: string,
  customerId: string,
  from: string,
  to: string,
  accessToken?: string,
): Promise<UsageAggregateView> {
  const query = `?meterId=${encodeURIComponent(meterId)}&customerId=${encodeURIComponent(customerId)}`
    + `&from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`;
  return requestPlatformApi<UsageAggregateView>(
    apiBase,
    `/admin-api/v1/usage/aggregate${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function voidUsageEvent(
  apiBase: string,
  eventId: string,
  reason: string,
  accessToken?: string,
): Promise<UsageEventView> {
  return requestPlatformApi<UsageEventView>(
    apiBase,
    `/admin-api/v1/usage/events/${encodeURIComponent(eventId)}/void`,
    {
      method: "POST",
      body: JSON.stringify({ reason }),
      headers: authHeaders(accessToken),
    },
  );
}

export async function getFeatures(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
): Promise<FeatureView[]> {
  return requestPlatformApi<FeatureView[]>(
    apiBase,
    `/admin-api/v1/entitlements/features?tenantId=${encodeURIComponent(tenantId)}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createFeature(
  apiBase: string,
  tenantId: string,
  request: { code: string; name: string; type: string },
  accessToken?: string,
): Promise<FeatureView> {
  return requestPlatformApi<FeatureView>(
    apiBase,
    `/admin-api/v1/entitlements/features?tenantId=${encodeURIComponent(tenantId)}`,
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function getPlanFeatures(
  apiBase: string,
  tenantId: string,
  planId: string,
  accessToken?: string,
): Promise<PlanFeatureView[]> {
  return requestPlatformApi<PlanFeatureView[]>(
    apiBase,
    `/admin-api/v1/entitlements/plans/${encodeURIComponent(planId)}/features`
      + `?tenantId=${encodeURIComponent(tenantId)}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function getEntitlements(
  apiBase: string,
  tenantId: string,
  customerId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<EntitlementView[]> {
  const query = `?tenantId=${encodeURIComponent(tenantId)}`
    + `&customerId=${encodeURIComponent(customerId)}&page=${page}&size=${size}`;
  return requestPlatformApi<EntitlementView[]>(
    apiBase,
    `/admin-api/v1/entitlements/entitlements${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function grantEntitlement(
  apiBase: string,
  request: {
    tenantId: string;
    customerId: string;
    featureCode: string;
    limitValue: number | null;
    periodStart: string;
    periodEnd: string;
  },
  accessToken?: string,
): Promise<EntitlementView> {
  return requestPlatformApi<EntitlementView>(
    apiBase,
    `/admin-api/v1/entitlements/entitlements/grant?tenantId=${encodeURIComponent(request.tenantId)}`,
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function checkEntitlement(
  apiBase: string,
  tenantId: string,
  customerId: string,
  featureCode: string,
  accessToken?: string,
): Promise<EntitlementCheckView> {
  return requestPlatformApi<EntitlementCheckView>(
    apiBase,
    `/admin-api/v1/entitlements/entitlements/check?tenantId=${encodeURIComponent(tenantId)}`,
    {
      method: "POST",
      body: JSON.stringify({ customerId, featureCode }),
      headers: authHeaders(accessToken),
    },
  );
}

export async function consumeEntitlement(
  apiBase: string,
  tenantId: string,
  customerId: string,
  featureCode: string,
  amount: number,
  accessToken?: string,
): Promise<EntitlementCheckView> {
  return requestPlatformApi<EntitlementCheckView>(
    apiBase,
    `/admin-api/v1/entitlements/entitlements/consume?tenantId=${encodeURIComponent(tenantId)}`,
    {
      method: "POST",
      body: JSON.stringify({ customerId, featureCode, amount }),
      headers: authHeaders(accessToken),
    },
  );
}

export async function getWebhookEndpoints(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
): Promise<WebhookEndpointView[]> {
  const query = `?tenantId=${encodeURIComponent(tenantId)}`;
  return requestPlatformApi<WebhookEndpointView[]>(
    apiBase,
    `/admin-api/v1/webhooks/endpoints${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createWebhookEndpoint(
  apiBase: string,
  request: { tenantId: string; url: string; secret: string; events: string[] },
  accessToken?: string,
): Promise<WebhookEndpointView> {
  return requestPlatformApi<WebhookEndpointView>(
    apiBase,
    "/admin-api/v1/webhooks/endpoints",
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function disableWebhookEndpoint(
  apiBase: string,
  endpointId: string,
  accessToken?: string,
): Promise<WebhookEndpointView> {
  return requestPlatformApi<WebhookEndpointView>(
    apiBase,
    `/admin-api/v1/webhooks/endpoints/${encodeURIComponent(endpointId)}/disable`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function rotateWebhookSecret(
  apiBase: string,
  endpointId: string,
  accessToken?: string,
): Promise<RotatedSecretView> {
  return requestPlatformApi<RotatedSecretView>(
    apiBase,
    `/admin-api/v1/webhooks/endpoints/${encodeURIComponent(endpointId)}/rotate-secret`,
    { method: "POST", body: JSON.stringify({}), headers: authHeaders(accessToken) },
  );
}

export async function getWebhookDeliveries(
  apiBase: string,
  endpointId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<WebhookDeliveryView[]> {
  const query = `?endpointId=${encodeURIComponent(endpointId)}&page=${page}&size=${size}`;
  return requestPlatformApi<WebhookDeliveryView[]>(
    apiBase,
    `/admin-api/v1/webhooks/deliveries${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function retryWebhookDelivery(
  apiBase: string,
  deliveryId: string,
  accessToken?: string,
): Promise<WebhookDeliveryView> {
  return requestPlatformApi<WebhookDeliveryView>(
    apiBase,
    `/admin-api/v1/webhooks/deliveries/${encodeURIComponent(deliveryId)}/retry`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}

export async function getNotificationTemplates(
  apiBase: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<NotificationTemplateView[]> {
  const query = `?page=${page}&size=${size}`;
  return requestPlatformApi<NotificationTemplateView[]>(
    apiBase,
    `/admin-api/v1/notifications/templates${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createNotificationTemplate(
  apiBase: string,
  request: { code: string; channel: string; subject: string; body: string },
  accessToken?: string,
): Promise<NotificationTemplateView> {
  return requestPlatformApi<NotificationTemplateView>(
    apiBase,
    "/admin-api/v1/notifications/templates",
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function getNotificationMessages(
  apiBase: string,
  tenantId: string,
  accessToken?: string,
  page = 0,
  size = 20,
): Promise<NotificationMessageView[]> {
  const query = `?tenantId=${encodeURIComponent(tenantId)}&page=${page}&size=${size}`;
  return requestPlatformApi<NotificationMessageView[]>(
    apiBase,
    `/admin-api/v1/notifications/messages${query}`,
    { headers: authHeaders(accessToken) },
  );
}

export async function createNotificationMessage(
  apiBase: string,
  request: {
    tenantId: string;
    recipient: string;
    templateCode: string;
    payload?: string;
  },
  accessToken?: string,
): Promise<NotificationMessageView> {
  return requestPlatformApi<NotificationMessageView>(
    apiBase,
    "/admin-api/v1/notifications/messages",
    { method: "POST", body: JSON.stringify(request), headers: authHeaders(accessToken) },
  );
}

export async function sendNotificationMessage(
  apiBase: string,
  messageId: string,
  accessToken?: string,
): Promise<NotificationMessageView> {
  return requestPlatformApi<NotificationMessageView>(
    apiBase,
    `/admin-api/v1/notifications/messages/${encodeURIComponent(messageId)}/send`,
    { method: "POST", headers: authHeaders(accessToken) },
  );
}
