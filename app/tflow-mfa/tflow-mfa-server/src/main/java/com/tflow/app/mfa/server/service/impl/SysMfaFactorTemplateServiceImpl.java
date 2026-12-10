package com.tflow.app.mfa.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.mfa.server.dto.CreateFactorTemplateRequest;
import com.tflow.app.mfa.server.dto.FactorTemplateResponse;
import com.tflow.app.mfa.server.dto.UpdateFactorTemplateRequest;
import com.tflow.app.mfa.server.entity.SysMfaFactor;
import com.tflow.app.mfa.server.entity.SysMfaFactorTemplate;
import com.tflow.app.mfa.server.factor.AllOfNode;
import com.tflow.app.mfa.server.factor.AnyOfNode;
import com.tflow.app.mfa.server.factor.AuthFactorNode;
import com.tflow.app.mfa.server.factor.FactorNode;
import com.tflow.app.mfa.server.mapper.SysMfaFactorTemplateMapper;
import com.tflow.app.mfa.server.service.SysMfaFactorTemplateService;
import com.tflow.web.exception.BizException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;

/**
 * {@link SysMfaFactorTemplateService} 实现。
 *
 * <p>factor_expression JSON 与 role_codes JSON 都通过 Jackson 2.x {@link ObjectMapper}
 * 序列化 / 反序列化；结构合法性在校验阶段递归检查。
 *
 * <p>删除前 <b>不</b>做引用检查（当前没有任何表外键引用 mfa_factor_template），
 * 若 §1 / §3 上线后引入回填，{@link #deleteTemplate(Long)} 需补强。
 */
