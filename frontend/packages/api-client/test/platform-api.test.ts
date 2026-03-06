import { afterEach, describe, expect, it, vi } from "vitest";
import { getPlatformEnvironment } from "../src/index";

/**
 * 验证统一响应解包与错误处理：端点失败必须抛出错误，而不是返回假数据。
 */
describe("getPlatformEnvironment", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("unwraps data from the unified response", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: true,
        json: async () => ({
          data: {
            environment: "dev",
            apiBase: "http://127.0.0.1:8080",
            docsUrl: "http://127.0.0.1:5176",
          },
          error: null,
        }),
      })),
    );

    const result = await getPlatformEnvironment("http://127.0.0.1:8080");

    expect(result.environment).toBe("dev");
    expect(result.docsUrl).toBe("http://127.0.0.1:5176");
  });

  it("throws when the endpoint returns an error payload", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: true,
        json: async () => ({
          data: null,
          error: {
            code: "COMMON_FORBIDDEN",
            message: "没有访问权限",
            traceId: null,
            timestamp: "2026-11-27T00:00:00Z",
            details: {},
          },
        }),
      })),
    );

    await expect(getPlatformEnvironment("http://127.0.0.1:8080")).rejects.toThrow(
      "没有访问权限",
    );
  });

  it("throws on non-2xx responses", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({ ok: false, status: 503, json: async () => ({}) })),
    );

    await expect(getPlatformEnvironment("http://127.0.0.1:8080")).rejects.toThrow(
      "HTTP 503",
    );
  });
});
