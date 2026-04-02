<script setup lang="ts">
/**
 * 应用外壳：侧边栏、顶栏与内容区。
 *
 * 导航包含 11 个真实页面；dev 环境显示认证关闭的明确提示。
 */
import { computed, onMounted, onUnmounted, ref } from "vue";
import { RouterView, useRoute, useRouter } from "vue-router";
import { getPlatformEnvironment, logoutSession, refreshLogin } from "@barezen/api-client";
import type { PlatformEnvironmentResponse } from "@barezen/shared-types";
import { clearSession, readSession, saveSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const environment = ref<PlatformEnvironmentResponse | null>(null);
const route = useRoute();
const router = useRouter();
const session = ref(readSession());
const isLoginPage = computed(() => route.name === "login");
let refreshTimer: ReturnType<typeof setInterval> | undefined;
let refreshing = false;

function logout(): void {
  const current = session.value;
  clearSession();
  session.value = null;
  if (current?.refreshToken) {
    void logoutSession(apiBase, current.refreshToken).catch(() => {
      // 服务不可用时本地会话仍然清除
    });
  }
  void router.replace("/login");
}

async function loadEnvironment(): Promise<void> {
  if (isLoginPage.value) {
    return;
  }
  try {
    environment.value = await getPlatformEnvironment(apiBase);
  } catch {
    environment.value = null;
  }
}

async function refreshIfNeeded(): Promise<void> {
  const current = session.value;
  if (!current || refreshing || current.expiresAt - Date.now() > 120_000) {
    return;
  }
  if (current.refreshExpiresAt <= Date.now()) {
    clearSession();
    session.value = null;
    void router.replace("/login");
    return;
  }
  refreshing = true;
  try {
    const response = await refreshLogin(apiBase, current.refreshToken);
    session.value = saveSession(response);
  } catch {
    clearSession();
    session.value = null;
    void router.replace("/login");
  } finally {
    refreshing = false;
  }
}

router.afterEach(() => {
  session.value = readSession();
  if (!isLoginPage.value && environment.value === null) {
    void loadEnvironment();
  }
});

onMounted(async () => {
  await refreshIfNeeded();
  await loadEnvironment();
  refreshTimer = setInterval(() => {
    void refreshIfNeeded();
  }, 30_000);
});

onUnmounted(() => {
  if (refreshTimer) {
    clearInterval(refreshTimer);
  }
});
</script>

<template>
  <RouterView v-if="isLoginPage" />
  <div v-else class="app-shell">
    <aside class="app-shell__sidebar">
      <div class="app-shell__brand">BareZen 管理后台</div>
      <nav class="app-shell__nav" aria-label="主导航">
        <RouterLink to="/dashboard" class="app-shell__nav-item">仪表盘</RouterLink>
        <RouterLink to="/tenants" class="app-shell__nav-item">租户</RouterLink>
        <RouterLink to="/catalog" class="app-shell__nav-item">产品目录</RouterLink>
        <RouterLink to="/subscriptions" class="app-shell__nav-item">订阅</RouterLink>
        <RouterLink to="/payments" class="app-shell__nav-item">支付</RouterLink>
        <RouterLink to="/billing" class="app-shell__nav-item">账单</RouterLink>
        <RouterLink to="/usage" class="app-shell__nav-item">用量</RouterLink>
        <RouterLink to="/entitlements" class="app-shell__nav-item">权益</RouterLink>
        <RouterLink to="/webhooks" class="app-shell__nav-item">Webhook</RouterLink>
        <RouterLink to="/notifications" class="app-shell__nav-item">通知</RouterLink>
        <RouterLink to="/system/services" class="app-shell__nav-item">系统服务</RouterLink>
      </nav>
    </aside>
    <div class="app-shell__main">
      <header class="app-shell__topbar">
        <span>环境：{{ environment ? environment.environment : "未知" }}</span>
        <span v-if="environment && environment.environment === 'dev'" class="app-shell__dev-hint">
          认证已关闭，仅限本地开发
        </span>
        <RouterLink v-if="!session" to="/login" class="app-shell__auth-link">登录</RouterLink>
        <template v-else>
          <span class="app-shell__user">{{ session.displayName }}</span>
          <button class="app-shell__logout" type="button" @click="logout">退出</button>
        </template>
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

.app-shell__user {
  margin-left: auto;
  color: var(--bz-color-text);
}

.app-shell__auth-link,
.app-shell__logout {
  margin-left: auto;
  color: var(--bz-color-accent);
  text-decoration: none;
  background: none;
  border: none;
  padding: 0;
  font-size: var(--bz-text-sm);
  cursor: pointer;
}

.app-shell__user + .app-shell__logout {
  margin-left: var(--bz-space-2);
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
