package com.tflow.function.common.struct;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.io.Serializable;

/**
 * 统一 API 响应结构
 *
 * @param <T> data 字段的类型
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Result<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 请求是否成功
     */
    private boolean success;

    /**
     * 响应数据
     */
    private T data;

    /**
     * 错误码，非成功响应时填充
     */
    private String errorCode;

    /**
     * 错误信息，展示给用户
     */
    private String errorMessage;

    /**
     * 错误展示方式，供前端决定怎么提示。
     *
     * <p>取值与前端 {@code ErrorShowType} 一一对应：
     * {@code 0} 静默 / {@code 1} 警告 / {@code 2} 错误提示 / {@code 3} 通知 / {@code 9} 跳转登录页。
     * 为 {@code null} 时前端走默认分支（错误提示）。
     */
    private Integer showType;

    public Result() {
    }

    public Result(boolean success, T data, String errorCode, String errorMessage) {
        this.success = success;
        this.data = data;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    public Result(boolean success, T data, String errorCode, String errorMessage, Integer showType) {
        this.success = success;
        this.data = data;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.showType = showType;
    }

    // ==================== 静态工厂方法 ====================

    /**
     * 构建成功响应
     */
    public static <T> Result<T> ok() {
        return new Result<>(true, null, null, null);
    }

    /**
     * 构建成功响应，带数据
     */
    public static <T> Result<T> ok(T data) {
        return new Result<>(true, data, null, null);
    }

    /**
     * 构建错误响应
     */
    public static <T> Result<T> error() {
        return new Result<>(false, null, null, null);
    }


    public static <T> Result<T> error(String errorMessage) {
        return new Result<>(false, null, null, errorMessage);
    }

    /**
     * 构建错误响应
     */
    public static <T> Result<T> error(String errorCode, String errorMessage) {
        return new Result<>(false, null, errorCode, errorMessage);
    }

    /**
     * 构建错误响应，带展示方式
     */
    public static <T> Result<T> error(String errorCode, String errorMessage, Integer showType) {
        return new Result<>(false, null, errorCode, errorMessage, showType);
    }

    // ==================== Builder ====================

    public static <T> Builder<T> builder() {
        return new Builder<>();
    }

    public static <T> Builder<T> builder(Result<T> copy) {
        return new Builder<T>().success(copy.success).data(copy.data).errorCode(copy.errorCode)
                .errorMessage(copy.errorMessage);
    }

    public static class Builder<T> {

        private boolean success;

        private T data;

        private String errorCode;

        private String errorMessage;

        private Integer showType;

        public Builder<T> success(boolean success) {
            this.success = success;
            return this;
        }

        public Builder<T> data(T data) {
            this.data = data;
            return this;
        }

        public Builder<T> errorCode(String errorCode) {
            this.errorCode = errorCode;
            return this;
        }

        public Builder<T> errorMessage(String errorMessage) {
            this.errorMessage = errorMessage;
            return this;
        }

        public Builder<T> showType(Integer showType) {
            this.showType = showType;
            return this;
        }

        public Result<T> build() {
            return new Result<>(success, data, errorCode, errorMessage, showType);
        }
    }

    // ==================== Getters & Setters ====================

    public boolean isSuccess() {
        return success;
    }

    public void setSuccess(boolean success) {
        this.success = success;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Integer getShowType() {
        return showType;
    }

    public void setShowType(Integer showType) {
        this.showType = showType;
    }
}
