import { afterEach, describe, expect, it, vi } from "vitest";
import { requestPlatformApiPage } from "../src";

describe("requestPlatformApiPage", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("reads pagination from response headers", async () => {
    const fetchMock = vi.fn(async () => new Response(JSON.stringify({
      data: [{ id: "1" }, { id: "2" }],
      error: null,
    }), {
      status: 200,
      headers: {
        "Content-Type": "application/json",
        "X-Total-Count": "42",
        "X-Page": "1",
        "X-Page-Size": "20",
      },
    }));
    vi.stubGlobal("fetch", fetchMock);

    const result = await requestPlatformApiPage<{ id: string }>(
      "http://127.0.0.1:8080",
      "/admin-api/v1/customers?page=1&size=20",
    );

    expect(result.items).toEqual([{ id: "1" }, { id: "2" }]);
    expect(result.total).toBe(42);
    expect(result.page).toBe(1);
    expect(result.pageSize).toBe(20);
  });

  it("returns null totals when headers are missing", async () => {
    const fetchMock = vi.fn(async () => new Response(JSON.stringify({
      data: [{ id: "1" }],
      error: null,
    }), { status: 200, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    const result = await requestPlatformApiPage<{ id: string }>(
      "http://127.0.0.1:8080",
      "/admin-api/v1/customers",
    );

    expect(result.items).toEqual([{ id: "1" }]);
    expect(result.total).toBeNull();
    expect(result.page).toBeNull();
    expect(result.pageSize).toBeNull();
  });

  it("propagates unified error for non-2xx payload", async () => {
    const fetchMock = vi.fn(async () => new Response(JSON.stringify({
      data: null,
      error: {
        code: "COMMON_FORBIDDEN",
        message: "权限不足",
        traceId: null,
        timestamp: "2026-11-29T00:00:00Z",
        details: {},
      },
    }), { status: 403, headers: { "Content-Type": "application/json" } }));
    vi.stubGlobal("fetch", fetchMock);

    await expect(requestPlatformApiPage("http://127.0.0.1:8080", "/x"))
      .rejects.toMatchObject({ code: "COMMON_FORBIDDEN", status: 403 });
  });
});
