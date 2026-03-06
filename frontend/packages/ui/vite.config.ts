import { defineConfig } from "vite";
import vue from "@vitejs/plugin-vue";
import { fileURLToPath, URL } from "node:url";

/**
 * 共享 UI 包只做类型检查与构建产物，不单独发布。
 */
export default defineConfig({
  plugins: [vue()],
  build: {
    lib: {
      entry: fileURLToPath(new URL("./src/index.ts", import.meta.url)),
      formats: ["es"],
      fileName: "barezen-ui",
    },
    rollupOptions: {
      external: ["vue"],
    },
  },
});
