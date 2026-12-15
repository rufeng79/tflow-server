package com.tflow.template.${appNameCombination}.server.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建 / 修改工单的入参。
 *
 * <p>校验失败会被 {@code GlobalExceptionHandler} 转成 400 + 统一 {@code Result}，
 * 前端按 {@code errorMessage} 展示即可。
 */
@Data
public class TicketSaveRequest {

    /**
     * 标题
     */
    @NotBlank(message = "标题不能为空")
    @Size(max = 100, message = "标题不能超过 100 字")
    private String title;

    /**
     * 内容
     */
    @Size(max = 1000, message = "内容不能超过 1000 字")
    private String content;

    /**
     * 状态：1 待处理 / 2 处理中 / 3 已完成；不传默认 1
     */
    private Integer status;

    /**
     * 归属部门
     *
     * <p>不传时取当前登录用户 JWT 里的部门（{@code AuthUser.deptId}）。
     * 数据权限按这个字段过滤，所以它决定了这条数据以后「谁能看见」。
     */
    private Long deptId;
}
