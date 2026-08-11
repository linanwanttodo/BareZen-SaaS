import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import App from "./App.vue";
import { clearSession, ensureRefreshed, readSession } from "./auth";
import { setUnauthorizedHandler } from "@barezen/shared-utils";
import BillingPage from "./pages/BillingPage.vue";
import CatalogPage from "./pages/CatalogPage.vue";
import CustomersPage from "./pages/CustomersPage.vue";
import DashboardPage from "./pages/DashboardPage.vue";
import EntitlementsPage from "./pages/EntitlementsPage.vue";
import LoginPage from "./pages/LoginPage.vue";
import NotificationsPage from "./pages/NotificationsPage.vue";
import PaymentsPage from "./pages/PaymentsPage.vue";
import ServicesPage from "./pages/ServicesPage.vue";
import SubscriptionsPage from "./pages/SubscriptionsPage.vue";
import TenantsPage from "./pages/TenantsPage.vue";
import UsersPage from "./pages/UsersPage.vue";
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
    { path: "/users", name: "users", component: UsersPage },
    { path: "/customers", name: "customers", component: CustomersPage },
    { path: "/catalog", name: "catalog", component: CatalogPage },
    { path: "/subscriptions", name: "subscriptions", component: SubscriptionsPage },
    { path: "/payments", name: "payments", component: PaymentsPage },
    { path: "/billing", name: "billing", component: BillingPage },
    { path: "/usage", name: "usage", component: UsagePage },
    { path: "/entitlements", name: "entitlements", component: EntitlementsPage },
    { path: "/webhooks", name: "webhooks", component: WebhooksPage },
    { path: "/notifications", name: "notifications", component: NotificationsPage },
    { path: "/system/services", name: "services", component: ServicesPage },
    { path: "/:pathMatch(.*)*", redirect: "/dashboard" },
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
