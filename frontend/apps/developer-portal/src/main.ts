import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import { refreshLogin } from "@barezen/api-client";
import { setUnauthorizedHandler } from "@barezen/shared-utils";
import App from "./App.vue";
import { clearSession, currentGeneration, readSession, saveSession } from "./auth";
import LoginPage from "./pages/LoginPage.vue";
import WorkspacePage from "./pages/WorkspacePage.vue";
import DocsPage from "./pages/DocsPage.vue";
import "@barezen/ui/src/styles/tokens.css";
import "./styles/app.css";

/**
 * 开发者门户路由。
 *
 * 工作区、登录与文档入口；工作区在登录后展示真实租户与应用。
 */
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/", redirect: "/workspace" },
    { path: "/login", name: "login", component: LoginPage },
    { path: "/workspace", name: "workspace", component: WorkspacePage },
    { path: "/docs", name: "docs", component: DocsPage },
    { path: "/:pathMatch(.*)*", redirect: "/workspace" },
  ],
});

const apiBase = import.meta.env.VITE_API_BASE ?? "";
let refreshPromise: Promise<void> | null = null;

/**
 * 单飞刷新：并发导航共享同一次刷新，避免两个请求消耗同一个一次性令牌。
 */
async function refreshOnce(refreshToken: string): Promise<void> {
  if (!refreshPromise) {
    const startedAt = currentGeneration();
    refreshPromise = refreshLogin(apiBase, refreshToken)
      .then((response) => {
        if (currentGeneration() === startedAt) {
          saveSession(response);
        }
      })
      .catch(() => {
        clearSession();
      })
      .finally(() => {
        refreshPromise = null;
      });
  }
  return refreshPromise;
}

router.beforeEach(async (to) => {
  if (to.name === "login") {
    return true;
  }
  const session = readSession();
  if (!session) {
    return { name: "login" };
  }
  if (session.expiresAt - Date.now() > 120_000) {
    return true;
  }
  if (session.refreshExpiresAt <= Date.now()) {
    clearSession();
    return { name: "login" };
  }
  await refreshOnce(session.refreshToken);
  return readSession() ? true : { name: "login" };
});

setUnauthorizedHandler(() => {
  clearSession();
  if (router.currentRoute.value.name !== "login") {
    void router.replace({ name: "login" });
  }
});

createApp(App).use(router).mount("#app");