@Slf4j
@Service
public class SysMfaFactorTemplateServiceImpl
        extends ServiceImpl<SysMfaFactorTemplateMapper, SysMfaFactorTemplate>
        implements SysMfaFactorTemplateService {

    /** 合法 factor type（与 {@link SysMfaFactor#TYPE_TOTP} 等常量对齐） */
    private static final Set<String> VALID_FACTOR_TYPES = Set.of(
            SysMfaFactor.TYPE_TOTP,
            SysMfaFactor.TYPE_EMAIL_CODE,
            SysMfaFactor.TYPE_SMS_CODE,
            SysMfaFactor.TYPE_WEBAUTHN,
            SysMfaFactor.TYPE_BACKUP_CODE
    );

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${mfa.template.priority-default:100}")
    private int priorityDefault;

    // ================================================================
    // §6.2 list
    // ================================================================

    @Override
    public List<FactorTemplateResponse> listTemplates(String appName, Integer enabled) {
        LambdaQueryWrapper<SysMfaFactorTemplate> wrapper = new LambdaQueryWrapper<>();
        if (appName != null && !appName.isBlank()) {
            wrapper.eq(SysMfaFactorTemplate::getAppName, appName);
        }
        if (enabled != null) {
            wrapper.eq(SysMfaFactorTemplate::getEnabled, enabled);
        }
        wrapper.orderByAsc(SysMfaFactorTemplate::getPriority)
                .orderByAsc(SysMfaFactorTemplate::getId);
        return baseMapper.selectList(wrapper).stream()
                .map(this::toResponse)
                .toList();
    }

    // ================================================================
    // §6.4 §6.5 get / delete
    // ================================================================

    @Override
    public FactorTemplateResponse getTemplate(Long id) {
        return toResponse(loadOrThrow(id));
    }

    @Override
    @Transactional
    public void deleteTemplate(Long id) {
        SysMfaFactorTemplate template = loadOrThrow(id);
        // TODO §1 §3 上线后：检查 mfa_challenge 是否回填了 template_id
        //      若有，抛 BizException("runtime.template.delete-protected")
        baseMapper.deleteById(template.getId());
    }

    // ================================================================
    // §6.3 create
    // ================================================================

    @Override
    @Transactional
    public FactorTemplateResponse createTemplate(CreateFactorTemplateRequest request) {
        // templateCode 唯一性
        LambdaQueryWrapper<SysMfaFactorTemplate> uniqueCheck = new LambdaQueryWrapper<>();
        uniqueCheck.eq(SysMfaFactorTemplate::getTemplateCode, request.getTemplateCode());
        if (baseMapper.selectCount(uniqueCheck) > 0) {
            throw new BizException("runtime.template.code-exists");
        }

        AuthFactorNode node = parseFactorExpression(serializeFactorExpression(request.getFactorExpression()));
        validate(node);

        SysMfaFactorTemplate template = new SysMfaFactorTemplate();
        template.setTemplateCode(request.getTemplateCode());
        template.setTemplateName(request.getTemplateName());
        template.setAppName(request.getAppName());
        template.setRoleCodes(writeRoleCodesJson(request.getRoleCodes()));
        template.setFactorExpression(serializeFactorExpression(request.getFactorExpression()));
        template.setDescription(request.getDescription());
        template.setEnabled(request.getEnabled() == null ? 1 : request.getEnabled());
        template.setPriority(request.getPriority() == null ? priorityDefault : request.getPriority());
        baseMapper.insert(template);
        return toResponse(template);
    }

    // ================================================================
    // §6.4 update
    // ================================================================

    @Override
    @Transactional
    public FactorTemplateResponse updateTemplate(Long id, UpdateFactorTemplateRequest request) {
        SysMfaFactorTemplate template = loadOrThrow(id);

        if (request.getTemplateCode() != null
                && !request.getTemplateCode().equals(template.getTemplateCode())) {
            LambdaQueryWrapper<SysMfaFactorTemplate> uniqueCheck = new LambdaQueryWrapper<>();
            uniqueCheck.eq(SysMfaFactorTemplate::getTemplateCode, request.getTemplateCode())
                    .ne(SysMfaFactorTemplate::getId, id);
            if (baseMapper.selectCount(uniqueCheck) > 0) {
                throw new BizException("runtime.template.code-exists");
            }
            template.setTemplateCode(request.getTemplateCode());
        }
        if (request.getTemplateName() != null) {
            template.setTemplateName(request.getTemplateName());
        }
        if (request.getAppName() != null) {
            template.setAppName(request.getAppName());
        }
        if (request.getRoleCodes() != null) {
            template.setRoleCodes(writeRoleCodesJson(request.getRoleCodes()));
        }
        if (request.getFactorExpression() != null) {
            AuthFactorNode node = parseFactorExpression(serializeFactorExpression(request.getFactorExpression()));
            validate(node);
            template.setFactorExpression(serializeFactorExpression(request.getFactorExpression()));
        }
        if (request.getDescription() != null) {
            template.setDescription(request.getDescription());
        }
        if (request.getEnabled() != null) {
            template.setEnabled(request.getEnabled());
        }
        if (request.getPriority() != null) {
            template.setPriority(request.getPriority());
        }
        baseMapper.updateById(template);
        return toResponse(template);
    }

    // ================================================================
    // factor_expression 解析 / 序列化 / 校验
    // ================================================================

    @Override
    public AuthFactorNode parseFactorExpression(String json) {
        if (json == null || json.isBlank()) {
            throw new BizException("validation.template.expression.invalid");
        }
        try {
            return objectMapper.readValue(json, AuthFactorNode.class);
        } catch (Exception e) {
            log.warn("[MFA] factor_expression JSON 解析失败: {}", json, e);
            throw new BizException("validation.template.expression.invalid");
        }
    }

    @Override
    public String serializeFactorExpression(AuthFactorNode node) {
        if (node == null) {
            throw new BizException("validation.template.expression.invalid");
        }
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception e) {
            log.warn("[MFA] factor_expression 序列化失败", e);
            throw new BizException("validation.template.expression.invalid");
        }
    }

    /**
     * 递归校验因子表达式结构。
     * <ul>
     *     <li>op ∈ {anyOf, allOf, factor}（由 Jackson polymorphism 强制）</li>
     *     <li>{@link FactorNode#getType()} ∈ {@link #VALID_FACTOR_TYPES}</li>
     *     <li>{@link AnyOfNode}/{@link AllOfNode} 的 {@code factors} 非空</li>
     * </ul>
     */
    private void validate(AuthFactorNode node) {
        if (node == null) {
            throw new BizException("validation.template.expression.invalid");
        }
        if (node instanceof FactorNode f) {
            if (f.getType() == null || !VALID_FACTOR_TYPES.contains(f.getType())) {
                throw new BizException("validation.template.factor.type.invalid");
            }
        } else if (node instanceof AnyOfNode a) {
            if (a.getFactors() == null || a.getFactors().isEmpty()) {
                throw new BizException("validation.template.expression.invalid");
            }
            a.getFactors().forEach(this::validate);
        } else if (node instanceof AllOfNode a) {
            if (a.getFactors() == null || a.getFactors().isEmpty()) {
                throw new BizException("validation.template.expression.invalid");
            }
            a.getFactors().forEach(this::validate);
        } else {
            throw new BizException("validation.template.expression.invalid");
        }
    }

    // ================================================================
    // role_codes JSON
    // ================================================================

    private String writeRoleCodesJson(List<String> roleCodes) {
        try {
            return objectMapper.writeValueAsString(roleCodes == null ? List.of() : roleCodes);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to serialize role codes", e);
        }
    }

    private List<String> readRoleCodesJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() { });
        } catch (Exception e) {
            log.warn("[MFA] Failed to parse role_codes JSON: {}", json, e);
            return List.of();
        }
    }

    // ================================================================
    // 工具方法
    // ================================================================

    private SysMfaFactorTemplate loadOrThrow(Long id) {
        SysMfaFactorTemplate template = baseMapper.selectById(id);
        if (template == null) {
            throw new BizException("runtime.template.notfound");
        }
        return template;
    }

    private FactorTemplateResponse toResponse(SysMfaFactorTemplate template) {
        AuthFactorNode node = parseFactorExpression(template.getFactorExpression());
        List<String> roleCodes = readRoleCodesJson(template.getRoleCodes());
        return FactorTemplateResponse.from(template, roleCodes, node);
    }
}