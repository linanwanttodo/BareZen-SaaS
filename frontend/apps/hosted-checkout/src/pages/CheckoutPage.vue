<script setup lang="ts">
/**
 * 托管结账页。
 *
 * 真实流程：加载公开结账会话，展示商品、套餐、金额、周期与到期时间；
 * 确认支付后完成支付意图与订阅，返回成功跳转地址。
 * 不收集卡号，不展示租户、客户、套餐或价格等内部标识。
 */
import { computed, onMounted, onUnmounted, ref } from "vue";
import { useRoute } from "vue-router";
import { getCheckoutSession, getPlatformEnvironment, payCheckoutSession } from "@barezen/api-client";
import type {
  CheckoutPayResponse,
  CheckoutPublicSessionView,
} from "@barezen/shared-types";
import { PlatformApiError } from "@barezen/shared-utils";
import { StateBlock } from "@barezen/ui";

type PageState = "loading" | "ready" | "completed" | "invalid" | "expired" | "error";

const route = useRoute();
const apiBase = import.meta.env.VITE_API_BASE ?? "";

const pageState = ref<PageState>("loading");
const session = ref<CheckoutPublicSessionView | null>(null);
const completion = ref<CheckoutPayResponse | null>(null);
const loadError = ref("");
const payError = ref("");
const paying = ref(false);
const provider = ref("");
const isDev = ref(false);
const pendingPayload = ref("");
const awaitingConfirmation = ref(false);
const POLL_INTERVAL_MS = 3000;
const POLL_MAX_ATTEMPTS = 100;
let pollTimer: ReturnType<typeof setInterval> | undefined;
let pollAttempts = 0;

const sessionId = computed(() => {
  const raw = route.params.sessionId;
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (!value) {
    return null;
  }
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value)
    ? value
    : null;
});

const amountText = computed(() =>
  session.value ? formatAmount(session.value.amount, session.value.currency) : "",
);
const intervalText = computed(() =>
  session.value
    ? formatInterval(session.value.billingInterval, session.value.intervalCount)
    : "",
);
const expiresText = computed(() =>
  session.value ? formatDateTime(session.value.expiresAt) : "",
);
const successUrl = computed(
  () => completion.value?.successUrl ?? session.value?.successUrl ?? null,
);

async function loadSession() {
  if (!sessionId.value) {
    pageState.value = "invalid";
    return;
  }
  pageState.value = "loading";
  loadError.value = "";
  try {
    const data = await getCheckoutSession(apiBase, sessionId.value);
    session.value = data;
    if (data.status === "COMPLETED") {
      completion.value = {
        subscriptionId: data.subscriptionId ?? "",
        status: "ACTIVE",
        successUrl: data.successUrl,
        provider: "manual",
        clientPayload: null,
      };
      pageState.value = "completed";
      return;
    }
    pageState.value = data.status === "OPEN" ? "ready" : "expired";
  } catch (error) {
    applyLoadError(error);
  }
}

function applyLoadError(error: unknown) {
  if (error instanceof PlatformApiError) {
    if (error.code === "COMMON_NOT_FOUND") {
      pageState.value = "invalid";
      return;
    }
    if (error.code === "COMMON_CONFLICT") {
      loadError.value = error.message;
      pageState.value = "expired";
      return;
    }
    loadError.value = error.code === "COMMON_SERVICE_UNAVAILABLE"
      ? "结账依赖服务暂时不可用，请稍后重试。"
      : error.message;
    pageState.value = "error";
    return;
  }
  loadError.value = "结账会话加载失败，请稍后重试。";
  pageState.value = "error";
}

async function pay(fromReturn = false) {
  if (!sessionId.value || !session.value || paying.value) {
    return;
  }
  if (!provider.value) {
    payError.value = "请选择支付渠道";
    return;
  }
  paying.value = true;
  payError.value = "";
  try {
    const returnUrl = `${window.location.origin}/checkout/${sessionId.value}`;
    const result = await payCheckoutSession(
      apiBase,
      sessionId.value,
      undefined,
      provider.value,
      returnUrl,
    );
    completion.value = result;
    if (result.status === "PENDING") {
      pendingPayload.value = result.clientPayload ?? "";
      if (fromReturn || awaitingConfirmation.value) {
        awaitingConfirmation.value = true;
        if (!pollTimer) {
          startPolling();
        }
        return;
      }
      if (provider.value === "wechat") {
        awaitingConfirmation.value = true;
        if (!pollTimer) {
          startPolling();
        }
        return;
      }
      if (result.clientPayload) {
        window.location.assign(result.clientPayload);
        return;
      }
      payError.value = "支付渠道未返回跳转地址，请稍后重试";
      return;
    }
    stopPolling();
    pageState.value = "completed";
  } catch (error) {
    if (error instanceof PlatformApiError && error.code === "COMMON_CONFLICT") {
      stopPolling();
      loadError.value = error.message;
      pageState.value = "expired";
      return;
    }
    payError.value = payErrorMessage(error);
    // 瞬时失败保留轮询：等待确认阶段由下一次定时重试，避免永久卡在禁用状态
  } finally {
    paying.value = false;
  }
}

