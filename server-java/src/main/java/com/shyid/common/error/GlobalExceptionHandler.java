package com.shyid.common.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> handleApi(ApiException exception, HttpServletRequest request) {
        return response(exception.getStatus(), exception.getCode(), exception.getMessage(), request);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException exception,
                                              HttpServletRequest request) {
        FieldError first = exception.getBindingResult().getFieldErrors().stream().findFirst().orElse(null);
        String message = first == null ? "请求参数不正确" : first.getDefaultMessage();
        return response(HttpStatus.BAD_REQUEST, "validation_failed", message, request);
    }

    @ExceptionHandler({BadCredentialsException.class, DisabledException.class})
    ResponseEntity<ApiError> handleBadCredentials(Exception exception, HttpServletRequest request) {
        return response(HttpStatus.UNAUTHORIZED, "invalid_credentials",
                "用户名或密码不正确", request);
    }

    @ExceptionHandler(LockedException.class)
    ResponseEntity<ApiError> handleLocked(LockedException exception, HttpServletRequest request) {
        return response(HttpStatus.TOO_MANY_REQUESTS, "too_many_attempts",
                "尝试次数过多，请 15 分钟后再试", request);
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<ApiError> handleDuplicate(DuplicateKeyException exception, HttpServletRequest request) {
        return response(HttpStatus.CONFLICT, "conflict", "该值已被占用", request);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> handleUnexpected(Exception exception, HttpServletRequest request) {
        String requestId = requestId(request);
        log.error("Unhandled request failure requestId={}", requestId, exception);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error",
                "服务器开小差了，请稍后再试", request);
    }

    private ResponseEntity<ApiError> response(HttpStatus status, String code, String message,
                                              HttpServletRequest request) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new ApiError(code, message, requestId(request)));
    }

    private String requestId(HttpServletRequest request) {
        Object value = request.getAttribute("shyid.requestId");
        return value instanceof String requestId ? requestId : UUID.randomUUID().toString();
    }
}
