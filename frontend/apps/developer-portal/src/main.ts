import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import { refreshLogin } from "@barezen/api-client";
import App from "./App.vue";
import { clearSession, readSession, saveSession } from "./auth";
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
  ],
});

const apiBase = import.meta.env.VITE_API_BASE ?? "";

router.beforeEach(async (to) => {
  if (to.name === "login") {
    return true;
  }
  const session = readSession();
  if (!session || session.expiresAt - Date.now() > 120_000) {
    return true;
  }
  if (session.refreshExpiresAt <= Date.now()) {
    clearSession();
    return { name: "login" };
  }
  try {
    saveSession(await refreshLogin(apiBase, session.refreshToken));
    return true;
  } catch {
    clearSession();
    return { name: "login" };
  }
});

createApp(App).use(router).mount("#app");
