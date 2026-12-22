import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import App from "./App.vue";
import { clearSession, ensureRefreshed, readSession, refreshSession } from "./auth";
import { setAccessTokenProvider, setUnauthorizedHandler, setUnauthorizedRefresher } from "@barezen/shared-utils";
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
 * 只包含真实页面；meta.title 供顶栏显示当前页面定位。
 */
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/", redirect: "/dashboard" },
    { path: "/login", name: "login", component: LoginPage, meta: { title: "登录" } },
    { path: "/dashboard", name: "dashboard", component: DashboardPage, meta: { title: "仪表盘" } },
    { path: "/tenants", name: "tenants", component: TenantsPage, meta: { title: "租户" } },
    { path: "/users", name: "users", component: UsersPage, meta: { title: "用户" } },
    { path: "/customers", name: "customers", component: CustomersPage, meta: { title: "客户" } },
    { path: "/catalog", name: "catalog", component: CatalogPage, meta: { title: "产品目录" } },
    { path: "/subscriptions", name: "subscriptions", component: SubscriptionsPage, meta: { title: "订阅" } },
    { path: "/payments", name: "payments", component: PaymentsPage, meta: { title: "支付" } },
    { path: "/billing", name: "billing", component: BillingPage, meta: { title: "账单" } },
    { path: "/usage", name: "usage", component: UsagePage, meta: { title: "用量" } },
    { path: "/entitlements", name: "entitlements", component: EntitlementsPage, meta: { title: "权益" } },
    { path: "/webhooks", name: "webhooks", component: WebhooksPage, meta: { title: "Webhook" } },
    { path: "/notifications", name: "notifications", component: NotificationsPage, meta: { title: "通知" } },
    { path: "/system/services", name: "services", component: ServicesPage, meta: { title: "系统服务" } },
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

setAccessTokenProvider(() => readSession()?.accessToken ?? null);

setUnauthorizedRefresher(async () => {
  try {
    await refreshSession(apiBase);
    return true;
  } catch {
    return false;
  }
});

setUnauthorizedHandler(() => {
  clearSession();
  if (router.currentRoute.value.name !== "login") {
    void router.replace({ name: "login" });
  }
});

createApp(App).use(router).mount("#app");
