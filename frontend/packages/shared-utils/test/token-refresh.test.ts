import { afterEach, describe, expect, it, vi } from "vitest";
import {
  requestPlatformApi,
  setAccessTokenProvider,
  setUnauthorizedHandler,
  setUnauthorizedRefresher,
} from "../src/index";

describe("401 refresh retry", () => {
  afterEach(() => {
    setAccessTokenProvider(null);
    setUnauthorizedRefresher(null);
    setUnauthorizedHandler(null);
    vi.unstubAllGlobals();
  });

  it("retries the original request with the refreshed access token", async () => {
    let currentToken = "old-token";
    let unauthorizedHandled = 0;
    setAccessTokenProvider(() => currentToken);
    setUnauthorizedRefresher(async () => {
      currentToken = "new-token";
      return true;
    });
    setUnauthorizedHandler(() => {
      unauthorizedHandled += 1;
    });
    const seenAuthorization: string[] = [];
    vi.stubGlobal("fetch", vi.fn(async (_url: string, init: RequestInit) => {
      const headers = new Headers(init.headers);
      seenAuthorization.push(headers.get("Authorization") ?? "");
      if (seenAuthorization.length === 1) {
        return new Response(JSON.stringify({
          data: null,
          error: {
            code: "COMMON_UNAUTHORIZED",
            message: "认证已失效",
            traceId: null,
            timestamp: "2026-12-22T00:00:00Z",
            details: null,
          },
        }), { status: 401, headers: { "Content-Type": "application/json" } });
      }
      return new Response(JSON.stringify({ data: { ok: true }, error: null }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      });
    }));

    const result = await requestPlatformApi<{ ok: boolean }>(
      "http://127.0.0.1:8080",
      "/admin-api/v1/tenants",
      { headers: { Authorization: "Bearer old-token" } },
    );

    expect(result).toEqual({ ok: true });
    expect(seenAuthorization).toEqual(["Bearer old-token", "Bearer new-token"]);
    expect(unauthorizedHandled).toBe(0);
  });
});
