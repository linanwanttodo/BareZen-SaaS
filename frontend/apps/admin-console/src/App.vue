<script setup lang="ts">
/**
 * 应用外壳：图标侧边栏、顶栏与内容区。
 *
 * 导航包含全部真实页面，侧边栏底部固定账户菜单与退出动作，
 * 顶栏只承载页面定位与环境信息，不再重复显示用户名。
 */
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { RouterView, useRoute, useRouter } from "vue-router";
import {
  Bell,
  Building2,
  ChevronDown,
  CreditCard,
  Gauge,
  LayoutDashboard,
  LogOut,
  Package,
  PanelLeft,
  ReceiptText,
  Repeat,
  Server,
  ShieldCheck,
  UserRound,
  Users,
  Webhook,
  BookOpen,
} from "@lucide/vue";
import { getPlatformEnvironment, logoutSession } from "@barezen/api-client";
import type { PlatformEnvironmentResponse } from "@barezen/shared-types";
import { clearSession, ensureRefreshed, readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const environment = ref<PlatformEnvironmentResponse | null>(null);
const route = useRoute();
const router = useRouter();
const session = ref(readSession());
const isLoginPage = computed(() => route.name === "login");
const accountOpen = ref(false);
const collapsed = ref(readCollapsed());
let refreshTimer: ReturnType<typeof setInterval> | undefined;

const businessNav = [
  { label: "仪表盘", to: "/dashboard", icon: LayoutDashboard },
  { label: "租户", to: "/tenants", icon: Building2 },
  { label: "用户", to: "/users", icon: Users },
  { label: "客户", to: "/customers", icon: UserRound },
  { label: "产品目录", to: "/catalog", icon: Package },
  { label: "订阅", to: "/subscriptions", icon: Repeat },
  { label: "支付", to: "/payments", icon: CreditCard },
  { label: "账单", to: "/billing", icon: ReceiptText },
  { label: "用量", to: "/usage", icon: Gauge },
  { label: "权益", to: "/entitlements", icon: ShieldCheck },
  { label: "Webhook", to: "/webhooks", icon: Webhook },
  { label: "通知", to: "/notifications", icon: Bell },
];

const systemNav = [
  { label: "系统服务", to: "/system/services", icon: Server },
];

const roleLabel = computed(() => {
  const roles = session.value?.roles ?? [];
  if (roles.includes("ADMIN") || roles.includes("PLATFORM_ADMIN")) {
    return "平台管理员";
  }
  return roles.length > 0 ? roles.join(" / ") : "成员";
});

const pageTitle = computed(() => {
  const title = route.meta.title;
  return typeof title === "string" ? title : "BareZen";
});

function readCollapsed(): boolean {
  return sessionStorage.getItem("barezen.admin.sidebar") === "collapsed";
}

function toggleCollapsed(): void {
  collapsed.value = !collapsed.value;
  sessionStorage.setItem("barezen.admin.sidebar", collapsed.value ? "collapsed" : "expanded");
}

function logout(): void {
  const current = session.value;
  accountOpen.value = false;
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

function closeAccountOnEscape(event: KeyboardEvent): void {
  if (event.key === "Escape") {
    accountOpen.value = false;
  }
}

router.afterEach(() => {
  session.value = readSession();
  accountOpen.value = false;
  if (!isLoginPage.value && environment.value === null) {
    void loadEnvironment();
  }
});

watch(isLoginPage, (value) => {
  if (!value) {
    void loadEnvironment();
  }
});

onMounted(async () => {
  document.addEventListener("keydown", closeAccountOnEscape);
  await refreshIfNeeded();
  await loadEnvironment();
  refreshTimer = setInterval(() => {
    void refreshIfNeeded();
  }, 30_000);
});

onBeforeUnmount(() => {
  document.removeEventListener("keydown", closeAccountOnEscape);
  if (refreshTimer) {
    clearInterval(refreshTimer);
  }
});
</script>

<template>
  <RouterView v-if="isLoginPage" />
  <div v-else class="app-shell" :class="{ 'app-shell--collapsed': collapsed }">
    <aside class="app-shell__sidebar">
      <div class="app-shell__brand">
        <img src="/logo.png" alt="BareZen" class="app-shell__brand-logo" />
        <span class="app-shell__brand-name">BareZen</span>
      </div>
      <nav class="app-shell__nav" aria-label="主导航">
        <p class="app-shell__nav-group">业务</p>
        <RouterLink
          v-for="item in businessNav"
          :key="item.to"
          :to="item.to"
          class="app-shell__nav-item"
          :title="collapsed ? item.label : undefined"
        >
          <component :is="item.icon" class="app-shell__nav-icon" :size="16" :stroke-width="1.75" />
          <span class="app-shell__nav-label">{{ item.label }}</span>
        </RouterLink>
        <p class="app-shell__nav-group">系统</p>
        <RouterLink
          v-for="item in systemNav"
          :key="item.to"
          :to="item.to"
          class="app-shell__nav-item"
          :title="collapsed ? item.label : undefined"
        >
          <component :is="item.icon" class="app-shell__nav-icon" :size="16" :stroke-width="1.75" />
          <span class="app-shell__nav-label">{{ item.label }}</span>
        </RouterLink>
      </nav>
      <div class="app-shell__account">
        <button
          class="app-shell__account-trigger"
          type="button"
          :aria-expanded="accountOpen"
          aria-haspopup="menu"
          @click="accountOpen = !accountOpen"
        >
          <span class="app-shell__avatar" aria-hidden="true">
            {{ session ? session.displayName.slice(0, 1) : "B" }}
          </span>
          <span class="app-shell__account-meta">
            <span class="app-shell__account-name">{{ session ? session.displayName : "未登录" }}</span>
            <span class="app-shell__account-role">{{ roleLabel }}</span>
          </span>
          <ChevronDown class="app-shell__account-chevron" :size="14" :stroke-width="1.75" />
        </button>
        <div v-if="accountOpen" class="app-shell__account-menu" role="menu">
          <button class="app-shell__account-item" type="button" role="menuitem" @click="logout">
            <LogOut :size="14" :stroke-width="1.75" />
            退出登录
          </button>
        </div>
      </div>
    </aside>
    <div class="app-shell__main">
      <header class="app-shell__topbar">
        <button
          class="app-shell__icon-button"
          type="button"
          :aria-label="collapsed ? '展开侧边栏' : '收起侧边栏'"
          @click="toggleCollapsed"
        >
          <PanelLeft :size="16" :stroke-width="1.75" />
        </button>
        <span class="app-shell__title">{{ pageTitle }}</span>
        <span v-if="environment" class="app-shell__env">{{ environment.environment }}</span>
        <span v-if="environment && environment.environment === 'dev'" class="app-shell__dev-hint">
          认证已关闭，仅限本地开发
        </span>
        <a
          v-if="environment?.docsUrl"
          class="app-shell__docs"
          :href="environment.docsUrl"
          target="_blank"
          rel="noopener"
        >
          <BookOpen :size="14" :stroke-width="1.75" />
          文档
        </a>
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
  height: 100vh;
  overflow: hidden;
  background: var(--bz-color-bg-subtle);
}

.app-shell__sidebar {
  width: var(--bz-layout-sidebar);
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  height: 100%;
  background: var(--bz-color-nav-bg);
  border-right: var(--bz-border-width) solid var(--bz-color-border);
  transition: width 0.12s ease;
}

.app-shell--collapsed .app-shell__sidebar {
  width: var(--bz-layout-sidebar-collapsed);
}

.app-shell__brand {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  height: var(--bz-layout-topbar);
  padding: 0 var(--bz-space-4);
  flex-shrink: 0;
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
}

.app-shell__brand-logo {
  width: 26px;
  height: 26px;
  flex-shrink: 0;
}

.app-shell__brand-name {
  font-size: var(--bz-text-base);
  font-weight: 600;
  letter-spacing: -0.01em;
  color: var(--bz-color-text);
  white-space: nowrap;
}

.app-shell--collapsed .app-shell__brand {
  justify-content: center;
  padding: 0;
}

.app-shell--collapsed .app-shell__brand-name {
  display: none;
}

.app-shell__nav {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--bz-space-3) var(--bz-space-2);
  overflow-y: auto;
  flex: 1;
}

