package com.tflow.app.bpm.server.dto;

/**
 * 流程版本状态枚举
 * 0 草稿 / 1 已部署 / 2 挂起
 */
public enum FlowVersionStatus {
    DRAFT(0),
    DEPLOYED(1),
    SUSPENDED(2);

    private final int code;

    FlowVersionStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public static FlowVersionStatus of(int code) {
        for (FlowVersionStatus s : values()) {
            if (s.code == code) return s;
        }
        return null;
    }
}