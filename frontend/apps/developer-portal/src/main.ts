import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import { setUnauthorizedHandler } from "@barezen/shared-utils";
import App from "./App.vue";
import { clearSession, ensureRefreshed, readSession } from "./auth";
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

router.beforeEach(async (to) => {
  if (to.name === "login") {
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

setUnauthorizedHandler(() => {
  clearSession();
  if (router.currentRoute.value.name !== "login") {
    void router.replace({ name: "login" });
  }
});

createApp(App).use(router).mount("#app");
