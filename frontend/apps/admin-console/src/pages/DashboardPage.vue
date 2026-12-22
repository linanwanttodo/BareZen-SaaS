<script setup lang="ts">
/**
 * 仪表盘。
 *
 * 展示真实的平台环境、服务汇总与按租户的业务指标、趋势。
 * 切换指标租户时保留旧数据直至新数据返回，只做局部加载态，
 * 不整块替换内容，避免布局塌陷与屏闪；旧响应不会覆盖新选择。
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
const statsLoading = ref(false);
const statsError = ref("");
const invoiceTrend = ref<InvoiceTrendPoint[]>([]);
const paymentTrend = ref<PaymentTrendPoint[]>([]);
const trendLoading = ref(false);
const trendError = ref("");

let statsSeq = 0;
let trendSeq = 0;

async function load(): Promise<void> {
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
  await loadTenants();
  await Promise.all([loadStats(), loadTrends()]);
}

async function loadTenants(): Promise<void> {
  if (tenants.value.length > 0) {
    return;
  }
  try {
    tenants.value = await getTenants(apiBase, readSession()?.accessToken);
  } catch {
    tenants.value = [];
  }
  statsTenantId.value = tenants.value[0]?.id ?? "";
}

async function loadStats(): Promise<void> {
  if (!statsTenantId.value) {
    stats.value = null;
    return;
  }
  const seq = ++statsSeq;
  statsLoading.value = true;
  statsError.value = "";
  try {
    const result = await getPlatformStats(
      apiBase, statsTenantId.value, readSession()?.accessToken);
    if (seq !== statsSeq) {
      return;
    }
    stats.value = result;
  } catch (error) {
    if (seq !== statsSeq) {
      return;
    }
    statsError.value = toApiFailureState(error).message;
  } finally {
    if (seq === statsSeq) {
      statsLoading.value = false;
    }
  }
}

async function loadTrends(): Promise<void> {
  if (!statsTenantId.value) {
    trendLoading.value = false;
    return;
  }
  const seq = ++trendSeq;
  trendLoading.value = true;
  trendError.value = "";
  const token = readSession()?.accessToken;
  try {
    const [invoices, payments] = await Promise.all([
      getInvoiceTrend(apiBase, statsTenantId.value, token),
      getPaymentTrend(apiBase, statsTenantId.value, token),
    ]);
    if (seq !== trendSeq) {
      return;
    }
    invoiceTrend.value = invoices;
    paymentTrend.value = payments;
  } catch (error) {
    if (seq !== trendSeq) {
      return;
    }
    trendError.value = toApiFailureState(error).message;
    invoiceTrend.value = [];
    paymentTrend.value = [];
  } finally {
    if (seq === trendSeq) {
      trendLoading.value = false;
    }
  }
}

function switchTenant(): void {
  void loadStats();
  void loadTrends();
}

function refreshAll(): void {
  void load();
}

function money(value: number | null, currency: string): string {
  return value === null ? "—" : formatMinorAmount(value, currency);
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

const invoiceCharts = computed(() => {
  const grouped = new Map<string, InvoiceTrendPoint[]>();
  for (const point of invoiceTrend.value) {
    const points = grouped.get(point.currency) ?? [];
    points.push(point);
    grouped.set(point.currency, points);
  }
  return [...grouped.entries()]
    .sort(([left], [right]) => left.localeCompare(right))
    .map(([currency, points]) => {
      const series = [
        {
          label: "开票金额",
          values: points.map((point) => point.invoicedTotal),
          tone: "muted" as const,
        },
        {
          label: "已收金额",
          values: points.map((point) => point.paidTotal),
          tone: "ink" as const,
        },
      ];
      const peak = Math.max(0, ...series.flatMap((item) => item.values));
      return {
        currency,
        days: points.map((point) => point.day),
        series,
        empty: peak === 0,
        format: (value: number) => money(value, currency),
      };
    });
});

const paymentCharts = computed(() => {
  const grouped = new Map<string, PaymentTrendPoint[]>();
  for (const point of paymentTrend.value) {
    const points = grouped.get(point.currency) ?? [];
    points.push(point);
    grouped.set(point.currency, points);
  }
  return [...grouped.entries()]
    .sort(([left], [right]) => left.localeCompare(right))
    .map(([currency, points]) => {
      const values = points.map((point) => point.succeededTotal);
      const peak = Math.max(0, ...values);
      return {
        currency,
        days: points.map((point) => point.day),
        values,
        empty: peak === 0,
        summary: {
          intents: points.reduce((sum, point) => sum + point.intentCount, 0),
          succeeded: points.reduce((sum, point) => sum + point.succeededCount, 0),
        },
        format: (value: number) => money(value, currency),
      };
    });
});

const hasTrend = computed(() => invoiceCharts.value.length > 0 || paymentCharts.value.length > 0);

const paidSummary = computed(() => {
  const paidByCurrency = stats.value?.paidByCurrency;
  if (!paidByCurrency) {
    return "—";
  }
  const entries = Object.entries(paidByCurrency).sort(([left], [right]) =>
    left.localeCompare(right));
  if (entries.length === 0) {
    return "—";
  }
  return entries.map(([currency, amount]) => formatMinorAmount(amount, currency)).join(" / ");
});

const metricCards = computed(() => [
  { label: "租户总数", value: count(stats.value?.tenants ?? null) },
  { label: "启用租户", value: count(stats.value?.activeTenants ?? null) },
  { label: "客户数", value: count(stats.value?.customers ?? null) },
  { label: "活跃订阅", value: count(stats.value?.activeSubscriptions ?? null) },
  { label: "账单数", value: count(stats.value?.invoices ?? null) },
  { label: "已收金额", value: paidSummary.value },
  {
    label: "支付成功数",
    value: `${count(stats.value?.succeededPayments ?? null)} / ${count(stats.value?.payments ?? null)}`,
  },
]);

onMounted(load);
</script>

<template>
  <section>
    <header class="page-header">
      <div>
        <h1 class="page-title">总览</h1>
        <p class="page-note">平台全局状态与业务指标，数据来自真实接口。</p>
      </div>
      <button class="refresh-button" type="button" :disabled="state === 'loading'" @click="refreshAll">
        刷新
      </button>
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

      <div class="section-head">
        <h2 class="section-title">业务指标</h2>
        <label v-if="tenants.length > 1" class="tenant-picker">
          <span>指标租户</span>
          <select v-model="statsTenantId" @change="switchTenant">
            <option v-for="tenant in tenants" :key="tenant.id" :value="tenant.id">
              {{ tenant.name }}
            </option>
          </select>
        </label>
      </div>
      <p v-if="statsError" class="inline-error" role="alert">{{ statsError }}</p>
      <div class="summary-grid" :aria-busy="statsLoading" :data-loading="statsLoading">
        <div v-for="card in metricCards" :key="card.label" class="summary-card">
          <span class="summary-card__label">{{ card.label }}</span>
          <span class="summary-card__value">{{ card.value }}</span>
        </div>
      </div>
      <p class="page-note">客户、订阅、账单与支付指标来自当前选中租户。</p>

      <div class="section-head">
        <h2 class="section-title">近 14 天趋势</h2>
        <span v-if="trendLoading" class="section-loading">更新中</span>
      </div>
      <p v-if="trendError" class="inline-error" role="alert">{{ trendError }}</p>
      <div v-if="hasTrend" class="trend-grid" :aria-busy="trendLoading" :data-loading="trendLoading">
        <article v-for="chart in invoiceCharts" :key="'invoice-' + chart.currency" class="trend-card">
          <header class="trend-card__head">
            <span class="trend-card__title">开票与收款（{{ chart.currency }}）</span>
            <span class="trend-card__legend">
              <span class="trend-card__swatch trend-card__swatch--muted"></span>开票
              <span class="trend-card__swatch trend-card__swatch--ink"></span>已收
            </span>
          </header>
          <TrendBars :days="chart.days" :series="chart.series" :format="chart.format" />
          <p v-if="chart.empty" class="trend-card__empty">近 14 天没有开票或收款记录。</p>
        </article>
        <article v-for="chart in paymentCharts" :key="'payment-' + chart.currency" class="trend-card">
          <header class="trend-card__head">
            <span class="trend-card__title">支付成功金额（{{ chart.currency }}）</span>
            <span class="trend-card__meta">
              成功 {{ chart.summary.succeeded }} / {{ chart.summary.intents }} 笔
            </span>
          </header>
          <TrendLine
            :days="chart.days"
            label="支付成功金额"
            :values="chart.values"
            :format="chart.format"
          />
          <p v-if="chart.empty" class="trend-card__empty">近 14 天没有成功支付。</p>
        </article>
      </div>
      <p v-else-if="trendLoading" class="page-note">趋势加载中…</p>
      <p v-else class="page-note">趋势数据暂不可用。</p>
    </template>
  </section>
</template>

<style scoped>
.refresh-button {
  white-space: nowrap;

  height: 32px;
  padding: 0 var(--bz-space-4);
  border: var(--bz-border-width) solid var(--bz-color-border-strong);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  color: var(--bz-color-text);
  font-size: var(--bz-text-sm);
  cursor: pointer;
}

.refresh-button:hover:not(:disabled) {
  background: var(--bz-color-bg-inset);
}

.refresh-button:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--bz-space-3);
  margin: var(--bz-space-6) 0 var(--bz-space-3);
}

.section-head .section-title {
  margin: 0;
}

.section-loading {
  font-size: var(--bz-text-xs);
  color: var(--bz-color-text-muted);
}

.tenant-picker {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.tenant-picker select {
  height: 32px;
  min-width: 200px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border-strong);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-sm);
}

@media (max-width: 720px) {
  .section-head {
    flex-wrap: wrap;
  }

  .tenant-picker {
    width: 100%;
  }

  .tenant-picker select {
    min-width: 0;
    flex: 1;
  }
}

.inline-error {
  margin: 0 0 var(--bz-space-3);
  padding: var(--bz-space-2) var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-error-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-error-bg);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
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

.summary-grid,
.trend-grid {
  transition: opacity 0.12s ease;
}

.summary-grid[data-loading="true"],
.trend-grid[data-loading="true"] {
  opacity: 0.55;
}

.summary-card__value {
  font-variant-numeric: tabular-nums;
}

.trend-card__empty {
  margin: 0;
  font-size: var(--bz-text-xs);
  color: var(--bz-color-text-muted);
}
</style>