function startPolling(): void {
  stopPolling();
  pollAttempts = 0;
  pollTimer = setInterval(() => {
    pollAttempts += 1;
    if (pollAttempts >= POLL_MAX_ATTEMPTS) {
      stopPolling();
      awaitingConfirmation.value = false;
      payError.value = "确认支付超时，请稍后回到本页面重试。";
      return;
    }
    void pay();
  }, POLL_INTERVAL_MS);
}

function stopPolling(): void {
  if (pollTimer) {
    clearInterval(pollTimer);
    pollTimer = undefined;
  }
}

function payErrorMessage(error: unknown): string {
  if (error instanceof PlatformApiError) {
    if (error.code === "COMMON_SERVICE_UNAVAILABLE") {
      return "支付依赖服务暂时不可用，请稍后重试。";
    }
    return error.message;
  }
  return "支付未完成，请重试。";
}

const ZERO_DECIMAL_CURRENCIES = new Set(["JPY", "KRW", "VND", "CLP", "ISK"]);
const THREE_DECIMAL_CURRENCIES = new Set(["BHD", "KWD", "JOD", "TND"]);

function minorUnitDivisor(currency: string): number {
  if (ZERO_DECIMAL_CURRENCIES.has(currency)) {
    return 1;
  }
  if (THREE_DECIMAL_CURRENCIES.has(currency)) {
    return 1000;
  }
  return 100;
}

function formatAmount(amount: number, currency: string): string {
  const value = amount / minorUnitDivisor(currency);
  try {
    return new Intl.NumberFormat("zh-CN", { style: "currency", currency }).format(value);
  } catch {
    return `${value.toFixed(ZERO_DECIMAL_CURRENCIES.has(currency) ? 0 : 2)} ${currency}`;
  }
}

function formatInterval(interval: string, count: number): string {
  if (interval === "MONTH") {
    return `每 ${count} 个月`;
  }
  if (interval === "YEAR") {
    return `每 ${count} 年`;
  }
  return `${interval} 周期 ${count}`;
}

