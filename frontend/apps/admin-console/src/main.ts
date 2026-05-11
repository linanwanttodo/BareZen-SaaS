import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import App from "./App.vue";
import { ensureRefreshed } from "./auth";
import BillingPage from "./pages/BillingPage.vue";
import CatalogPage from "./pages/CatalogPage.vue";
import DashboardPage from "./pages/DashboardPage.vue";
import EntitlementsPage from "./pages/EntitlementsPage.vue";
import LoginPage from "./pages/LoginPage.vue";
import NotificationsPage from "./pages/NotificationsPage.vue";
import PaymentsPage from "./pages/PaymentsPage.vue";
import ServicesPage from "./pages/ServicesPage.vue";
import SubscriptionsPage from "./pages/SubscriptionsPage.vue";
import TenantsPage from "./pages/TenantsPage.vue";
import UsagePage from "./pages/UsagePage.vue";
import WebhooksPage from "./pages/WebhooksPage.vue";
import "@barezen/ui/src/styles/tokens.css";
import "./styles/app.css";

/**
 * 管理后台路由。
 *
 * 只包含真实页面：仪表盘、租户、系统服务状态与登录。
 * 导航只包含真实存在的页面。
 */
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/", redirect: "/dashboard" },
    { path: "/login", name: "login", component: LoginPage },
    { path: "/dashboard", name: "dashboard", component: DashboardPage },
    { path: "/tenants", name: "tenants", component: TenantsPage },
    { path: "/catalog", name: "catalog", component: CatalogPage },
    { path: "/subscriptions", name: "subscriptions", component: SubscriptionsPage },
    { path: "/payments", name: "payments", component: PaymentsPage },
    { path: "/billing", name: "billing", component: BillingPage },
    { path: "/usage", name: "usage", component: UsagePage },
    { path: "/entitlements", name: "entitlements", component: EntitlementsPage },
    { path: "/webhooks", name: "webhooks", component: WebhooksPage },
    { path: "/notifications", name: "notifications", component: NotificationsPage },
    { path: "/system/services", name: "services", component: ServicesPage },
  ],
});

const apiBase = import.meta.env.VITE_API_BASE ?? "";

router.beforeEach(async (to) => {
  if (to.name === "login") {
    return true;
  }
  await ensureRefreshed(apiBase, () => {
    void router.replace("/login");
  });
  return true;
});

createApp(App).use(router).mount("#app");
