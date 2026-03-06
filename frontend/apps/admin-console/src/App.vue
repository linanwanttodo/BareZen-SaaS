<script setup lang="ts">
/**
 * 应用外壳：侧边栏、顶栏与内容区。
 *
 * 导航只包含真实存在的两个页面；dev 环境显示认证关闭的明确提示。
 */
import { onMounted, ref } from "vue";
import { getPlatformEnvironment } from "@barezen/api-client";
import type { PlatformEnvironmentResponse } from "@barezen/shared-types";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const environment = ref<PlatformEnvironmentResponse | null>(null);

onMounted(async () => {
  try {
    environment.value = await getPlatformEnvironment(apiBase);
  } catch {
    environment.value = null;
  }
});
</script>

<template>
  <div class="app-shell">
    <aside class="app-shell__sidebar">
      <div class="app-shell__brand">BareZen 管理后台</div>
      <nav class="app-shell__nav" aria-label="主导航">
        <RouterLink to="/dashboard" class="app-shell__nav-item">仪表盘</RouterLink>
        <RouterLink to="/system/services" class="app-shell__nav-item">系统服务</RouterLink>
      </nav>
    </aside>
    <div class="app-shell__main">
      <header class="app-shell__topbar">
        <span>环境：{{ environment ? environment.environment : "未知" }}</span>
        <span v-if="environment && environment.environment === 'dev'" class="app-shell__dev-hint">
          认证已关闭，仅限本地开发
        </span>
      </header>
      <main class="app-shell__content">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-shell {
  display: flex;
  min-height: 100vh;
  background: var(--bz-color-bg-subtle);
}

.app-shell__sidebar {
  width: 220px;
  flex-shrink: 0;
  border-right: var(--bz-border-width) solid var(--bz-color-border);
  background: var(--bz-color-bg);
}

.app-shell__brand {
  padding: var(--bz-space-5);
  font-size: var(--bz-text-lg);
  font-weight: 600;
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
}

.app-shell__nav {
  display: flex;
  flex-direction: column;
  padding: var(--bz-space-3);
  gap: var(--bz-space-1);
}

.app-shell__nav-item {
  padding: var(--bz-space-2) var(--bz-space-3);
  border-radius: var(--bz-radius-sm);
  color: var(--bz-color-text-secondary);
  text-decoration: none;
  font-size: var(--bz-text-base);
}

.app-shell__nav-item:hover {
  background: var(--bz-color-bg-subtle);
  color: var(--bz-color-text);
}

.app-shell__nav-item.router-link-active {
  background: var(--bz-color-bg-subtle);
  color: var(--bz-color-accent);
  font-weight: 500;
}

.app-shell__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.app-shell__topbar {
  display: flex;
  align-items: center;
  gap: var(--bz-space-4);
  padding: var(--bz-space-3) var(--bz-space-5);
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.app-shell__dev-hint {
  padding: 2px var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  color: var(--bz-color-unknown);
}

.app-shell__content {
  padding: var(--bz-space-5);
}

@media (max-width: 720px) {
  .app-shell {
    flex-direction: column;
  }

  .app-shell__sidebar {
    width: 100%;
    border-right: none;
    border-bottom: var(--bz-border-width) solid var(--bz-color-border);
  }

  .app-shell__nav {
    flex-direction: row;
    overflow-x: auto;
  }
}
</style>
