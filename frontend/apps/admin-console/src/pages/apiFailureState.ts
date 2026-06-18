import { PlatformApiError, isForbiddenError } from "@barezen/shared-utils";

/**
 * 平台接口失败的展示状态。
 *
 * 服务状态这类接口只对平台管理员开放，403 要按权限不足解释，不能混进网络错误；
 * 其余错误保留后端返回的信息，避免把后端问题显示成断网。
 */
export interface ApiFailureState {
  forbidden: boolean;
  message: string;
}

const NETWORK_MESSAGE = "无法连接平台服务，请检查网络后重试";
const FORBIDDEN_MESSAGE = "当前账号未授予平台管理员角色";

export function toApiFailureState(error: unknown): ApiFailureState {
  if (isForbiddenError(error)) {
    return { forbidden: true, message: FORBIDDEN_MESSAGE };
  }
  if (error instanceof PlatformApiError) {
    return { forbidden: false, message: error.message };
  }
  return { forbidden: false, message: NETWORK_MESSAGE };
}