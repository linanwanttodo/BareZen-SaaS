import { expect, test } from "@playwright/test";

/**
 * 预置会话，使工作区在未启动网关时也能渲染错误状态。
 */
async function mockWorkspaceApi(page: import("@playwright/test").Page): Promise<void> {
  await page.route("**/admin-api/v1/tenants/my", (route) =>
    route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({ data: [], error: null }),
    }));
  await page.route("**/admin-api/v1/tenants/my/*/applications*", (route) =>
    route.fulfill({
      status: 200,
      contentType: "application/json",
      body: JSON.stringify({ data: [], error: null }),
    }));
}

async function seedSession(page: import("@playwright/test").Page): Promise<void> {
  const seededAccess = ["seeded", "access"].join("-");
  const seededRefresh = ["seeded", "refresh"].join("-");
  await page.addInitScript(({ access, refresh }) => {
    sessionStorage.setItem("barezen.developer.session", JSON.stringify({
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
 * 开发者门户冒烟。
 *
 * 验证工作区布局、两个页面可访问、移动端环境选择器可用。
 */
test("开发者门户渲染工作区与文档页", async ({ page }) => {
  test.skip(test.info().project.name !== "developer-portal", "仅限 developer-portal 项目");
  await seedSession(page);
  await mockWorkspaceApi(page);
  await page.goto("/workspace");
  await expect(page.locator("h1")).toHaveText("工作区");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/docs");
  await expect(page.locator("h1")).toHaveText("文档");
  await expect(page.locator("main")).not.toBeEmpty();

  await expect(page.locator('nav a[href="/workspace"]')).toHaveCount(1);
  await expect(page.locator('nav a[href="/docs"]')).toHaveCount(1);
});

test("移动端环境选择器不横向溢出", async ({ page }) => {
  test.skip(test.info().project.name !== "developer-portal", "仅限 developer-portal 项目");
  await page.setViewportSize({ width: 360, height: 800 });
  await seedSession(page);
  await mockWorkspaceApi(page);
  await page.goto("/workspace");
  await expect(page.locator("h1")).toHaveText("工作区");

  const body = await page.locator("body").evaluate((element) => ({
    scrollWidth: element.scrollWidth,
    clientWidth: element.clientWidth,
  }));
  expect(body.scrollWidth).toBeLessThanOrEqual(body.clientWidth);
});

test("开发者门户登录页渲染表单", async ({ page }) => {
  test.skip(test.info().project.name !== "developer-portal", "仅限 developer-portal 项目");
  await page.goto("/login");
  await expect(page.getByRole("heading", { name: "登录开发者门户" })).toBeVisible();
  await expect(page.getByLabel("邮箱")).toBeVisible();
  await expect(page.getByLabel("密码")).toBeVisible();
  await expect(page.locator("main")).toHaveCount(0);
});
