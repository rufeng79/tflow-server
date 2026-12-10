package com.tflow.app.mfa.server.dto;

import com.tflow.app.mfa.server.factor.AuthFactorNode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 更新因子模板请求（{@code mfa-api.md} §6.4）—— 所有字段可选，至少传一个非 null 字段。
 *
 * <p>{@code templateCode} 可变更，但须保持 UNIQUE 约束。
 */
@Data
public class UpdateFactorTemplateRequest {

    @Size(min = 1, max = 64, message = "{validation.template.code.size}")
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "{validation.template.code.pattern}")
    private String templateCode;

    @Size(min = 1, max = 100, message = "{validation.template.name.size}")
    private String templateName;

    @Size(min = 1, max = 64, message = "{validation.template.appname.size}")
    private String appName;

    private List<@NotBlank String> roleCodes;

    private AuthFactorNode factorExpression;

    @Size(max = 500, message = "{validation.template.description.size}")
    private String description;

    private Integer enabled;

    @Min(value = 0, message = "{validation.template.priority.range}")
    private Integer priority;
}