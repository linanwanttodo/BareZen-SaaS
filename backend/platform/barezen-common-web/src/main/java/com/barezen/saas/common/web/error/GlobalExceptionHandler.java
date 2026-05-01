package com.barezen.saas.common.web.error;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.MdcKeys;
import com.barezen.saas.common.web.api.ApiError;
import com.barezen.saas.common.web.api.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.UnsatisfiedServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 统一异常处理。
 *
 * <p>业务异常返回稳定错误码与安全详情；参数校验异常返回字段级详情；
 * 未知异常只写服务端日志，响应中不出现异常类型、SQL、堆栈或内部地址。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BareZenException.class)
    public ResponseEntity<ApiResponse<Void>> handleBareZenException(BareZenException exception) {
        ApiError error = new ApiError(
                exception.errorCode().code(),
                exception.getMessage(),
                currentTraceId(),
                Instant.now(),
                exception.details());
        return ResponseEntity.status(ErrorCodeStatusMapper.statusOf(exception.errorCode()))
                .body(ApiResponse.failure(error));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodArgumentNotValid(
            MethodArgumentNotValidException exception) {
        Map<String, String> details = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors().forEach(fieldError ->
                details.putIfAbsent(fieldError.getField(),
                        fieldError.getDefaultMessage() == null ? "参数不合法" : fieldError.getDefaultMessage()));
        return invalidArgument(details);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleConstraintViolation(
            ConstraintViolationException exception) {
        Map<String, String> details = new LinkedHashMap<>();
        exception.getConstraintViolations().forEach(violation ->
                details.putIfAbsent(violation.getPropertyPath().toString(), violation.getMessage()));
        return invalidArgument(details);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFound(NoResourceFoundException exception) {
        ApiError error = new ApiError(
                CommonErrorCode.NOT_FOUND.code(),
                CommonErrorCode.NOT_FOUND.defaultMessage(),
                currentTraceId(),
                Instant.now(),
                Map.of());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiResponse.failure(error));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMethodNotSupported(
            HttpRequestMethodNotSupportedException exception) {
        return failure(HttpStatus.METHOD_NOT_ALLOWED, CommonErrorCode.METHOD_NOT_ALLOWED);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> handleMediaTypeNotSupported(
            HttpMediaTypeNotSupportedException exception) {
        return failure(HttpStatus.UNSUPPORTED_MEDIA_TYPE, CommonErrorCode.UNSUPPORTED_MEDIA_TYPE);
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            UnsatisfiedServletRequestParameterException.class
    })
    public ResponseEntity<ApiResponse<Void>> handleMalformedRequest(Exception exception) {
        return failure(HttpStatus.BAD_REQUEST, CommonErrorCode.INVALID_ARGUMENT);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnknownException(Exception exception) {
        // 未知异常只记录在服务端日志，客户端只看到通用错误
        log.error("未处理异常", exception);
        ApiError error = new ApiError(
                CommonErrorCode.INTERNAL_ERROR.code(),
                CommonErrorCode.INTERNAL_ERROR.defaultMessage(),
                currentTraceId(),
                Instant.now(),
                Map.of());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.failure(error));
    }

    private static ResponseEntity<ApiResponse<Void>> invalidArgument(Map<String, String> details) {
        ApiError error = new ApiError(
                CommonErrorCode.INVALID_ARGUMENT.code(),
                CommonErrorCode.INVALID_ARGUMENT.defaultMessage(),
                currentTraceId(),
                Instant.now(),
                details);
        return ResponseEntity.badRequest().body(ApiResponse.failure(error));
    }

    private static ResponseEntity<ApiResponse<Void>> failure(HttpStatus status, CommonErrorCode code) {
        ApiError error = new ApiError(
                code.code(),
                code.defaultMessage(),
                currentTraceId(),
                Instant.now(),
                Map.of());
        return ResponseEntity.status(status).body(ApiResponse.failure(error));
    }

    private static String currentTraceId() {
        String traceId = MDC.get(MdcKeys.TRACE_ID);
        return traceId == null || traceId.isBlank() ? null : traceId;
    }
}
