<script setup lang="ts">
/**
 * 文档入口页。
 *
 * 在新标签页打开 Docs 应用；链接地址来自平台环境端点，真实可访问。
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
    <h1 class="page-title">文档</h1>
    <StateBlock v-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="文档地址加载失败" @retry="load" />
    <div v-else class="docs-card">
      <p class="docs-card__text">API 参考、快速开始与教程在文档站维护。</p>
      <a
        :href="environment?.docsUrl"
        target="_blank"
        rel="noopener noreferrer"
        class="docs-card__link"
      >在新标签页打开文档站</a>
    </div>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-5);
  font-size: var(--bz-text-2xl);
  font-weight: 600;
}

.docs-card {
  padding: var(--bz-space-5);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.docs-card__text {
  margin: 0 0 var(--bz-space-4);
  font-size: var(--bz-text-base);
  color: var(--bz-color-text-secondary);
}

.docs-card__link {
  color: var(--bz-color-accent);
  font-size: var(--bz-text-base);
  text-decoration: none;
}

.docs-card__link:hover {
  text-decoration: underline;
}
</style>
