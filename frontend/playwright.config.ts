import { defineConfig, devices } from "@playwright/test";

/**
 * 前端冒烟测试配置。
 *
 * 每个应用由各自的 preview 服务提供静态产物；测试只验证页面可访问、
 * 关键标题存在、无空白页与控制台错误。
 */
export default defineConfig({
  testDir: "./tests/e2e",
  timeout: 30_000,
  fullyParallel: false,
  reporter: [["list"]],
  use: {
    trace: "off",
    screenshot: "off",
  },
  projects: [
    {
      name: "admin-console",
      use: { ...devices["Desktop Chrome"], baseURL: "http://127.0.0.1:5130" },
    },
    {
      name: "developer-portal",
      use: { ...devices["Desktop Chrome"], baseURL: "http://127.0.0.1:5131" },
    },
    {
      name: "hosted-checkout",
      use: { ...devices["Desktop Chrome"], baseURL: "http://127.0.0.1:5132" },
    },
  ],
  webServer: [
    {
      command: "pnpm --filter @barezen/admin-console preview",
      url: "http://127.0.0.1:5130",
      reuseExistingServer: false,
      timeout: 60_000,
    },
    {
      command: "pnpm --filter @barezen/developer-portal preview",
      url: "http://127.0.0.1:5131",
      reuseExistingServer: false,
      timeout: 60_000,
    },
    {
      command: "pnpm --filter @barezen/hosted-checkout preview",
      url: "http://127.0.0.1:5132",
      reuseExistingServer: false,
      timeout: 60_000,
    },
  ],
});
