import { defineConfig } from "vitepress";
import { fileURLToPath, URL } from "node:url";

/**
 * 文档站配置。
 *
 * 只描述已存在的平台端点与架构，不编写未实现业务的文档。
 */
export default defineConfig({
  lang: "zh-CN",
  srcDir: "docs",
  appearance: false,
  vite: {
    publicDir: fileURLToPath(new URL("../public", import.meta.url)),
  },
  title: "BareZen-SaaS 文档",
  description: "订阅、计费、支付与权益管理平台",
  head: [
    ["link", { rel: "icon", type: "image/png", href: "/favicon.png" }],
    ["style", {}, ".aside-curtain { background: none !important; }"],
  ],
  themeConfig: {
    nav: [
      { text: "概览", link: "/" },
      { text: "快速开始", link: "/quickstart" },
      { text: "架构", link: "/architecture" },
      { text: "API 参考", link: "/api-reference" },
    ],
    sidebar: [
      {
        text: "开始",
        items: [
          { text: "概览", link: "/" },
          { text: "快速开始", link: "/quickstart" },
          { text: "架构", link: "/architecture" },
        ],
      },
      {
        text: "API",
        items: [
          { text: "平台 API 参考", link: "/api-reference" },
        ],
      },
    ],
  },
});
