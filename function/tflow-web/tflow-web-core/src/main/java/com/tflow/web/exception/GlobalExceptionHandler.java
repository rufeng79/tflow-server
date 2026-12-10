package com.tflow.web.exception;

import com.tflow.function.common.struct.Result;
import com.tflow.function.common.zone.LocaleZoneContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;

import java.util.Locale;
import java.util.stream.Collectors;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    private final MessageSource messageSource;

    public GlobalExceptionHandler(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> handleValidationException(MethodArgumentNotValidException e) {
        Locale locale = LocaleZoneContext.getLocale();
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(error -> resolveMessage(error, locale))
                .collect(Collectors.joining(", "));
        return Result.error("VALIDATION_ERROR", message);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> handleConstraintViolationException(ConstraintViolationException e) {
        Locale locale = LocaleZoneContext.getLocale();
        String message = e.getConstraintViolations().stream()
                .map(violation -> resolveMessage(violation, locale))
                .collect(Collectors.joining(", "));
        return Result.error("VALIDATION_ERROR", message);
    }

    @ExceptionHandler(BizException.class)
    @ResponseStatus(HttpStatus.OK)
    public Result<Void> handleBizException(BizException e) {
        log.error("Biz Error: ", e);
        Locale locale = LocaleZoneContext.getLocale();
        String message = messageSource.getMessage(e.getErrorMessage(), null, e.getErrorMessage(), locale);
        // 优先使用 BizException 自带的 errorCode（如 "MFA-TYPE-INVALID"），
        // 单参构造（无 errorCode）时回退到 message。
        String code = e.getErrorCode() != null ? e.getErrorCode() : message;
        return Result.error(code, message, e.getShowType());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> handleIllegalArgumentException(IllegalArgumentException e) {
        return Result.error(resolveTemplate(e.getMessage(), LocaleZoneContext.getLocale() != null
                ? LocaleZoneContext.getLocale() : Locale.ENGLISH));
    }

    /**
     * JSON 反序列化失败（{@code @RequestBody} 解析错误）→ 400 而不是 500。
     * 例如枚举值未知、字段类型不匹配、必填字段缺失等。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<Void> handleHttpMessageNotReadable(HttpMessageNotReadableException e) {
        return Result.error("REQUEST_BODY_INVALID", e.getMostSpecificCause().getMessage());
    }

    /**
     * 方法级权限被拒绝（{@code @PreAuthorize} 评估为 false）→ 403 而不是 500/200。
     *
     * <p>Spring Security 6+ 在 method security 拒绝时抛出
     * {@link AuthorizationDeniedException}（继承 {@code AccessDeniedException}），
     * 通过 AOP 代理向上传播到 MVC 派发层，被本 advice 拦截。
     *
     * <p><b>为什么这里处理而不是配置 {@code AccessDeniedHandler}：</b>URL 层 deny
     * 走 {@code AccessDeniedHandler}（由 resource-server 的 {@code SecurityFilterChain}
     * 装配），但方法层 deny 走异常传播，必须在 {@code @RestControllerAdvice} 兜底。
     * 现状若不处理，会落到下方 {@code handleException(Exception)} → 500，掩盖权限不足语义。
     *
     * <p>记 {@code WARN} 而非 {@code ERROR}：权限不足是用户/角色问题，不是服务故障，
     * 不应污染告警。
     */
    @ExceptionHandler(AuthorizationDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public Result<Void> handleAuthorizationDeniedException(AuthorizationDeniedException e) {
        log.warn("Authorization denied: {}", e.getMessage());
        return Result.error("ACCESS_DENIED", e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public Result<Void> handleIllegalArgumentException(Exception e) {
        log.error("Internal Error: ", e);
        return Result.error(e.getMessage());
    }

    private String resolveMessage(FieldError error, Locale locale) {
        String message = error.getDefaultMessage();
        if (message == null || message.isEmpty()) {
            return messageSource.getMessage("validation.error", null, "Validation error", locale);
        }
        return resolveTemplate(message, locale);
    }

    private String resolveMessage(ConstraintViolation<?> violation, Locale locale) {
        String message = violation.getMessage();
        if (message == null || message.isEmpty()) {
            return messageSource.getMessage("validation.error", null, "Validation error", locale);
        }
        return resolveTemplate(message, locale);
    }

    /**
     * 统一解析校验消息。
     *
     * <p>消息 key 统一使用英文，支持 {@code {message.key}} / {@code message.key}
     * 两种写法；资源文件中按同一 key 提供英文与中文译文。key 不存在时返回原始消息，
     * 保证新增文案在翻译补齐前仍可正常展示。
     */
    private String resolveTemplate(String message, Locale locale) {
        String key = message;
        if (key.startsWith("{") && key.endsWith("}") && key.length() > 2) {
            key = key.substring(1, key.length() - 1);
        }
        return messageSource.getMessage(key, null, message, locale);
    }
}
