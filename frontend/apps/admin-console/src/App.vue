<script setup lang="ts">
/**
 * 应用外壳：侧边栏、顶栏与内容区。
 *
 * 导航包含 11 个真实页面；dev 环境显示认证关闭的明确提示。
 */
import { computed, onMounted, onUnmounted, ref } from "vue";
import { RouterView, useRoute, useRouter } from "vue-router";
import { getPlatformEnvironment, logoutSession } from "@barezen/api-client";
import type { PlatformEnvironmentResponse } from "@barezen/shared-types";
import { clearSession, ensureRefreshed, readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const environment = ref<PlatformEnvironmentResponse | null>(null);
const route = useRoute();
const router = useRouter();
const session = ref(readSession());
const isLoginPage = computed(() => route.name === "login");
let refreshTimer: ReturnType<typeof setInterval> | undefined;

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
  await ensureRefreshed(apiBase, () => {
    session.value = null;
    void router.replace("/login");
  });
  session.value = readSession();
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
        <RouterLink to="/users" class="app-shell__nav-item">用户</RouterLink>
        <RouterLink to="/customers" class="app-shell__nav-item">客户</RouterLink>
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
  width: var(--bz-layout-sidebar);
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  background: var(--bz-color-bg-nav);
  color: var(--bz-color-text-inverse);
}

.app-shell__brand {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  height: var(--bz-layout-topbar);
  padding: 0 var(--bz-space-4);
  font-size: var(--bz-text-base);
  font-weight: 600;
  color: var(--bz-color-text-inverse);
  border-bottom: var(--bz-border-width) solid rgba(255, 255, 255, 0.08);
}

.app-shell__brand::before {
  content: "";
  width: 8px;
  height: 8px;
  border-radius: 2px;
  background: var(--bz-color-accent);
}

.app-shell__nav {
  display: flex;
  flex-direction: column;
  padding: var(--bz-space-2);
  gap: 2px;
  overflow-y: auto;
}

.app-shell__nav-item {
  padding: 7px var(--bz-space-3);
  border-radius: var(--bz-radius-sm);
  color: var(--bz-color-text-inverse-muted);
  text-decoration: none;
  font-size: var(--bz-text-sm);
  border-left: 2px solid transparent;
}

.app-shell__nav-item:hover {
  background: var(--bz-color-bg-nav-hover);
  color: var(--bz-color-text-inverse);
}

.app-shell__nav-item.router-link-active {
  background: var(--bz-color-bg-nav-active);
  color: var(--bz-color-text-inverse);
  border-left-color: var(--bz-color-accent);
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
  gap: var(--bz-space-3);
  height: var(--bz-layout-topbar);
  padding: 0 var(--bz-space-5);
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.app-shell__dev-hint {
  padding: 1px var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-warn);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-warn-soft);
  color: var(--bz-color-warn);
  font-size: var(--bz-text-xs);
}

.app-shell__user {
  margin-left: auto;
  color: var(--bz-color-text);
  font-weight: 500;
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
  margin-left: var(--bz-space-3);
  padding-left: var(--bz-space-3);
  border-left: var(--bz-border-width) solid var(--bz-color-border);
}

.app-shell__content {
  flex: 1;
  padding: var(--bz-space-5) var(--bz-space-6);
  max-width: 1440px;
  width: 100%;
}

@media (max-width: 900px) {
  .app-shell {
    flex-direction: column;
  }

  .app-shell__sidebar {
    width: 100%;
  }

  .app-shell__brand {
    border-bottom: none;
  }

  .app-shell__nav {
    flex-direction: row;
    overflow-x: auto;
    padding: 0 var(--bz-space-2) var(--bz-space-2);
  }

  .app-shell__nav-item {
    white-space: nowrap;
    border-left: none;
    border-bottom: 2px solid transparent;
  }

  .app-shell__nav-item.router-link-active {
    border-left: none;
    border-bottom-color: var(--bz-color-accent);
  }

  .app-shell__content {
    padding: var(--bz-space-4);
  }
}
</style>
