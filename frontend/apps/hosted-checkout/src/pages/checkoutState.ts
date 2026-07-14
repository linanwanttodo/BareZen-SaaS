import { PlatformApiError, isUpstreamFailure } from "@barezen/shared-utils";

/**
 * 结账页加载状态机。
 *
 * 把会话状态与加载失败映射成页面状态与提示文案，
 * 从组件里抽出便于单测覆盖每个分支。
 */
export type CheckoutPageState =
  | "loading"
  | "ready"
  | "expired"
  | "invalid"
  | "completed"
  | "error";

/**
 * 会话状态到页面状态：OPEN 可支付，COMPLETED 已完成，其余按已过期处理。
 */
export function resolveSessionPageState(status: string): CheckoutPageState {
  if (status === "OPEN") {
    return "ready";
  }
  if (status === "COMPLETED") {
    return "completed";
  }
  return "expired";
}

/**
 * 会话加载失败映射：404 无效、409 已过期、依赖故障与非统一错误响应用固定文案，
 * 其余透出后端返回的信息，网络错误用通用提示。
 */
export function mapSessionLoadError(error: unknown): {
  pageState: CheckoutPageState;
  message: string;
} {
  if (error instanceof PlatformApiError) {
    if (error.code === "COMMON_NOT_FOUND") {
      return { pageState: "invalid", message: "" };
    }
    if (error.code === "COMMON_CONFLICT") {
      return { pageState: "expired", message: error.message };
    }
    return {
      pageState: "error",
      message: error.code === "COMMON_SERVICE_UNAVAILABLE" || isUpstreamFailure(error)
        ? "结账依赖服务暂时不可用，请稍后重试。"
        : error.message,
    };
  }
  return { pageState: "error", message: "结账会话加载失败，请稍后重试。" };
}