.app-shell__nav-group {
  margin: var(--bz-space-3) var(--bz-space-2) var(--bz-space-1);
  font-size: var(--bz-text-xs);
  color: var(--bz-color-nav-group);
  white-space: nowrap;
}

.app-shell__nav-group:first-child {
  margin-top: 0;
}

.app-shell--collapsed .app-shell__nav-group {
  margin: var(--bz-space-2) 0 0;
  height: 1px;
  overflow: hidden;
  color: transparent;
}

.app-shell__nav-item {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  height: 34px;
  padding: 0 var(--bz-space-2);
  border-radius: var(--bz-radius-sm);
  color: var(--bz-color-nav-item);
  text-decoration: none;
  font-size: var(--bz-text-sm);
  white-space: nowrap;
}

.app-shell__nav-item:hover {
  background: var(--bz-color-nav-item-hover);
}

.app-shell__nav-icon {
  flex-shrink: 0;
  color: var(--bz-color-nav-icon);
}

.app-shell__nav-item.router-link-active {
  background: var(--bz-color-nav-item-active);
  color: var(--bz-color-nav-item-active-text);
  font-weight: 500;
}

.app-shell__nav-item.router-link-active .app-shell__nav-icon {
  color: var(--bz-color-nav-item-active-text);
}

.app-shell--collapsed .app-shell__nav-item {
  justify-content: center;
  padding: 0;
}

