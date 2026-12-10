package com.tflow.app.mfa.server.dto;

import com.tflow.app.mfa.server.entity.SysMfaFactorTemplate;
import com.tflow.app.mfa.server.factor.AuthFactorNode;
import lombok.Data;

import java.util.Date;
import java.util.List;

/**
 * 因子模板响应（{@code mfa-api.md} §6.2 §6.3 §6.4）。
 *
 * <p>{@code roleCodes} 序列化为 {@code List<String>}，
 * {@code factorExpression} 序列化为 {@link AuthFactorNode} 树。
 */
@Data
public class FactorTemplateResponse {

    private Long id;

    private String templateCode;

    private String templateName;

    private String appName;

    private List<String> roleCodes;

    private AuthFactorNode factorExpression;

    private String description;

    /** 1=启用 0=禁用 */
    private Integer enabled;

    private Integer priority;

    // ====== audit ======
    private Long createBy;
    private Date createTime;
    private Long updateBy;
    private Date updateTime;

    public static FactorTemplateResponse from(SysMfaFactorTemplate entity,
                                             List<String> roleCodes,
                                             AuthFactorNode factorExpression) {
        FactorTemplateResponse resp = new FactorTemplateResponse();
        resp.setId(entity.getId());
        resp.setTemplateCode(entity.getTemplateCode());
        resp.setTemplateName(entity.getTemplateName());
        resp.setAppName(entity.getAppName());
        resp.setRoleCodes(roleCodes);
        resp.setFactorExpression(factorExpression);
        resp.setDescription(entity.getDescription());
        resp.setEnabled(entity.getEnabled());
        resp.setPriority(entity.getPriority());
        resp.setCreateBy(entity.getCreateBy());
        resp.setCreateTime(entity.getCreateTime());
        resp.setUpdateBy(entity.getUpdateBy());
        resp.setUpdateTime(entity.getUpdateTime());
        return resp;
    }
}