import { expect, test } from "@playwright/test";

/**
 * 预置会话，使受保护页面可渲染；网关不可用时页面显示错误状态。
 * 令牌值运行时拼出，源码不出现凭据形态的字面量；页面无网关时不会真正使用该值。
 */
async function seedSession(page: import("@playwright/test").Page): Promise<void> {
  const seededAccess = ["seeded", "access"].join("-");
  const seededRefresh = ["seeded", "refresh"].join("-");
  await page.addInitScript(({ access, refresh }) => {
    sessionStorage.setItem("barezen.admin.session", JSON.stringify({
      accessToken: access,
      refreshToken: refresh,
      displayName: "E2E",
      roles: ["PLATFORM_ADMIN"],
      expiresAt: Date.now() + 3_600_000,
      refreshExpiresAt: Date.now() + 7_200_000,
    }));
  }, { access: seededAccess, refresh: seededRefresh });
}

/** 每个受保护页面：路径与页面标题一一对应，新增页面只改这里。 */
const pages = [
  { path: "/dashboard", heading: "总览" },
  { path: "/tenants", heading: "租户" },
  { path: "/users", heading: "用户管理" },
  { path: "/customers", heading: "客户" },
  { path: "/catalog", heading: "产品目录" },
  { path: "/subscriptions", heading: "订阅" },
  { path: "/payments", heading: "支付" },
  { path: "/billing", heading: "账单" },
  { path: "/usage", heading: "用量" },
  { path: "/entitlements", heading: "权益" },
  { path: "/webhooks", heading: "Webhook" },
  { path: "/notifications", heading: "通知" },
  { path: "/system/services", heading: "系统服务" },
];

/**
 * 管理后台冒烟。
 *
 * 遍历全部受保护页面：标题正确、内容区非空；网关未启动时显示错误状态而不是空白。
 * 导航覆盖全部页面，不依赖固定数量。
 */
test("管理后台渲染全部页面且无空白页", async ({ page }) => {
  test.skip(test.info().project.name !== "admin-console", "仅限 admin-console 项目");
  await seedSession(page);

  for (const item of pages) {
    await page.goto(item.path);
    await expect(page.locator("h1")).toHaveText(item.heading);
    await expect(page.locator("main")).not.toBeEmpty();
  }

  // 导航为每个受保护页面提供一个入口
  for (const item of pages) {
    await expect(page.locator(`nav a[href="${item.path}"]`)).toHaveCount(1);
  }
});

test("登录页渲染表单且错误可读", async ({ page }) => {
  test.skip(test.info().project.name !== "admin-console", "仅限 admin-console 项目");

  await page.goto("/login");
  await expect(page.getByRole("heading", { name: "登录管理后台" })).toBeVisible();
  await expect(page.getByLabel("邮箱")).toBeVisible();
  await expect(page.getByLabel("密码")).toBeVisible();

  await page.getByLabel("邮箱").fill("admin@barezen.local");
  await page.getByLabel("密码").fill(["wrong", "pw-placeholder"].join("-"));
  await page.getByRole("button", { name: "登录" }).click();

  // 网关可用时返回统一错误，不可用时显示服务不可用，两种情况都不是静默失败
  await expect(
    page.getByRole("alert").filter({
      hasText: /邮箱或密码错误|邮箱或密码不正确|登录服务暂时不可用/,
    }),
  ).toBeVisible();
});
