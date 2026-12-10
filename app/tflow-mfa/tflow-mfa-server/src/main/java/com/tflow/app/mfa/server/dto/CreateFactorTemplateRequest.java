package com.tflow.app.mfa.server.dto;

import com.tflow.app.mfa.server.factor.AuthFactorNode;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 创建因子模板请求（{@code mfa-api.md} §6.3）。
 *
 * <p>{@code templateCode} {@code @NotBlank} {@code @Size(1-64)} {@code @Pattern(^[A-Z0-9_]+$)}
 * <br>{@code priority} 默认 100（{@code SysMfaFactorTemplateServiceImpl#createTemplate} 兜底）。
 */
@Data
public class CreateFactorTemplateRequest {

    @NotBlank(message = "{validation.template.code.notblank}")
    @Size(min = 1, max = 64, message = "{validation.template.code.size}")
    @Pattern(regexp = "^[A-Z0-9_]+$", message = "{validation.template.code.pattern}")
    private String templateCode;

    @NotBlank(message = "{validation.template.name.notblank}")
    @Size(min = 1, max = 100, message = "{validation.template.name.size}")
    private String templateName;

    @NotBlank(message = "{validation.template.appname.notblank}")
    @Size(min = 1, max = 64, message = "{validation.template.appname.size}")
    private String appName;

    @NotNull
    private List<@NotBlank String> roleCodes;

    @NotNull
    private AuthFactorNode factorExpression;

    @Size(max = 500, message = "{validation.template.description.size}")
    private String description;

    private Integer enabled;

    @Min(value = 0, message = "{validation.template.priority.range}")
    private Integer priority;
}