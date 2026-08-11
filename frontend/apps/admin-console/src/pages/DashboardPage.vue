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
  getPlatformEnvironment,
  getPlatformStats,
  getServiceStatus,
  getTenants,
  type PlatformStats,
} from "@barezen/api-client";
import type {
  PlatformEnvironmentResponse,
  ServiceStatusResponse,
  TenantView,
} from "@barezen/shared-types";
import { StateBlock } from "@barezen/ui";
import { formatMinorAmount } from "@barezen/shared-utils";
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

onMounted(load);
</script>

<template>
  <section>
    <h1 class="page-title">仪表盘</h1>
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
    </template>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-1);
  font-size: var(--bz-text-xl);
  font-weight: 600;
}

.section-title {
  margin: var(--bz-space-5) 0 var(--bz-space-3);
  font-size: var(--bz-text-lg);
  font-weight: 600;
}

.summary-grid {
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

.page-note {
  margin-top: var(--bz-space-4);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}
</style>
