<script setup lang="ts">
/**
 * 工作区外壳：侧边导航、环境选择区与内容区。
 *
 * 环境选项来自平台环境端点；只有开发环境时只显示一个真实选项。
 * 不展示或伪造 API Key、密钥和租户业务数据。
 */
import { computed, onMounted, onUnmounted, ref } from "vue";
import { RouterView, useRoute, useRouter } from "vue-router";
import { getPlatformEnvironment, logoutSession } from "@barezen/api-client";
import type { PlatformEnvironmentResponse } from "@barezen/shared-types";
import { StateBlock } from "@barezen/ui";
import { clearSession, ensureRefreshed, readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "error">("loading");
const environment = ref<PlatformEnvironmentResponse | null>(null);
const selected = ref("");
const route = useRoute();
const router = useRouter();
const session = ref(readSession());
const isLoginPage = computed(() => route.name === "login"
  || route.name === "register" || route.name === "verify-email");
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

async function load() {
  state.value = "loading";
  try {
    environment.value = await getPlatformEnvironment(apiBase);
    selected.value = environment.value.environment;
    state.value = "ready";
  } catch {
    state.value = "error";
  }
}

router.afterEach(() => {
  session.value = readSession();
});

// 外壳定时续期：工作区长时间停留也能保持访问令牌有效
async function refreshIfNeeded(): Promise<void> {
  await ensureRefreshed(apiBase, () => {
    session.value = null;
    void router.replace({ name: "login" });
  });
  session.value = readSession();
}

onMounted(() => {
  void load();
  void refreshIfNeeded();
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
  <div v-else class="workspace">
    <aside class="workspace__sidebar">
      <div class="workspace__brand">BareZen 开发者</div>
      <nav class="workspace__nav" aria-label="开发者导航">
        <RouterLink to="/workspace" class="workspace__nav-item">工作区</RouterLink>
        <RouterLink to="/resources" class="workspace__nav-item">客户与订阅</RouterLink>
        <RouterLink to="/docs" class="workspace__nav-item">文档</RouterLink>
      </nav>
      <div class="workspace__env">
        <label for="environment-select" class="workspace__env-label">环境</label>
        <StateBlock v-if="state === 'loading'" kind="loading" title="加载环境" />
        <StateBlock v-else-if="state === 'error'" kind="error" title="环境加载失败" @retry="load" />
        <select
          v-else
          id="environment-select"
          v-model="selected"
          class="workspace__env-select"
        >
          <option :value="environment?.environment">{{ environment?.environment }}</option>
        </select>
      </div>
    </aside>
    <div class="workspace__main">
      <header class="workspace__topbar">
        <span>API Base：{{ environment?.apiBase ?? "未知" }}</span>
        <a
          v-if="environment"
          :href="environment.docsUrl"
          target="_blank"
          rel="noopener noreferrer"
          class="workspace__docs-link"
        >打开文档站</a>
        <RouterLink v-if="!session" to="/login" class="workspace__auth-link">登录</RouterLink>
        <template v-else>
          <span class="workspace__user">{{ session.displayName }}</span>
          <button class="workspace__logout" type="button" @click="logout">退出</button>
        </template>
      </header>
      <main class="workspace__content">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<style scoped>
.workspace {
  display: flex;
  min-height: 100vh;
  background: var(--bz-color-bg-subtle);
}

.workspace__sidebar {
  width: 240px;
  flex-shrink: 0;
  border-right: var(--bz-border-width) solid var(--bz-color-border);
  background: var(--bz-color-bg);
  padding: var(--bz-space-5);
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-5);
}

.workspace__brand {
  font-size: var(--bz-text-lg);
  font-weight: 600;
}

.workspace__nav {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
}

.workspace__nav-item {
  padding: var(--bz-space-2) var(--bz-space-3);
  border-radius: var(--bz-radius-sm);
  color: var(--bz-color-text-secondary);
  text-decoration: none;
  font-size: var(--bz-text-base);
}

.workspace__nav-item:hover {
  background: var(--bz-color-bg-subtle);
  color: var(--bz-color-text);
}

.workspace__nav-item.router-link-active {
  background: var(--bz-color-bg-subtle);
  color: var(--bz-color-accent);
  font-weight: 500;
}

.workspace__env-label {
  display: block;
  margin-bottom: var(--bz-space-2);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-muted);
}

.workspace__env-select {
  width: 100%;
  padding: var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-base);
  color: var(--bz-color-text);
}

.workspace__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.workspace__topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--bz-space-4);
  padding: var(--bz-space-3) var(--bz-space-5);
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.workspace__auth-link,
.workspace__logout {
  color: var(--bz-color-accent);
  background: none;
  border: none;
  padding: 0;
  font-size: var(--bz-text-sm);
  text-decoration: none;
  cursor: pointer;
}

.workspace__user {
  color: var(--bz-color-text);
}

.workspace__docs-link {
  color: var(--bz-color-accent);
  text-decoration: none;
}

.workspace__docs-link:hover {
  text-decoration: underline;
}

.workspace__content {
  padding: var(--bz-space-5);
}

@media (max-width: 720px) {
  .workspace {
    flex-direction: column;
  }

  .workspace__sidebar {
    width: 100%;
    border-right: none;
    border-bottom: var(--bz-border-width) solid var(--bz-color-border);
  }

  .workspace__nav {
    flex-direction: row;
    overflow-x: auto;
  }
}
</style>
