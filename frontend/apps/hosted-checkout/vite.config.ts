import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
import { fileURLToPath, URL } from "node:url";

/**
 * 托管结账构建配置。
 *
 * 结账页面不代理业务 API：支付会话 API 尚未实现，
 * 页面只请求平台环境端点并明确显示「尚未接入」状态。
 */
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
    },
  },
});
