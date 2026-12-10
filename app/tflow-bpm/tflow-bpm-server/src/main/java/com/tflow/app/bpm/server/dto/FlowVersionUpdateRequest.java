package com.tflow.app.bpm.server.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 11.16 更新版本信息
 *
 * <p>只带描述和初始表单这两个字段：都是纯标签，不影响流程定义本身。
 * 不传或传空等于清空描述；初始表单传 null 等于清空。
 */
@Data
public class FlowVersionUpdateRequest {

    @Size(max = 500, message = "{validation.flowdescription.size}")
    private String description;

    /**
     * 初始表单 id —— 必须是该版本下的表单；传 null 等于清空。
     */
    private Long initialFormId;
}
