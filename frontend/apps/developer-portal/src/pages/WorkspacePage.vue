<script setup lang="ts">
/**
 * 工作区首页。
 *
 * 展示真实环境配置：环境、API Base 与文档地址。
 * 开发者应用在管理后台的租户页面维护，门户不重复展示租户数据。
 */
import { onMounted, ref } from "vue";
import { getPlatformEnvironment } from "@barezen/api-client";
import type { PlatformEnvironmentResponse } from "@barezen/shared-types";
import { StateBlock } from "@barezen/ui";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "error">("loading");
const environment = ref<PlatformEnvironmentResponse | null>(null);

async function load() {
  state.value = "loading";
  try {
    environment.value = await getPlatformEnvironment(apiBase);
    state.value = "ready";
  } catch {
    state.value = "error";
  }
}

onMounted(load);
</script>

<template>
  <section>
    <h1 class="page-title">工作区</h1>
    <StateBlock v-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="环境配置加载失败" @retry="load" />
    <template v-else>
      <div class="config-list">
        <div class="config-item">
          <span class="config-item__label">当前环境</span>
          <span class="config-item__value">{{ environment?.environment }}</span>
        </div>
        <div class="config-item">
          <span class="config-item__label">API Base</span>
          <span class="config-item__value config-item__value--mono">{{ environment?.apiBase }}</span>
        </div>
        <div class="config-item">
          <span class="config-item__label">文档地址</span>
          <span class="config-item__value config-item__value--mono">{{ environment?.docsUrl }}</span>
        </div>
      </div>
      <p class="page-note">开发者应用由管理后台的租户页面创建与查看；门户提供环境入口与文档导航。</p>
    </template>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-5);
  font-size: var(--bz-text-2xl);
  font-weight: 600;
}

.config-list {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-3);
}

.config-item {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  padding: var(--bz-space-4) var(--bz-space-5);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.config-item__label {
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-muted);
}

.config-item__value {
  font-size: var(--bz-text-lg);
  font-weight: 500;
}

.config-item__value--mono {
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
