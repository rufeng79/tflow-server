package com.tflow.app.bpm.server.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 撤销流程实例请求体
 */
@Data
public class InstanceCancelParams {

    /** 撤销说明（可选，会记进流转日志） */
    @Size(max = 500, message = "{validation.cancel.reason.length}")
    private String comment;
}