function formatDateTime(value: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return new Intl.DateTimeFormat("zh-CN", {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(date);
}

onMounted(async () => {
  try {
    const environment = await getPlatformEnvironment(apiBase);
    isDev.value = environment.environment === "dev";
  } catch {
    isDev.value = false;
  }
  const returnedProvider = route.query.provider;
  if (typeof returnedProvider === "string"
      && ["manual", "alipay", "wechat", "stripe"].includes(returnedProvider)) {
    provider.value = returnedProvider;
  }
  if (!provider.value && isDev.value) {
    provider.value = "manual";
  }
  await loadSession();
  if (route.query.paid === "1" && pageState.value === "ready" && !paying.value) {
    await pay(true);
  }
});

onUnmounted(stopPolling);
</script>

<template>
  <div class="checkout">
    <StateBlock
      v-if="pageState === 'loading'"
      kind="loading"
      title="正在加载结账会话"
    />

    <div v-else-if="pageState === 'invalid'" class="checkout__card">
      <p class="checkout__brand">BareZen 安全结账</p>
      <StateBlock
        kind="empty"
        title="Session 无效或已过期"
        message="请从商户页面重新发起购买，不要手动输入链接。"
      />
    </div>

    <div v-else-if="pageState === 'expired'" class="checkout__card">
      <p class="checkout__brand">BareZen 安全结账</p>
      <StateBlock
        kind="empty"
        title="结账会话已过期"
        :message="loadError || '请返回商户页面重新发起购买。'"
      />
    </div>

    <StateBlock
      v-else-if="pageState === 'error'"
      kind="error"
      title="结账会话加载失败"
      :message="loadError"
      @retry="loadSession"
    />

    <div v-else-if="pageState === 'completed'" class="checkout__card">
      <p class="checkout__brand">BareZen 安全结账</p>
      <div class="checkout__success" role="status">
        <p class="checkout__success-title">支付成功</p>
        <p class="checkout__success-text">
          {{ session ? `${session.productName}，${session.planName} 已生效。` : "订阅已生效。" }}
        </p>
      </div>
      <a v-if="successUrl" class="checkout__button checkout__button--link" :href="successUrl">
        返回商户页面
      </a>
      <p v-else class="checkout__hint">订阅已完成，可以关闭此页面。</p>
    </div>

    <div v-else-if="session" class="checkout__card">
      <p class="checkout__brand">BareZen 安全结账</p>
      <h1 class="checkout__product">{{ session.productName }}</h1>
      <p class="checkout__plan">{{ session.planName }}</p>
      <p class="checkout__amount">{{ amountText }}</p>

      <dl class="checkout__details">
        <div class="checkout__detail">
          <dt>计费周期</dt>
          <dd>{{ intervalText }}</dd>
        </div>
        <div class="checkout__detail">
          <dt>买家邮箱</dt>
          <dd>{{ session.customerEmail }}</dd>
        </div>
        <div class="checkout__detail">
          <dt>支付截止</dt>
          <dd>{{ expiresText }}</dd>
        </div>
      </dl>

      <label class="checkout__channel">
        <span>支付渠道</span>
        <select v-model="provider" :disabled="awaitingConfirmation || paying">
          <option value="" disabled>请选择支付渠道</option>
          <option v-if="isDev" value="manual">本地测试渠道</option>
          <option value="alipay">支付宝</option>
          <option value="wechat">微信支付</option>
          <option value="stripe">Stripe</option>
        </select>
      </label>

      <p v-if="pendingPayload" class="checkout__hint">
        微信支付二维码内容：<span class="checkout__payload">{{ pendingPayload }}</span>
      </p>
      <p v-if="awaitingConfirmation" class="checkout__hint" role="status">
        支付结果确认中，请稍候，不要关闭页面。
      </p>
      <p v-if="payError" class="checkout__error" role="alert">{{ payError }}</p>

      <button
        type="button"
        class="checkout__button"
        :disabled="paying || awaitingConfirmation"
        @click="pay()"
      >
        {{ paying ? "正在支付..." : awaitingConfirmation ? "等待支付确认" : "确认支付" }}
      </button>
      <p class="checkout__hint">当前页面不收集卡号；支付由商户配置的渠道完成。</p>
    </div>
  </div>
</template>

<style scoped>
.checkout {
  width: 100%;
  max-width: 480px;
  padding: var(--bz-space-5);
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.checkout__card {
  padding: var(--bz-space-6);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.checkout__brand {
  margin: 0 0 var(--bz-space-5);
  font-size: var(--bz-text-lg);
  font-weight: 600;
  text-align: center;
}

.checkout__product {
  margin: 0;
  font-size: var(--bz-text-xl);
  font-weight: 600;
}

.checkout__plan {
  margin: var(--bz-space-1) 0 0;
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

.checkout__amount {
  margin: var(--bz-space-4) 0 var(--bz-space-5);
  font-size: var(--bz-text-2xl);
  font-weight: 600;
}

.checkout__details {
  margin: 0 0 var(--bz-space-5);
  padding: 0;
  border-top: var(--bz-border-width) solid var(--bz-color-border);
}

.checkout__detail {
  display: flex;
  justify-content: space-between;
  gap: var(--bz-space-4);
  padding: var(--bz-space-3) 0;
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
}

.checkout__detail dt {
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

.checkout__detail dd {
  margin: 0;
  font-size: var(--bz-text-sm);
  text-align: right;
  word-break: break-all;
}

.checkout__button {
  width: 100%;
  padding: var(--bz-space-3) var(--bz-space-4);
  border: var(--bz-border-width) solid var(--bz-color-accent);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
  color: #ffffff;
  font-size: var(--bz-text-base);
  font-weight: 600;
  cursor: pointer;
}

.checkout__button:hover:not(:disabled) {
  background: var(--bz-color-accent-strong);
  border-color: var(--bz-color-accent-strong);
}

.checkout__button:disabled {
  opacity: 0.6;
  cursor: default;
}

.checkout__button--link {
  display: block;
  box-sizing: border-box;
  text-align: center;
  text-decoration: none;
}

.checkout__hint {
  margin: var(--bz-space-3) 0 0;
  color: var(--bz-color-text-muted);
  font-size: var(--bz-text-xs);
  text-align: center;
}

.checkout__channel {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  margin-bottom: var(--bz-space-3);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.checkout__channel select {
  height: 36px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-base);
}

.checkout__payload {
  font-family: var(--bz-font-mono);
  word-break: break-all;
}

.checkout__error {
  margin: 0 0 var(--bz-space-4);
  padding: var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-error-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-error-bg);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.checkout__success {
  padding: var(--bz-space-5) 0;
  text-align: center;
}

.checkout__success-title {
  margin: 0 0 var(--bz-space-2);
  font-size: var(--bz-text-xl);
  font-weight: 600;
  color: var(--bz-color-up);
}

.checkout__success-text {
  margin: 0;
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}
</style>