import { afterEach, describe, expect, it, vi } from "vitest";
import {
  PlatformApiError,
  isForbiddenError,
  isUpstreamFailure,
  requestPlatformApi,
} from "../src/index";

/**
 * 403 与网络错误必须区分开：只有权限不足才按权限不足展示。
 */
describe("isForbiddenError", () => {
  it("treats an HTTP 403 as forbidden", () => {
    expect(isForbiddenError(new PlatformApiError({
      code: "COMMON_FORBIDDEN",
      message: "需要平台管理员权限",
      traceId: null,
      timestamp: "2026-11-29T00:00:00Z",
      details: null,
    }, 403))).toBe(true);
  });

  it("treats the unified forbidden code as forbidden", () => {
    expect(isForbiddenError(new PlatformApiError({
      code: "COMMON_FORBIDDEN",
      message: "没有访问权限",
      traceId: null,
      timestamp: "2026-11-29T00:00:00Z",
      details: null,
    }, 200))).toBe(true);
  });

  it("does not treat other statuses or other errors as forbidden", () => {
    expect(isForbiddenError(new PlatformApiError({
      code: "COMMON_UPSTREAM_ERROR",
      message: "请求失败: HTTP 503",
      traceId: null,
      timestamp: "2026-11-29T00:00:00Z",
      details: null,
    }, 503))).toBe(false);
    expect(isForbiddenError(new TypeError("Failed to fetch"))).toBe(false);
    expect(isForbiddenError(new Error("响应缺少数据"))).toBe(false);
  });
});

describe("isUpstreamFailure", () => {
  it("treats a non-unified error response as an upstream failure", () => {
    expect(isUpstreamFailure(new PlatformApiError({
      code: "COMMON_UPSTREAM_ERROR",
      message: "请求失败: HTTP 502",
      traceId: null,
      timestamp: "2026-11-29T00:00:00Z",
      details: null,
    }, 502))).toBe(true);
  });

  it("does not treat unified errors or local errors as upstream failures", () => {
    expect(isUpstreamFailure(new PlatformApiError({
      code: "COMMON_SERVICE_UNAVAILABLE",
      message: "依赖服务不可用",
      traceId: null,
      timestamp: "2026-11-29T00:00:00Z",
      details: null,
    }, 503))).toBe(false);
    expect(isUpstreamFailure(new TypeError("Failed to fetch"))).toBe(false);
  });
});

describe("requestPlatformApi error status", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("carries the HTTP status on a unified error payload", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: false,
        status: 403,
        json: async () => ({
          data: null,
          error: {
            code: "COMMON_FORBIDDEN",
            message: "需要平台管理员权限",
            traceId: null,
            timestamp: "2026-11-29T00:00:00Z",
            details: {},
          },
        }),
      })),
    );

    const error = await requestPlatformApi("http://127.0.0.1:8080", "/path")
      .catch((caught) => caught);

    expect(error).toBeInstanceOf(PlatformApiError);
    expect(isForbiddenError(error)).toBe(true);
    expect((error as PlatformApiError).message).toBe("需要平台管理员权限");
  });

  it("carries the HTTP status when the body has no unified error", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({ ok: false, status: 403, json: async () => ({}) })),
    );

    const error = await requestPlatformApi("http://127.0.0.1:8080", "/path")
      .catch((caught) => caught);

    expect(isForbiddenError(error)).toBe(true);
    expect((error as PlatformApiError).status).toBe(403);
  });
});