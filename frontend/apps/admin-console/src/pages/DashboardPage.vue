<script setup lang="ts">
/**
 * 仪表盘。
 *
 * 展示真实的平台环境与当前服务汇总，数据来自网关端点。
 * 请求中显示 Loading，失败显示 Error 并提供重试。
 */
import { onMounted, ref } from "vue";
import { getPlatformEnvironment, getServiceStatus } from "@barezen/api-client";
import type { PlatformEnvironmentResponse, ServiceStatusResponse } from "@barezen/shared-types";
import { StateBlock } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "error">("loading");
const environment = ref<PlatformEnvironmentResponse | null>(null);
const statuses = ref<ServiceStatusResponse | null>(null);

async function load() {
  state.value = "loading";
  try {
    const [env, serviceStatus] = await Promise.all([
      getPlatformEnvironment(apiBase),
      getServiceStatus(apiBase, readSession()?.accessToken),
    ]);
    environment.value = env;
    statuses.value = serviceStatus;
    state.value = "ready";
  } catch {
    state.value = "error";
  }
}

onMounted(load);
</script>

<template>
  <section>
    <h1 class="page-title">仪表盘</h1>
    <StateBlock v-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="平台状态加载失败" @retry="load" />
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
            {{ statuses?.services.filter((item) => item.status === "UP").length ?? 0 }} /
            {{ statuses?.services.length ?? 0 }}
          </span>
        </div>
      </div>
      <p class="page-note">服务清单与状态见「系统服务」页面。</p>
    </template>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-5);
  font-size: var(--bz-text-2xl);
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
