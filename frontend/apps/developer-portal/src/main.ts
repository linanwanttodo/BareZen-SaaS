import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import App from "./App.vue";
import WorkspacePage from "./pages/WorkspacePage.vue";
import DocsPage from "./pages/DocsPage.vue";
import "@barezen/ui/src/styles/tokens.css";
import "./styles/app.css";

/**
 * 开发者门户路由。
 *
 * 只有工作区与文档入口两个真实页面，不创建业务页面。
 */
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/", redirect: "/workspace" },
    { path: "/workspace", name: "workspace", component: WorkspacePage },
    { path: "/docs", name: "docs", component: DocsPage },
  ],
});

createApp(App).use(router).mount("#app");
