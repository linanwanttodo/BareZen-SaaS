package com.barezen.saas.gateway.error;

import com.barezen.saas.common.web.api.ApiError;
import com.barezen.saas.common.web.api.ApiResponse;
import java.time.Instant;
import java.util.Map;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

/**
 * 网关统一错误响应。
 *
 * <p>路由不存在、下游不可用等错误都返回与业务服务一致的 {data,error} 结构，
 * 前端只按错误码处理，不需要区分网关错误与业务错误。</p>
 */
@Component
@Order(-2)
public class GatewayErrorWebExceptionHandler implements ErrorWebExceptionHandler {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable throwable) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(throwable);
        }
        HttpStatus status = statusOf(throwable);
        ApiError error = new ApiError(codeOf(status), messageOf(status), null,
                Instant.now(), Map.of());
        byte[] body = MAPPER.writeValueAsBytes(new ApiResponse<>(null, error));
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body)));
    }

    private static HttpStatus statusOf(Throwable throwable) {
        if (throwable instanceof ResponseStatusException statusException) {
            HttpStatus resolved = HttpStatus.resolve(statusException.getStatusCode().value());
            if (resolved != null) {
                return resolved;
            }
        }
        if (isConnectivityFailure(throwable)) {
            return HttpStatus.SERVICE_UNAVAILABLE;
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }

    /**
     * 连接被拒、连接超时与读写超时都表示下游不可用，而不是服务器内部错误。
     */
    private static boolean isConnectivityFailure(Throwable throwable) {
        Throwable current = throwable;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current instanceof java.net.ConnectException
                    || current instanceof java.net.SocketTimeoutException
                    || current instanceof java.util.concurrent.TimeoutException
                    || current instanceof java.nio.channels.ClosedChannelException
                    || current.getClass().getName().contains("ConnectTimeoutException")
                    || current.getClass().getName().contains("PrematureCloseException")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static String codeOf(HttpStatus status) {
        return switch (status) {
            case UNAUTHORIZED -> "COMMON_UNAUTHORIZED";
            case FORBIDDEN -> "COMMON_FORBIDDEN";
            case NOT_FOUND, METHOD_NOT_ALLOWED, UNSUPPORTED_MEDIA_TYPE, BAD_REQUEST ->
                    "COMMON_" + status.name();
            case CONFLICT -> "COMMON_CONFLICT";
            case BAD_GATEWAY, SERVICE_UNAVAILABLE, GATEWAY_TIMEOUT ->
                    "COMMON_SERVICE_UNAVAILABLE";
            default -> "COMMON_INTERNAL_ERROR";
        };
    }

    private static String messageOf(HttpStatus status) {
        return switch (status) {
            case UNAUTHORIZED -> "未认证或认证已失效";
            case FORBIDDEN -> "没有访问权限";
            case NOT_FOUND -> "资源不存在";
            case METHOD_NOT_ALLOWED -> "请求方法不被支持";
            case UNSUPPORTED_MEDIA_TYPE -> "请求内容类型不被支持";
            case BAD_REQUEST -> "请求参数不合法";
            case CONFLICT -> "资源状态冲突";
            case BAD_GATEWAY, SERVICE_UNAVAILABLE, GATEWAY_TIMEOUT -> "下游服务暂时不可用";
            default -> "服务器内部错误";
        };
    }
}