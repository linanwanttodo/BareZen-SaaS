import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
import { fileURLToPath, URL } from "node:url";

/**
 * 托管结账构建配置。
 *
 * 支付会话 API 尚未实现，页面只请求平台环境端点并明确显示「尚未接入」状态。
 * 开发代理只在本地生效，生产环境由部署层提供同源入口。
 */
export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
    },
  },
  server: {
    proxy: {
      "/platform-api": {
        target: "http://127.0.0.1:8080",
        changeOrigin: true,
      },
    },
  },
});
