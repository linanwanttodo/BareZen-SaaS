import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
import { fileURLToPath, URL } from "node:url";

/**
 * 开发者门户构建配置。
 *
 * 开发代理指向本地网关；网关不可用时页面显示 Error 状态，不造假数据。
 */
function proxyConfig() {
  const target = "http://127.0.0.1:8080";
  return {
    "/platform-api": { target, changeOrigin: true },
    "/admin-api": { target, changeOrigin: true },
  };
}

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
    },
  },
  server: {
    proxy: proxyConfig(),
  },
  preview: {
    proxy: proxyConfig(),
  },
});
