package com.tflow.app.mfa.server.service;

import com.tflow.app.mfa.server.dto.CreateFactorTemplateRequest;
import com.tflow.app.mfa.server.dto.FactorTemplateResponse;
import com.tflow.app.mfa.server.dto.UpdateFactorTemplateRequest;
import com.tflow.app.mfa.server.factor.AuthFactorNode;

import java.util.List;

/**
 * MFA 因子模板 CRUD（{@code mfa-api.md} §6.2 §6.3 §6.4 §6.5）。
 *
 * <p>每个 API 都需要 ADMIN 角色（在 controller 层用 {@code @PreAuthorize} 校验）。
 */
public interface SysMfaFactorTemplateService {

    /**
     * §6.2 模板列表。
     *
     * @param appName 可选应用名过滤
     * @param enabled 可用状态过滤（null 表示不过滤）
     */
    List<FactorTemplateResponse> listTemplates(String appName, Integer enabled);

    /**
     * §6.4 §6.5 之前用：根据 ID 取模板（不存在抛 {@code runtime.template.notfound}）。
     */
    FactorTemplateResponse getTemplate(Long id);

    /**
     * §6.3 创建模板。
     *
     * <p>{@code templateCode} UNIQUE 冲突抛 {@code runtime.template.code-exists}。
     */
    FactorTemplateResponse createTemplate(CreateFactorTemplateRequest request);

    /**
     * §6.4 更新模板（partial update）。
     *
     * <p>若 {@code templateCode} 变更且新值已被其他模板占用，抛 {@code runtime.template.code-exists}。
     */
    FactorTemplateResponse updateTemplate(Long id, UpdateFactorTemplateRequest request);

    /**
     * §6.5 删除模板。
     *
     * <p>若模板被其他表引用（如 mfa_challenge 后续可能回填），抛 {@code runtime.template.delete-protected}。
     * <br>本期没有引用关系，直接删除。
     */
    void deleteTemplate(Long id);

    /**
     * 把 DB 中的 factor_expression JSON 反序列化为 {@link AuthFactorNode}，
     * 同时做结构合法性校验（op ∈ {anyOf, allOf, factor}，factor 的 type ∈ 5 种合法 type，
     * anyOf/allOf 的 factors 非空）。
     *
     * @throws com.tflow.web.exception.BizException 结构非法时抛
     */
    AuthFactorNode parseFactorExpression(String json);

    /**
     * 把 {@link AuthFactorNode} 序列化为 JSON 字符串。
     */
    String serializeFactorExpression(AuthFactorNode node);
}