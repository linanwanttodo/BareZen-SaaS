import { createApp } from "vue";
import { createRouter, createWebHistory } from "vue-router";
import App from "./App.vue";
import CheckoutPage from "./pages/CheckoutPage.vue";
import "@barezen/ui/src/styles/tokens.css";
import "./styles/app.css";

/**
 * 托管结账路由。
 *
 * 独立结账布局：不出现管理后台导航。
 * Session ID 为可选路径参数；缺少或格式非法时显示无效状态。
 */
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: "/", redirect: "/checkout" },
    {
      path: "/checkout/:sessionId?",
      name: "checkout",
      component: CheckoutPage,
    },
  ],
});

createApp(App).use(router).mount("#app");
