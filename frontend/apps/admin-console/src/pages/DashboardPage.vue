<script setup lang="ts">
/**
 * 仪表盘。
 *
 * 展示真实的平台环境与当前服务汇总，数据来自网关端点。
 * 环境信息与服务状态分开加载：服务状态只对平台管理员开放，
 * 403 时环境卡片仍然可用，并在下方说明缺权限；其余错误保留后端信息。
 */
import { computed, onMounted, ref } from "vue";
import {
  getInvoiceTrend,
  getPaymentTrend,
  getPlatformEnvironment,
  getPlatformStats,
  getServiceStatus,
  getTenants,
  type PlatformStats,
} from "@barezen/api-client";
import type {
  InvoiceTrendPoint,
  PaymentTrendPoint,
  PlatformEnvironmentResponse,
  ServiceStatusResponse,
  TenantView,
} from "@barezen/shared-types";
import { StateBlock } from "@barezen/ui";
import { formatMinorAmount } from "@barezen/shared-utils";
import TrendBars from "@/components/TrendBars.vue";
import TrendLine from "@/components/TrendLine.vue";
import { readSession } from "@/auth";
import { toApiFailureState, type ApiFailureState } from "./apiFailureState";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "error">("loading");
const environment = ref<PlatformEnvironmentResponse | null>(null);
const statuses = ref<ServiceStatusResponse | null>(null);
const failure = ref<ApiFailureState | null>(null);
const tenants = ref<TenantView[]>([]);
const statsTenantId = ref("");
const stats = ref<PlatformStats | null>(null);
const statsState = ref<"idle" | "loading" | "ready">("idle");
const invoiceTrend = ref<InvoiceTrendPoint[]>([]);
const paymentTrend = ref<PaymentTrendPoint[]>([]);
const trendState = ref<"idle" | "loading" | "ready">("idle");

async function load() {
  state.value = "loading";
  try {
    environment.value = await getPlatformEnvironment(apiBase);
  } catch (error) {
    failure.value = toApiFailureState(error);
    state.value = "error";
    return;
  }
  failure.value = null;
  try {
    statuses.value = await getServiceStatus(apiBase, readSession()?.accessToken);
  } catch (error) {
    failure.value = toApiFailureState(error);
  }
  state.value = "ready";
  await loadStats();
  await loadTrends();
}

async function loadStats(): Promise<void> {
  statsState.value = "loading";
  try {
    if (tenants.value.length === 0) {
      tenants.value = await getTenants(apiBase, readSession()?.accessToken);
      statsTenantId.value = tenants.value[0]?.id ?? "";
    }
    if (!statsTenantId.value) {
      stats.value = null;
      statsState.value = "ready";
      return;
    }
    stats.value = await getPlatformStats(
      apiBase, statsTenantId.value, readSession()?.accessToken);
  } finally {
    statsState.value = "ready";
  }
}

async function loadTrends(): Promise<void> {
  if (!statsTenantId.value) {
    trendState.value = "ready";
    return;
  }
  trendState.value = "loading";
  const token = readSession()?.accessToken;
  const [invoices, payments] = await Promise.all([
    getInvoiceTrend(apiBase, statsTenantId.value, token).catch(() => []),
    getPaymentTrend(apiBase, statsTenantId.value, token).catch(() => []),
  ]);
  invoiceTrend.value = invoices;
  paymentTrend.value = payments;
  trendState.value = "ready";
}

function money(value: number | null): string {
  return value === null ? "—" : formatMinorAmount(value, "CNY");
}

function count(value: number | null): string {
  return value === null ? "—" : String(value);
}

const runningCount = computed(() => statuses.value
  ? statuses.value.services.filter((item) => item.status === "UP").length
  : null);

const servicesNote = computed(() => {
  if (failure.value) {
    return failure.value.forbidden
      ? "服务清单不可见：需要平台管理员权限"
      : `服务清单加载失败：${failure.value.message}`;
  }
  return "服务清单与状态见「系统服务」页面。";
});

