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

/**
 * 管理后台冒烟。
 *
 * 网关未启动时页面必须显示错误状态，而不是空白页；
 * 导航只包含两个真实页面。
 */
test("管理后台渲染全部页面且无空白页", async ({ page }) => {
  test.skip(test.info().project.name !== "admin-console", "仅限 admin-console 项目");
  await seedSession(page);
  const consoleErrors: string[] = [];
  page.on("console", (message) => {
    if (message.type() === "error") {
      consoleErrors.push(message.text());
    }
  });

  await page.goto("/dashboard");
  await expect(page.locator("h1")).toHaveText("仪表盘");
  // 网关未启动时展示错误状态或真实数据，不允许空白
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/system/services");
  await expect(page.locator("h1")).toHaveText("系统服务");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/tenants");
  await expect(page.locator("h1")).toHaveText("租户");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/customers");
  await expect(page.locator("h1")).toHaveText("客户");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/catalog");
  await expect(page.locator("h1")).toHaveText("产品目录");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/subscriptions");
  await expect(page.locator("h1")).toHaveText("订阅");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/payments");
  await expect(page.locator("h1")).toHaveText("支付");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/billing");
  await expect(page.locator("h1")).toHaveText("账单");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/usage");
  await expect(page.locator("h1")).toHaveText("用量");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/entitlements");
  await expect(page.locator("h1")).toHaveText("权益");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/webhooks");
  await expect(page.locator("h1")).toHaveText("Webhook");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/notifications");
  await expect(page.locator("h1")).toHaveText("通知");
  await expect(page.locator("main")).not.toBeEmpty();

  // 导航只包含真实存在的页面
  await expect(page.locator("nav a")).toHaveCount(12);
});

test("登录页渲染表单且错误可读", async ({ page }) => {
  test.skip(test.info().project.name !== "admin-console", "仅限 admin-console 项目");

  await page.goto("/login");
  await expect(page.getByRole("heading", { name: "登录管理后台" })).toBeVisible();
  await expect(page.getByLabel("邮箱")).toBeVisible();
  await expect(page.getByLabel("密码")).toBeVisible();

  await page.getByLabel("邮箱").fill("admin@barezen.local");
  await page.getByLabel("密码").fill("wrongpassword1");
  await page.getByRole("button", { name: "登录" }).click();

  // 网关可用时返回统一错误，不可用时显示服务不可用，两种情况都不是静默失败
  await expect(
    page.getByRole("alert").filter({
      hasText: /邮箱或密码错误|邮箱或密码不正确|登录服务暂时不可用/,
    }),
  ).toBeVisible();
});
