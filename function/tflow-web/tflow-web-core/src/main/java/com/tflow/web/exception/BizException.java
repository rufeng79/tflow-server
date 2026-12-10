package com.tflow.web.exception;

import lombok.Getter;

@Getter
public class BizException extends RuntimeException {

    private String errorCode;
    private final String errorMessage;
    /**
     * 前端错误展示方式（对应前端 {@code ErrorShowType}）。
     * 为 {@code null} 时响应体不带该字段，前端走默认分支。
     */
    private final Integer showType;

    public BizException(String errorMessage) {
        super(errorMessage);
        this.errorMessage = errorMessage;
        this.showType = null;
    }

    public BizException(String errorCode, String errorMessage) {
        super(errorMessage);
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.showType = null;
    }

    public BizException(String errorCode, String errorMessage, Integer showType) {
        super(errorMessage);
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.showType = showType;
    }
}
