import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
import { fileURLToPath, URL } from "node:url";

/**
 * 管理后台构建配置。
 *
 * 开发代理指向本地网关；网关不可用时页面显示 Error 状态，不造假数据。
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
      "/admin-api": {
        target: "http://127.0.0.1:8080",
        changeOrigin: true,
      },
    },
  },
  preview: {
    proxy: {
      "/platform-api": {
        target: "http://127.0.0.1:8080",
        changeOrigin: true,
      },
      "/admin-api": {
        target: "http://127.0.0.1:8080",
        changeOrigin: true,
      },
    },
  },
});
