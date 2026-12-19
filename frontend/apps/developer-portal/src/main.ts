import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import { setUnauthorizedHandler, setUnauthorizedRefresher } from "@barezen/shared-utils";
import { refreshLogin } from "@barezen/api-client";
import App from "./App.vue";
import { clearSession, ensureRefreshed, readSession, saveSession } from "./auth";
import LoginPage from "./pages/LoginPage.vue";
import RegisterPage from "./pages/RegisterPage.vue";
import VerifyEmailPage from "./pages/VerifyEmailPage.vue";
import WorkspacePage from "./pages/WorkspacePage.vue";
import DocsPage from "./pages/DocsPage.vue";
import ResourcesPage from "./pages/ResourcesPage.vue";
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
    { path: "/register", name: "register", component: RegisterPage },
    { path: "/verify-email", name: "verify-email", component: VerifyEmailPage },
    { path: "/workspace", name: "workspace", component: WorkspacePage },
    { path: "/resources", name: "resources", component: ResourcesPage },
    { path: "/docs", name: "docs", component: DocsPage },
    { path: "/:pathMatch(.*)*", redirect: "/workspace" },
  ],
});

const apiBase = import.meta.env.VITE_API_BASE ?? "";

router.beforeEach(async (to) => {
  if (to.name === "login" || to.name === "register" || to.name === "verify-email") {
    return true;
  }
  if (!readSession()) {
    return { name: "login" };
  }
  let invalid = false;
  await ensureRefreshed(apiBase, () => {
    invalid = true;
  });
  if (invalid) {
    return { name: "login" };
  }
  return true;
});

let refreshing401 = false;
setUnauthorizedRefresher(async () => {
  if (refreshing401) {
    return false;
  }
  const current = readSession();
  if (!current?.refreshToken) {
    return false;
  }
  refreshing401 = true;
  try {
    saveSession(await refreshLogin(apiBase, current.refreshToken));
    return true;
  } catch {
    return false;
  } finally {
    refreshing401 = false;
  }
});

setUnauthorizedHandler(() => {
  clearSession();
  if (router.currentRoute.value.name !== "login") {
    void router.replace({ name: "login" });
  }
});

createApp(App).use(router).mount("#app");
