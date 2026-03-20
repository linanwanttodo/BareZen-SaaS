import { afterEach, describe, expect, it, vi } from "vitest";
import { getCheckoutSession, payCheckoutSession } from "../src/index";

const sessionPayload = {
  sessionId: "6f1c4a1e-0000-4000-8000-000000000001",
  status: "OPEN",
  expiresAt: "2026-11-28T00:30:00Z",
  customerEmail: "buyer@example.com",
  productName: "专业版产品",
  planName: "专业版月付",
  amount: 9900,
  currency: "CNY",
  billingInterval: "MONTH",
  intervalCount: 1,
  successUrl: "https://example.com/success",
  cancelUrl: "https://example.com/cancel",
  subscriptionId: null,
  completedAt: null,
};

describe("getCheckoutSession", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("calls the public checkout path and unwraps display data", async () => {
    const fetchMock = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ data: sessionPayload, error: null }),
    }));
    vi.stubGlobal("fetch", fetchMock);

    const result = await getCheckoutSession(
      "http://127.0.0.1:8080",
      sessionPayload.sessionId,
    );

    expect(result.productName).toBe("专业版产品");
    expect(result.amount).toBe(9900);
    expect(result.currency).toBe("CNY");
    expect(fetchMock).toHaveBeenCalledWith(
      `http://127.0.0.1:8080/platform-api/v1/checkout/sessions/${sessionPayload.sessionId}`,
      expect.objectContaining({ headers: expect.any(Headers) }),
    );
  });

  it("throws the unified error for an expired session", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: false,
        status: 409,
        json: async () => ({
          data: null,
          error: {
            code: "COMMON_CONFLICT",
            message: "结账会话已过期",
            traceId: null,
            timestamp: "2026-11-28T00:00:00Z",
            details: { status: "结账会话已过期" },
          },
        }),
      })),
    );

    await expect(
      getCheckoutSession("http://127.0.0.1:8080", sessionPayload.sessionId),
    ).rejects.toMatchObject({ code: "COMMON_CONFLICT" });
  });

  it("throws when the service is unavailable", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: false,
        status: 503,
        json: async () => ({
          data: null,
          error: {
            code: "COMMON_SERVICE_UNAVAILABLE",
            message: "依赖服务暂时不可用",
            traceId: null,
            timestamp: "2026-11-28T00:00:00Z",
            details: { service: "目录服务" },
          },
        }),
      })),
    );

    await expect(
      getCheckoutSession("http://127.0.0.1:8080", sessionPayload.sessionId),
    ).rejects.toMatchObject({ code: "COMMON_SERVICE_UNAVAILABLE" });
  });
});

describe("payCheckoutSession", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("posts to the pay path and returns the subscription result", async () => {
    const fetchMock = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({
        data: {
          subscriptionId: "8a2b3c4d-0000-4000-8000-000000000002",
          status: "ACTIVE",
          successUrl: "https://example.com/success",
        },
        error: null,
      }),
    }));
    vi.stubGlobal("fetch", fetchMock);

    const result = await payCheckoutSession(
      "http://127.0.0.1:8080",
      sessionPayload.sessionId,
      "provider-123",
    );

    expect(result.status).toBe("ACTIVE");
    expect(result.successUrl).toBe("https://example.com/success");
    expect(fetchMock).toHaveBeenCalledWith(
      `http://127.0.0.1:8080/platform-api/v1/checkout/sessions/${sessionPayload.sessionId}/pay`,
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ providerReference: "provider-123" }),
      }),
    );
  });

  it("sends an empty body when no provider reference is given", async () => {
    const fetchMock = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({
        data: { subscriptionId: "id", status: "ACTIVE", successUrl: null },
        error: null,
      }),
    }));
    vi.stubGlobal("fetch", fetchMock);

    await payCheckoutSession("http://127.0.0.1:8080", sessionPayload.sessionId);

    const calls = fetchMock.mock.calls as unknown as Array<[string, RequestInit]>;
    expect(calls[0][1].body).toBe("{}");
  });
});