.app-shell--collapsed .app-shell__nav-label {
  display: none;
}

.app-shell__account {
  position: relative;
  flex-shrink: 0;
  padding: var(--bz-space-2);
  border-top: var(--bz-border-width) solid var(--bz-color-border);
}

.app-shell__account-trigger {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  width: 100%;
  padding: var(--bz-space-2);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: none;
  text-align: left;
  cursor: pointer;
}

.app-shell__account-trigger:hover {
  background: var(--bz-color-nav-item-hover);
}

.app-shell__avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  flex-shrink: 0;
  border-radius: 50%;
  background: var(--bz-color-accent-soft);
  color: var(--bz-color-accent-strong);
  font-size: var(--bz-text-xs);
  font-weight: 600;
}

.app-shell__account-meta {
  display: flex;
  flex-direction: column;
  min-width: 0;
  flex: 1;
  line-height: 1.3;
}

.app-shell__account-name {
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-shell__account-role {
  font-size: var(--bz-text-xs);
  color: var(--bz-color-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-shell__account-chevron {
  flex-shrink: 0;
  color: var(--bz-color-text-muted);
}

.app-shell--collapsed .app-shell__account-trigger {
  justify-content: center;
  padding: var(--bz-space-2) 0;
}

.app-shell--collapsed .app-shell__account-meta,
.app-shell--collapsed .app-shell__account-chevron {
  display: none;
}

.app-shell__account-menu {
  position: absolute;
  left: var(--bz-space-2);
  right: var(--bz-space-2);
  bottom: calc(100% - var(--bz-space-1));
  padding: var(--bz-space-1);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg-elevated);
  box-shadow: var(--bz-shadow-overlay);
  z-index: 20;
}

.app-shell__account-item {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  width: 100%;
  padding: var(--bz-space-2);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: none;
  color: var(--bz-color-text);
  font-size: var(--bz-text-sm);
  text-align: left;
  cursor: pointer;
}

.app-shell__account-item:hover {
  background: var(--bz-color-bg-inset);
}

.app-shell__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  height: 100%;
}

.app-shell__topbar {
  display: flex;
  align-items: center;
  gap: var(--bz-space-3);
  height: var(--bz-layout-topbar);
  flex-shrink: 0;
  padding: 0 var(--bz-space-5);
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
  background: var(--bz-color-topbar-bg);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.app-shell__icon-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  margin-left: calc(var(--bz-space-2) * -1);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: none;
  color: var(--bz-color-text-secondary);
  cursor: pointer;
}

.app-shell__icon-button:hover {
  background: var(--bz-color-bg-inset);
}

.app-shell__title {
  font-size: var(--bz-text-sm);
  font-weight: 500;
  color: var(--bz-color-text);
}

.app-shell__env {
  padding: 1px var(--bz-space-2);
  border-radius: var(--bz-radius-pill);
  background: var(--bz-color-bg-chip);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-xs);
  line-height: 20px;
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.app-shell__dev-hint {
  padding: 1px var(--bz-space-2);
  border-radius: var(--bz-radius-pill);
  background: var(--bz-color-warn-soft);
  color: var(--bz-color-warn);
  font-size: var(--bz-text-xs);
  line-height: 20px;
}

.app-shell__docs {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-left: auto;
  color: var(--bz-color-text-secondary);
  text-decoration: none;
  font-size: var(--bz-text-sm);
}

.app-shell__docs:hover {
  color: var(--bz-color-accent);
}

.app-shell__content {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: var(--bz-space-5) var(--bz-space-6) var(--bz-space-7);
}

.app-shell__content > * {
  max-width: 1440px;
}

.app-shell__title,
.app-shell__env,
.app-shell__docs {
  white-space: nowrap;
}

@media (max-width: 900px) {
  .app-shell__dev-hint {
    display: none;
  }

  .app-shell__sidebar {
    width: var(--bz-layout-sidebar-collapsed);
  }

  .app-shell__brand-name,
  .app-shell__nav-label,
  .app-shell__nav-group,
  .app-shell__account-meta,
  .app-shell__account-chevron {
    display: none;
  }

  .app-shell__brand {
    justify-content: center;
    padding: 0;
  }

  .app-shell__nav-item,
  .app-shell__account-trigger {
    justify-content: center;
  }

  .app-shell__content {
    padding: var(--bz-space-4);
  }
}
</style>