const trendDays = computed(() => invoiceTrend.value.map((point) => point.day));
const invoiceSeries = computed(() => [
  {
    label: "开票金额",
    values: invoiceTrend.value.map((point) => point.invoicedTotal),
    tone: "muted" as const,
  },
  {
    label: "已收金额",
    values: invoiceTrend.value.map((point) => point.paidTotal),
    tone: "ink" as const,
  },
]);
const paymentDays = computed(() => paymentTrend.value.map((point) => point.day));
const paymentValues = computed(() => paymentTrend.value.map((point) => point.succeededTotal));
const paymentSummary = computed(() => {
  const intents = paymentTrend.value.reduce((sum, point) => sum + point.intentCount, 0);
  const succeeded = paymentTrend.value.reduce((sum, point) => sum + point.succeededCount, 0);
  return { intents, succeeded };
});
const hasTrend = computed(
  () => trendState.value === "ready"
    && (invoiceTrend.value.length > 0 || paymentTrend.value.length > 0),
);
const invoicePeak = computed(() => Math.max(0, ...invoiceSeries.value
  .flatMap((item) => item.values)));
const paymentPeak = computed(() => Math.max(0, ...paymentValues.value));
const invoiceEmpty = computed(() => invoicePeak.value === 0);
const paymentEmpty = computed(() => paymentPeak.value === 0);

async function switchTenant(): Promise<void> {
  await loadStats();
  await loadTrends();
}

onMounted(load);
</script>

<template>
  <section>
    <header class="page-header">
      <div>
        <h1 class="page-title">总览</h1>
        <p class="page-note">平台全局状态与业务指标，数据来自真实接口。</p>
      </div>
    </header>
    <StateBlock v-if="state === 'loading'" kind="loading" />
    <StateBlock
      v-else-if="state === 'error'"
      kind="error"
      :title="failure?.forbidden ? '需要平台管理员权限' : '平台状态加载失败'"
      :message="failure?.message ?? ''"
      @retry="load"
    />
    <template v-else>
      <div class="summary-grid">
        <div class="summary-card">
          <span class="summary-card__label">环境</span>
          <span class="summary-card__value">{{ environment?.environment }}</span>
        </div>
        <div class="summary-card">
          <span class="summary-card__label">API 地址</span>
          <span class="summary-card__value summary-card__value--mono">{{ environment?.apiBase }}</span>
        </div>
        <div class="summary-card">
          <span class="summary-card__label">运行中服务</span>
          <span class="summary-card__value">
            {{ runningCount === null ? "不可用" : `${runningCount} / ${statuses?.services.length ?? 0}` }}
          </span>
        </div>
      </div>
      <p class="page-note">{{ servicesNote }}</p>

      <h2 class="section-title">业务指标</h2>
      <div v-if="tenants.length > 1" class="toolbar dashboard-toolbar">
        <label>
          指标租户
          <select v-model="statsTenantId" @change="switchTenant">
            <option v-for="tenant in tenants" :key="tenant.id" :value="tenant.id">
              {{ tenant.name }}
            </option>
          </select>
        </label>
      </div>
      <div v-if="statsState === 'loading'" class="page-note">指标加载中…</div>
      <template v-else>
        <div class="summary-grid">
          <div class="summary-card">
            <span class="summary-card__label">租户总数</span>
            <span class="summary-card__value">{{ count(stats?.tenants ?? null) }}</span>
          </div>
          <div class="summary-card">
            <span class="summary-card__label">启用租户</span>
            <span class="summary-card__value">{{ count(stats?.activeTenants ?? null) }}</span>
          </div>
          <div class="summary-card">
            <span class="summary-card__label">客户数</span>
            <span class="summary-card__value">{{ count(stats?.customers ?? null) }}</span>
          </div>
          <div class="summary-card">
            <span class="summary-card__label">活跃订阅</span>
            <span class="summary-card__value">{{ count(stats?.activeSubscriptions ?? null) }}</span>
          </div>
          <div class="summary-card">
            <span class="summary-card__label">账单数</span>
            <span class="summary-card__value">{{ count(stats?.invoices ?? null) }}</span>
          </div>
          <div class="summary-card">
            <span class="summary-card__label">已收金额</span>
            <span class="summary-card__value">{{ money(stats?.paidTotal ?? null) }}</span>
          </div>
          <div class="summary-card">
            <span class="summary-card__label">支付成功数</span>
            <span class="summary-card__value">
              {{ count(stats?.succeededPayments ?? null) }} / {{ count(stats?.payments ?? null) }}
            </span>
          </div>
        </div>
        <p class="page-note">客户、订阅、账单与支付指标来自当前选中租户。</p>
      </template>

      <h2 class="section-title">近 14 天趋势</h2>
      <div v-if="trendState === 'loading'" class="page-note">趋势加载中…</div>
      <div v-else-if="hasTrend" class="trend-grid">
        <article v-if="invoiceTrend.length > 0" class="trend-card">
          <header class="trend-card__head">
            <span class="trend-card__title">开票与收款</span>
            <span class="trend-card__legend">
              <span class="trend-card__swatch trend-card__swatch--muted"></span>开票
              <span class="trend-card__swatch trend-card__swatch--ink"></span>已收
            </span>
          </header>
          <TrendBars :days="trendDays" :series="invoiceSeries" :format="money" />
          <p v-if="invoiceEmpty" class="trend-card__empty">近 14 天没有开票或收款记录。</p>
        </article>
        <article v-if="paymentTrend.length > 0" class="trend-card">
          <header class="trend-card__head">
            <span class="trend-card__title">支付成功金额</span>
            <span class="trend-card__meta">
              成功 {{ paymentSummary.succeeded }} / {{ paymentSummary.intents }} 笔
            </span>
          </header>
          <TrendLine
            :days="paymentDays"
            label="支付成功金额"
            :values="paymentValues"
            :format="money"
          />
          <p v-if="paymentEmpty" class="trend-card__empty">近 14 天没有成功支付。</p>
        </article>
      </div>
      <p v-else class="page-note">趋势数据暂不可用。</p>
    </template>
  </section>
