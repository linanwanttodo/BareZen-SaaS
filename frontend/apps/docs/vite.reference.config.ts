import { defineConfig } from "vite";
import { fileURLToPath, URL } from "node:url";

/**
 * API 参考页构建。
 *
 * 独立的静态页：使用本地 Scalar 依赖渲染 OpenAPI，产物输出到
 * VitePress 的 dist/reference 子目录，与文档站一起部署。
 * OpenAPI 文件通过 publicDir 复制，不依赖远程 CDN。
 */
export default defineConfig({
  root: "reference",
  base: "/reference/",
  publicDir: fileURLToPath(new URL("./openapi", import.meta.url)),
  build: {
    outDir: "../.vitepress/dist/reference",
    emptyOutDir: true,
  },
});