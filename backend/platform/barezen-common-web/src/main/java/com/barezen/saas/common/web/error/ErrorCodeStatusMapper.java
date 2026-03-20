package com.barezen.saas.common.web.error;

import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.core.error.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 把错误码映射为 HTTP 状态码。
 *
 * <p>只识别通用错误码；业务错误码默认按 500 处理，业务模块应使用通用错误码或在
 * 自己的异常处理器中显式扩展映射。</p>
 */
public final class ErrorCodeStatusMapper {

    private ErrorCodeStatusMapper() {
    }

    public static HttpStatus statusOf(ErrorCode errorCode) {
        if (errorCode instanceof CommonErrorCode common) {
            return switch (common) {
                case INVALID_ARGUMENT -> HttpStatus.BAD_REQUEST;
                case METHOD_NOT_ALLOWED -> HttpStatus.METHOD_NOT_ALLOWED;
                case UNSUPPORTED_MEDIA_TYPE -> HttpStatus.UNSUPPORTED_MEDIA_TYPE;
                case NOT_FOUND -> HttpStatus.NOT_FOUND;
                case CONFLICT -> HttpStatus.CONFLICT;
                case UNAUTHORIZED -> HttpStatus.UNAUTHORIZED;
                case FORBIDDEN -> HttpStatus.FORBIDDEN;
                case INTERNAL_ERROR -> HttpStatus.INTERNAL_SERVER_ERROR;
                case SERVICE_UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            };
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }
}
