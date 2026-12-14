package com.tflow.app.bpm.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.app.bpm.server.dto.FlowVersionResponse;
import com.tflow.app.bpm.server.dto.FlowVersionStatus;
import com.tflow.app.bpm.server.dto.FlowVersionUpdateRequest;
import com.tflow.app.bpm.server.dto.FlowVersionXmlResponse;
import com.tflow.app.bpm.server.dto.FlowVersionXmlUpdateRequest;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.entity.FlowVersion;
import com.tflow.app.bpm.server.entity.SysForm;
import com.tflow.app.bpm.server.mapper.normal.FlowDefinitionMapper;
import com.tflow.app.bpm.server.mapper.normal.FlowVersionMapper;
import com.tflow.app.bpm.server.mapper.normal.SysFormMapper;
import com.tflow.app.bpm.server.service.FlowVersionService;
import com.tflow.app.bpm.server.support.BpmnNodeConfigWriter;
import com.tflow.app.bpm.server.support.BpmnSecurityValidator;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class FlowVersionServiceImpl
        extends ServiceImpl<FlowVersionMapper, FlowVersion>
        implements FlowVersionService {

    private final FlowDefinitionMapper definitionMapper;
    private final SysFormMapper formMapper;
    private final RepositoryService repositoryService;
    private final BpmnNodeConfigWriter nodeConfigWriter;
    private final BpmnSecurityValidator securityValidator;

    @Override
    public List<FlowVersion> listVersions(Long definitionId) {
        // 校验主记录存在
        if (definitionMapper.selectById(definitionId) == null) {
            throw new BizException("validation.flow.notfound");
        }
        LambdaQueryWrapper<FlowVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FlowVersion::getDefinitionId, definitionId);
        wrapper.orderByDesc(FlowVersion::getVersion);
        return baseMapper.selectList(wrapper);
    }

    @Override
    public FlowVersionResponse getVersion(Long id) {
        FlowVersion version = getVersionOrThrow(id);
        return toVersionResponse(version);
    }

    @Override
    public FlowVersionXmlResponse getVersionXml(Long id) {
        FlowVersion version = getVersionOrThrow(id);
        return new FlowVersionXmlResponse(version.getBpmnXml(), version.getVersion());
    }

    @Override
    @Transactional
    public FlowVersionResponse saveVersionXml(Long id, FlowVersionXmlUpdateRequest request) {
        FlowVersion version = getVersionOrThrow(id);
        if (version.getStatus() != 0) {
            throw new BizException("validation.flow.notdraft");
        }

        // 校验节点白名单 / 表达式白名单 / 条件结构，XML 原样保存
        // （不再「临时部署一次」来校验：那会把 ACT_RE_* 表写脏）
        // 表达式里仍是前端写的 ${'<JSON>'}，由 BpmExpressionManager 在运行期翻译
        securityValidator.validate(request.getBpmnXml());

        version.setBpmnXml(request.getBpmnXml());
        baseMapper.updateById(version);
        return toVersionResponse(version);
    }

    @Override
    @Transactional
    public FlowVersionResponse createVersionFromLatest(Long definitionId) {
        FlowDefinition def = definitionMapper.selectById(definitionId);
        if (def == null) {
            throw new BizException("validation.flow.notfound");
        }
        assertNoDraft(definitionId);

        // 取最新版本
        LambdaQueryWrapper<FlowVersion> latestWrapper = new LambdaQueryWrapper<>();
        latestWrapper.eq(FlowVersion::getDefinitionId, definitionId);
        latestWrapper.orderByDesc(FlowVersion::getVersion);
        latestWrapper.last("LIMIT 1");
        FlowVersion latest = baseMapper.selectOne(latestWrapper);

        FlowVersion v = new FlowVersion();
        v.setDefinitionId(definitionId);
        v.setVersion(nextVersionNumber(definitionId));
        v.setDescription(def.getDescription());
        v.setStatus(0);
        v.setBpmnXml(latest != null ? latest.getBpmnXml() : "");
        baseMapper.insert(v);

        // 复制源版本下的所有表单到新版本
        if (latest != null) {
            Map<Long, Long> copiedFormIds = copyForms(latest.getId(), v.getId());
            // 初始表单跟着搬过去 —— 指向新版本下复制出来的那张表单
            if (latest.getInitialFormId() != null) {
                Long copiedInitialFormId = copiedFormIds.get(latest.getInitialFormId());
                if (copiedInitialFormId != null) {
                    v.setInitialFormId(copiedInitialFormId);
                    baseMapper.updateById(v);
                }
            }
        }
        // 注意：此处不再更新 def.latestVersion，该字段由 deployVersion()/挂起/激活 维护

        return toVersionResponse(v);
    }

    @Override
    @Transactional
    public FlowVersionResponse copyVersion(Long versionId) {
        FlowVersion source = getVersionOrThrow(versionId);
        assertNoDraft(source.getDefinitionId());

        FlowDefinition def = definitionMapper.selectById(source.getDefinitionId());

        FlowVersion v = new FlowVersion();
        v.setDefinitionId(source.getDefinitionId());
        v.setVersion(nextVersionNumber(source.getDefinitionId()));
        v.setDescription(def.getDescription());
        v.setStatus(0);
        v.setBpmnXml(source.getBpmnXml());
        baseMapper.insert(v);

        // 复制源版本下的所有表单到新版本
        Map<Long, Long> copiedFormIds = copyForms(source.getId(), v.getId());
        // 初始表单跟着搬过去 —— 指向新版本下复制出来的那张表单
        if (source.getInitialFormId() != null) {
            Long copiedInitialFormId = copiedFormIds.get(source.getInitialFormId());
            if (copiedInitialFormId != null) {
                v.setInitialFormId(copiedInitialFormId);
                baseMapper.updateById(v);
            }
        }
        // 注意：此处不再更新 def.latestVersion，该字段由 deployVersion()/挂起/激活 维护

        return toVersionResponse(v);
    }

    /**
     * 把 sourceVersionId 下所有 bpm_form 复制到 newVersionId（versionId 替换，其余字段一致）
     *
     * @return 旧表单 id → 新表单 id；初始表单要靠它改指向
     */
    private Map<Long, Long> copyForms(Long sourceVersionId, Long newVersionId) {
        Map<Long, Long> idMap = new HashMap<>();
        List<SysForm> sourceForms = formMapper.selectList(
                new LambdaQueryWrapper<SysForm>().eq(SysForm::getVersionId, sourceVersionId));
        for (SysForm src : sourceForms) {
            SysForm copy = new SysForm();
            copy.setFlowId(src.getFlowId());
            copy.setVersionId(newVersionId);
            copy.setFormKey(src.getFormKey());
            copy.setName(src.getName());
            copy.setDescription(src.getDescription());
            copy.setFormSchema(src.getFormSchema());
            copy.setCreateBy(src.getCreateBy());
            formMapper.insert(copy);
            idMap.put(src.getId(), copy.getId());
        }
        return idMap;
    }

    @Override
    @Transactional
    public FlowVersionResponse deployVersion(Long versionId) {
        FlowVersion version = getVersionOrThrow(versionId);
        if (version.getStatus() != 0) {
            throw new BizException("validation.flow.notdraft");
        }

        // 部署前再校验一次：防止有人绕过保存接口直接改库，把任意 UEL 塞进引擎
        securityValidator.validate(version.getBpmnXml());

        // 部署到 Flowable 引擎
        Deployment deployment = repositoryService.createDeployment()
                .addString("flow.bpmn20.xml", version.getBpmnXml())
                .tenantId(TenantContextHolder.getTenantCode())
                .deploy();

        // 回填 processDefId，供运行时 / 挂起 / 激活 通过 id 精确查找
        ProcessDefinition pd = repositoryService.createProcessDefinitionQuery()
                .deploymentId(deployment.getId())
                .singleResult();
        if (pd == null) {
            throw new BizException("validation.bpmnxml.invalid");
        }

        version.setStatus(1);
        version.setFlowableDeploymentId(deployment.getId());
        version.setFlowableProcessDefId(pd.getId());
        version.setDeployedAt(new Date());
        baseMapper.updateById(version);

        // 同步主记录 lastDeployedAt
        FlowDefinition def = definitionMapper.selectById(version.getDefinitionId());
        def.setLastDeployedAt(version.getDeployedAt());
        definitionMapper.updateById(def);

        // 解析 BPMN，把节点配置（办理人 / 会签 / 表单 / 候选）写进 bpm_process_def_node
        nodeConfigWriter.write(def, version, pd);

        // latestVersion 统一由 refreshLatestVersion 维护（= 当前生效的最新版本）
        refreshLatestVersion(version.getDefinitionId());

        return toVersionResponse(version);
    }

    @Override
    @Transactional
    public FlowVersionResponse suspendVersion(Long versionId) {
        FlowVersion version = getVersionOrThrow(versionId);
        if (version.getStatus() != 1) {
            throw new BizException("validation.flow.notdeployed");
        }
        assertLatestDeployed(version);

        // Flowable 引擎挂起
        repositoryService.suspendProcessDefinitionById(version.getFlowableProcessDefId(), true, null);

        version.setStatus(2);
        version.setSuspendedAt(new Date());
        baseMapper.updateById(version);

        // 挂起后主记录的 latestVersion 要指向「当前仍然生效（已部署）」的最新版本；
        // 一个生效版本都不剩时置 null（此时该流程不可发起）
        refreshLatestVersion(version.getDefinitionId());

        return toVersionResponse(version);
    }

    @Override
    @Transactional
    public FlowVersionResponse activateVersion(Long versionId) {
        FlowVersion version = getVersionOrThrow(versionId);
        if (version.getStatus() != 2) {
            throw new BizException("validation.flow.notsuspended");
        }
        assertLatestSuspended(version);

        // Flowable 引擎激活
        repositoryService.activateProcessDefinitionById(version.getFlowableProcessDefId(), true, null);

        version.setStatus(1);
        version.setSuspendedAt(null);
        baseMapper.updateById(version);

        // 激活后主记录的 latestVersion 指向「当前生效（已部署）」的最新版本
        refreshLatestVersion(version.getDefinitionId());

        return toVersionResponse(version);
    }

    @Override
    @Transactional
    public FlowVersionResponse deleteVersion(Long versionId) {
        FlowVersion version = getVersionOrThrow(versionId);
        if (version.getStatus() != null && version.getStatus() != 0) {
            // 仅草稿版本可删除
            throw new BizException("validation.flow.deletenotdraft");
        }
        // 先删版本下挂的所有表单（受 FK ON DELETE RESTRICT 约束）
        formMapper.delete(new LambdaQueryWrapper<SysForm>().eq(SysForm::getVersionId, versionId));
        FlowVersionResponse resp = toVersionResponse(version);
        baseMapper.deleteById(versionId);
        return resp;
    }

    /**
     * 11.16 更新版本信息
     *
     * <p>描述和初始表单都是纯标签：只改 description / initialFormId
     * （外加自动填充的 updateTime/updateBy），不动 version / status / bpmnXml。
     * 所以任何状态的版本都能改 —— 与「仅草稿可编辑 XML」的规则不同。
     *
     * <p>不传或传空 = 清空描述；初始表单传 null = 清空：
     * 两个字段上都标了 ALWAYS，写 null 也能落库。
     */
    @Override
    @Transactional
    public FlowVersionResponse updateVersion(Long id, FlowVersionUpdateRequest request) {
        FlowVersion version = getVersionOrThrow(id);
        String description = request.getDescription();
        version.setDescription(description == null || description.isBlank() ? null : description.trim());

        // 初始表单必须是该版本下的表单
        Long initialFormId = request.getInitialFormId();
        if (initialFormId != null) {
            SysForm form = formMapper.selectById(initialFormId);
            if (form == null
                    || !version.getId().equals(form.getVersionId())
                    || !version.getDefinitionId().equals(form.getFlowId())) {
                throw new BizException("FLOW-400", "bpm.error.form.version.mismatch");
            }
        }
        version.setInitialFormId(initialFormId);

        baseMapper.updateById(version);
        return toVersionResponse(version);
    }

    // ==================== 私有方法 ====================
    private FlowVersion getVersionOrThrow(Long id) {
        FlowVersion version = baseMapper.selectById(id);
        if (version == null) {
            throw new BizException("validation.flowversion.notfound");
        }
        return version;
    }

    private void assertNoDraft(Long definitionId) {
        LambdaQueryWrapper<FlowVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FlowVersion::getDefinitionId, definitionId)
                .eq(FlowVersion::getStatus, 0);
        if (baseMapper.selectCount(wrapper) > 0) {
            throw new BizException("validation.flow.draftexists");
        }
    }

    private void assertLatestDeployed(FlowVersion version) {
        LambdaQueryWrapper<FlowVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FlowVersion::getDefinitionId, version.getDefinitionId())
                .eq(FlowVersion::getStatus, 1);
        wrapper.orderByDesc(FlowVersion::getVersion);
        wrapper.last("LIMIT 1");
        FlowVersion latest = baseMapper.selectOne(wrapper);
        if (latest == null || !latest.getId().equals(version.getId())) {
            throw new BizException("validation.flow.notlatestdeployed");
        }
    }

    private void assertLatestSuspended(FlowVersion version) {
        LambdaQueryWrapper<FlowVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FlowVersion::getDefinitionId, version.getDefinitionId())
                .eq(FlowVersion::getStatus, 2);
        wrapper.orderByDesc(FlowVersion::getVersion);
        wrapper.last("LIMIT 1");
        FlowVersion latest = baseMapper.selectOne(wrapper);
        if (latest == null || !latest.getId().equals(version.getId())) {
            throw new BizException("validation.flow.notlatestsuspended");
        }
    }

    /**
     * 新版本号 = 该定义下已有最大版本号 + 1
     *
     * <p>不能用 {@code def.latestVersion + 1} 推算：latestVersion 现在表示
     * 「当前生效的版本」，所有版本都挂起时它是 null，拿它算会跟历史版本撞号
     * （唯一键 uk_def_version: definition_id + version）。
     */
    private int nextVersionNumber(Long definitionId) {
        LambdaQueryWrapper<FlowVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FlowVersion::getDefinitionId, definitionId);
        wrapper.orderByDesc(FlowVersion::getVersion);
        wrapper.last("LIMIT 1");
        FlowVersion max = baseMapper.selectOne(wrapper);
        return max == null ? 1 : max.getVersion() + 1;
    }

    /**
     * 把主记录的 latestVersion 刷新成「当前生效（已部署 / 已激活）」的最新版本号。
     *
     * <p>没有生效版本时置 null。updateById 默认不写 null 字段，所以这里用
     * LambdaUpdateWrapper 显式 set。
     */
    private void refreshLatestVersion(Long definitionId) {
        LambdaQueryWrapper<FlowVersion> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(FlowVersion::getDefinitionId, definitionId)
                .eq(FlowVersion::getStatus, FlowVersionStatus.DEPLOYED.getCode());
        wrapper.orderByDesc(FlowVersion::getVersion);
        wrapper.last("LIMIT 1");
        FlowVersion active = baseMapper.selectOne(wrapper);
        Integer latest = active == null ? null : active.getVersion();

        definitionMapper.update(null, new LambdaUpdateWrapper<FlowDefinition>()
                .set(FlowDefinition::getLatestVersion, latest)
                .eq(FlowDefinition::getId, definitionId));
    }

    private FlowVersionResponse toVersionResponse(FlowVersion version) {
        FlowVersionResponse resp = new FlowVersionResponse();
        resp.setId(version.getId());
        resp.setDefinitionId(version.getDefinitionId());
        resp.setVersion(version.getVersion());
        resp.setDescription(version.getDescription());
        resp.setInitialFormId(version.getInitialFormId());
        resp.setStatus(version.getStatus());
        resp.setBpmnXml(version.getBpmnXml());
        resp.setFlowableDeploymentId(version.getFlowableDeploymentId());
        resp.setFlowableProcessDefId(version.getFlowableProcessDefId());
        resp.setDeployedAt(version.getDeployedAt());
        resp.setSuspendedAt(version.getSuspendedAt());
        resp.setCreateBy(version.getCreateBy());
        resp.setUpdateBy(version.getUpdateBy());
        resp.setCreateTime(version.getCreateTime());
        resp.setUpdateTime(version.getUpdateTime());
        return resp;
    }
}