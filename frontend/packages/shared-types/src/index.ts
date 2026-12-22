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
 * 单个队列的深度信息。
 */
export interface QueueDepthItem {
  queue: string;
  messages: number;
  consumers: number;
  deadLetter: boolean;
}

/**
 * 队列深度聚合响应；管理接口不可用时 available 为 false 且列表为空。
 */
export interface QueueDepthResponse {
  queues: QueueDepthItem[];
  checkedAt: string;
  available: boolean;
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
 * 登录请求。
 */
export interface LoginRequest {
  email: string;
  password: string;
}

/**
 * 登录成功后的令牌与用户信息。
 */
export interface LoginResponse {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  refreshExpiresIn: number;
  userId: string;
  displayName: string;
  roles: string[];
}

/**
 * 刷新令牌请求。
 */
export interface RefreshTokenRequest {
  refreshToken: string;
}

/**
 * 租户视图。
 */
export interface UserView {
  id: string;
  email: string;
  displayName: string;
  status: string;
  roles: string[];
  createdAt: string;
}

export interface RoleView {
  id: string;
  code: string;
  name: string;
}

export interface PermissionView {
  id: string;
  code: string;
  name: string;
}

export interface LoginRecordView {
  id: string;
  email: string;
  success: boolean;
  failureReason: string | null;
  ipAddress: string | null;
  userAgent: string | null;
  createdAt: string;
}

export interface TenantView {
  id: string;
  name: string;
  slug: string;
  status: string;
  createdAt: string;
  updatedAt: string;
}

/**
 * 开发者应用视图，只包含安全字段。
 */
export interface MemberView {
  id: string;
  tenantId: string;
  userId: string;
  role: string;
  status: string;
  createdAt: string;
}

export interface ApplicationView {
  id: string;
  tenantId: string;
  name: string;
  clientId: string;
  apiKeyPrefix: string | null;
  apiKey: string | null;
  apiSecret: string | null;
  status: string;
  createdAt: string;
}

export interface ApplicationAuditView {
  id: string;
  applicationId: string;
  action: string;
  actor: string | null;
  detail: string | null;
  createdAt: string;
}

/**
 * 产品视图。
 */
export interface ProductView {
  id: string;
  tenantId: string;
  code: string;
  name: string;
  description: string | null;
  status: string;
  createdAt: string;
  updatedAt: string;
}

/**
 * 套餐视图。
 */
export interface PlanView {
  id: string;
  tenantId: string;
  productId: string;
  code: string;
  name: string;
  billingInterval: string;
  intervalCount: number;
  status: string;
  createdAt: string;
  updatedAt: string;
}

/**
 * 价格视图，unitAmount 单位为分。
 */
export interface PriceView {
  id: string;
  tenantId: string;
  planId: string;
  currency: string;
  unitAmount: number;
  type: string;
  status: string;
  createdAt: string;
}

export interface PlanDetailView {
  plan: PlanView;
  prices: PriceView[];
}

export interface ProductDetailView {
  product: ProductView;
  plans: PlanDetailView[];
}

export interface CustomerView {
  id: string;
  tenantId: string;
  email: string;
  name: string;
  externalRef: string | null;
  status: string;
  createdAt: string;
  updatedAt: string;
}

export interface CheckoutSessionView {
  id: string;
  tenantId: string;
  customerId: string;
  planId: string;
  priceId: string;
  status: string;
  successUrl: string | null;
  cancelUrl: string | null;
  expiresAt: string;
  createdAt: string;
  completedAt: string | null;
  paymentReference: string | null;
}

/**
 * 公开结账会话视图。不包含租户、客户、套餐或价格等内部标识。
 */
export interface CheckoutPublicSessionView {
  sessionId: string;
  status: string;
  expiresAt: string;
  customerEmail: string;
  productName: string;
  planName: string;
  amount: number;
  currency: string;
  billingInterval: string;
  intervalCount: number;
  successUrl: string | null;
  cancelUrl: string | null;
  subscriptionId: string | null;
  completedAt: string | null;
}

/**
 * 公开结账支付结果。
 */
export interface CheckoutPayResponse {
  subscriptionId: string | null;
  status: string;
  successUrl: string | null;
  provider: string;
  clientPayload: string | null;
}

export interface SubscriptionView {
  id: string;
  tenantId: string;
  customerId: string;
  planId: string;
  priceId: string;
  status: string;
  currentPeriodStart: string;
  currentPeriodEnd: string;
  cancelAtPeriodEnd: boolean;
  createdAt: string;
  updatedAt: string;
  canceledAt: string | null;
  pausedAt?: string | null;
}

export interface PaymentIntentView {
  id: string;
  tenantId: string;
  customerId: string;
  subscriptionId: string | null;
  amount: number;
  currency: string;
  status: string;
  provider: string;
  providerReference: string | null;
  clientPayload: string | null;
  description: string | null;
  createdAt: string;
  updatedAt: string;
  refundedAmount: number;
}

export interface RefundView {
  id: string;
  tenantId: string;
  paymentIntentId: string;
  amount: number;
  status: string;
  reason: string | null;
  lastError: string | null;
  createdAt: string;
}

export interface InvoiceLineView {
  id: string;
  description: string;
  quantity: number;
  unitAmount: number;
  amount: number;
  createdAt: string;
}

export interface InvoiceView {
  id: string;
  tenantId: string;
  customerId: string;
  subscriptionId: string | null;
  number: string;
  status: string;
  currency: string;
  subtotal: number;
  total: number;
  amountPaid: number;
  periodStart: string;
  periodEnd: string;
  dueAt: string;
  createdAt: string;
  updatedAt: string;
  lines: InvoiceLineView[];
}

/**
 * 账单日趋势点，day 为 YYYY-MM-DD，金额单位为最小货币单位。
 */
export interface InvoiceTrendPoint {
  day: string;
  currency: string;
  invoiceCount: number;
  invoicedTotal: number;
  paidTotal: number;
}

/**
 * 支付日趋势点，成功金额只统计 SUCCEEDED 状态。
 */
export interface PaymentTrendPoint {
  day: string;
  currency: string;
  intentCount: number;
  succeededCount: number;
  succeededTotal: number;
}

export interface MeterView {
  id: string;
  tenantId: string;
  code: string;
  name: string;
  unit: string;
  status: string;
  createdAt: string;
}

export interface UsageEventView {
  id: string;
  meterId: string;
  customerId: string;
  quantity: number;
  occurredAt: string;
  idempotencyKey: string;
  properties: string | null;
  createdAt: string;
  voidedAt: string | null;
  voidReason: string | null;
}

export interface UsageAggregateView {
  total: number;
  eventCount: number;
}

export interface FeatureView {
  id: string;
  tenantId: string;
  code: string;
  name: string;
  type: string;
  createdAt: string;
}

export interface PlanFeatureView {
  id: string;
  tenantId: string;
  planId: string;
  featureCode: string;
  limitValue: number | null;
  createdAt: string;
}

export interface EntitlementView {
  id: string;
  tenantId: string;
  customerId: string;
  featureCode: string;
  limitValue: number | null;
  usedValue: number;
  periodStart: string;
  periodEnd: string;
  status: string;
  createdAt: string;
  updatedAt: string;
}

export interface EntitlementCheckView {
  allowed: boolean;
  limit: number | null;
  used: number;
  remaining: number | null;
  periodEnd: string | null;
}

export interface WebhookEndpointView {
  id: string;
  tenantId: string;
  url: string;
  secret: string;
  events: string[];
  status: string;
  createdAt: string;
}

export interface RotatedSecretView {
  endpointId: string;
  secret: string;
}

export interface WebhookDeliveryView {
  id: string;
  endpointId: string;
  eventId: string;
  eventType: string;
  status: string;
  attempts: number;
  nextAttemptAt: string | null;
  lastError: string | null;
  createdAt: string;
}

export interface NotificationTemplateView {
  id: string;
  code: string;
  channel: string;
  subject: string;
  body: string;
  createdAt: string;
}

export interface NotificationMessageView {
  id: string;
  tenantId: string;
  recipient: string;
  templateCode: string;
  payload: string | null;
  status: string;
  lastError: string | null;
  createdAt: string;
  sentAt: string | null;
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
