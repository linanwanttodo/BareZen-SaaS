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
      <div class="app-shell__brand">
        <span class="app-shell__brand-mark" aria-hidden="true"></span>
        <span>BareZen</span>
      </div>
      <nav class="app-shell__nav" aria-label="主导航">
        <p class="app-shell__nav-group">业务</p>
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
        <p class="app-shell__nav-group">系统</p>
        <RouterLink to="/system/services" class="app-shell__nav-item">系统服务</RouterLink>
      </nav>
      <div class="app-shell__foot">
        <span class="app-shell__avatar" aria-hidden="true">
          {{ session ? session.displayName.slice(0, 1) : "B" }}
        </span>
        <span class="app-shell__foot-name">
          {{ session ? session.displayName : "未登录" }}
        </span>
      </div>
    </aside>
    <div class="app-shell__main">
      <header class="app-shell__topbar">
        <span class="app-shell__env">
          环境
          <strong>{{ environment ? environment.environment : "未知" }}</strong>
        </span>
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
  background: var(--bz-color-nav-bg);
  border-right: var(--bz-border-width) solid var(--bz-color-border);
}

.app-shell__brand {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  height: var(--bz-layout-topbar);
  padding: 0 var(--bz-space-4);
  font-size: var(--bz-text-base);
  font-weight: 600;
  color: var(--bz-color-text);
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
}

.app-shell__brand-mark {
  width: 16px;
  height: 16px;
  border-radius: 4px;
  background: var(--bz-color-ink);
}

.app-shell__nav {
  display: flex;
  flex-direction: column;
  gap: 1px;
  padding: var(--bz-space-3) var(--bz-space-2);
  overflow-y: auto;
  flex: 1;
}

.app-shell__nav-group {
  margin: var(--bz-space-3) var(--bz-space-2) var(--bz-space-1);
  font-size: var(--bz-text-xs);
  color: var(--bz-color-nav-group);
}

.app-shell__nav-group:first-child {
  margin-top: 0;
}

.app-shell__nav-item {
  padding: 6px var(--bz-space-3);
  border-radius: var(--bz-radius-sm);
  color: var(--bz-color-nav-item);
  text-decoration: none;
  font-size: var(--bz-text-sm);
}

.app-shell__nav-item:hover {
  background: var(--bz-color-nav-item-hover);
  color: var(--bz-color-text);
}

.app-shell__nav-item.router-link-active {
  background: var(--bz-color-nav-item-active);
  color: var(--bz-color-text);
  font-weight: 500;
}

.app-shell__foot {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  padding: var(--bz-space-3) var(--bz-space-4);
  border-top: var(--bz-border-width) solid var(--bz-color-border);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.app-shell__avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: var(--bz-color-bg-chip);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-xs);
  font-weight: 600;
}

.app-shell__foot-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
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

.app-shell__env strong {
  color: var(--bz-color-text);
  font-weight: 500;
  margin-left: 6px;
}

.app-shell__dev-hint {
  padding: 1px var(--bz-space-2);
  border-radius: var(--bz-radius-pill);
  background: var(--bz-color-warn-soft);
  color: var(--bz-color-warn);
  font-size: var(--bz-text-xs);
  line-height: 20px;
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
  padding: var(--bz-space-5) var(--bz-space-6) var(--bz-space-7);
  max-width: 1440px;
  width: 100%;
}

@media (max-width: 900px) {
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
    padding: 0 var(--bz-space-2) var(--bz-space-2);
  }

  .app-shell__nav-group,
  .app-shell__foot {
    display: none;
  }

  .app-shell__nav-item {
    white-space: nowrap;
  }

  .app-shell__content {
    padding: var(--bz-space-4);
  }
}
</style>