</template>

<style scoped>.summary-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: var(--bz-space-4);
}

.summary-card {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-2);
  padding: var(--bz-space-5);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.summary-card__label {
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-muted);
}

.summary-card__value {
  font-size: var(--bz-text-xl);
  font-weight: 600;
}

.summary-card__value--mono {
  font-family: var(--bz-font-mono);
  font-size: var(--bz-text-base);
  word-break: break-all;
}

.trend-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(340px, 1fr));
  gap: var(--bz-space-4);
}

.trend-card {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-3);
  padding: var(--bz-space-4) var(--bz-space-5) var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.trend-card__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--bz-space-3);
}

.trend-card__title {
  font-size: var(--bz-text-sm);
  font-weight: 500;
  color: var(--bz-color-text);
}

.trend-card__meta {
  font-size: var(--bz-text-xs);
  color: var(--bz-color-text-muted);
}

.trend-card__legend {
  display: inline-flex;
  align-items: center;
  gap: var(--bz-space-1);
  font-size: var(--bz-text-xs);
  color: var(--bz-color-text-muted);
}

.trend-card__swatch {
  display: inline-block;
  width: 10px;
  height: 10px;
  margin-left: var(--bz-space-2);
  border-radius: 2px;
}

.trend-card__swatch--muted {
  background: var(--bz-color-bg-chip);
  border: var(--bz-border-width) solid var(--bz-color-border);
}

.trend-card__swatch--ink {
  background: var(--bz-color-ink);
}

.trend-card__empty {
  margin: 0;
  font-size: var(--bz-text-xs);
  color: var(--bz-color-text-muted);
}

.dashboard-toolbar {
  margin-bottom: var(--bz-space-4);
}

</style>
