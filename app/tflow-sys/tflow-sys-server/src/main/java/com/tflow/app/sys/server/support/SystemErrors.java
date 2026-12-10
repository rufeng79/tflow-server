package com.tflow.app.sys.server.support;

import com.tflow.web.exception.BizException;

/**
 * 新版「系统管理」模块的业务错误。
 *
 * <p>errorCode 沿用 docs/API.md §16.0 约定的 {@code {实体}-{状态码}} 形式
 * （如 {@code DEPT-409}）；showType 固定 {@code 2}（前端弹 error toast），
 * 与文档里的错误响应示例一致。
 */
public final class SystemErrors {

    /**
     * 前端 {@code ErrorShowType.ERROR_MESSAGE} —— 弹错误提示
     */
    public static final int ERROR_MESSAGE = 2;

    private SystemErrors() {
    }

    /**
     * 构造一个业务错误
     *
     * @param errorCode  错误码，如 {@code DEPT-409}
     * @param messageKey i18n key，取不到时原样返回
     */
    public static BizException of(String errorCode, String messageKey) {
        return new BizException(errorCode, messageKey, ERROR_MESSAGE);
    }

    /**
     * 条件不成立时抛出业务错误
     */
    public static void require(boolean expression, String errorCode, String messageKey) {
        if (!expression) {
            throw of(errorCode, messageKey);
        }
    }

    /**
     * 必填校验：空白字符串同样视为未填
     */
    public static void requireText(String value, String errorCode, String messageKey) {
        require(value != null && !value.trim().isEmpty(), errorCode, messageKey);
    }

    /**
     * 长度上限校验。
     *
     * <p>列宽超限时 MySQL 严格模式会直接报错（500），这里提前拦下来，
     * 让调用方拿到和文档一致的业务错误码。
     */
    public static void requireMaxLength(String value, int max, String errorCode, String messageKey) {
        require(value == null || value.length() <= max, errorCode, messageKey);
    }
}
