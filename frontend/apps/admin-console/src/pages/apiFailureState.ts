import { PlatformApiError, isForbiddenError, isUpstreamFailure } from "@barezen/shared-utils";

/**
 * 平台接口失败的展示状态。
 *
 * 服务状态这类接口只对平台管理员开放，403 要按权限不足解释，不能混进网络错误；
 * 统一错误保留后端返回的信息；非统一错误响应说明网关或代理层故障，
 * 此时没有可读的业务信息，按服务不可用显示，不透出合成状态码。
 */
export interface ApiFailureState {
  forbidden: boolean;
  message: string;
}

const NETWORK_MESSAGE = "无法连接平台服务，请检查网络后重试";
const FORBIDDEN_MESSAGE = "当前账号未授予平台管理员角色";
const UNAVAILABLE_MESSAGE = "平台服务暂时不可用，请稍后重试";

export function toApiFailureState(error: unknown): ApiFailureState {
  if (isForbiddenError(error)) {
    return { forbidden: true, message: FORBIDDEN_MESSAGE };
  }
  if (isUpstreamFailure(error)) {
    return { forbidden: false, message: UNAVAILABLE_MESSAGE };
  }
  if (error instanceof PlatformApiError) {
    return { forbidden: false, message: error.message };
  }
  return { forbidden: false, message: NETWORK_MESSAGE };
}