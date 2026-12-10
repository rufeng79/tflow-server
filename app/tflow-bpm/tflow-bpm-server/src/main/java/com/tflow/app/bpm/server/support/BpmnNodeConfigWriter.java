package com.tflow.app.bpm.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.tflow.app.bpm.server.entity.BpmnNodeCandidate;
import com.tflow.app.bpm.server.entity.BpmnProcessDefNode;
import com.tflow.app.bpm.server.entity.FlowDefinition;
import com.tflow.app.bpm.server.entity.FlowVersion;
import com.tflow.app.bpm.server.mapper.normal.BpmnNodeCandidateMapper;
import com.tflow.app.bpm.server.mapper.normal.BpmnProcessDefNodeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.ProcessDefinition;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * 部署后把节点配置写进 {@code bpm_process_def_node} / {@code bpm_node_candidate}。
 *
 * <p>这是「节点模板」：部署一次写一次，之后流程运行时的任务就是按它投影出来的
 * （见 {@link BizTaskWriter}）。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class BpmnNodeConfigWriter {

    private final BpmnProcessDefNodeMapper nodeMapper;
    private final BpmnNodeCandidateMapper candidateMapper;
    private final RepositoryService repositoryService;
    private final ObjectMapper objectMapper;

    /**
     * 解析已部署的流程定义，把用户任务节点和候选配置写库
     *
     * @param def     流程主记录（取 flowKey）
     * @param version 流程版本（取版本号）
     * @param pd      Flowable 流程定义（取 procDefId）
     */
    public void write(FlowDefinition def, FlowVersion version, ProcessDefinition pd) {
        BpmnModel model = repositoryService.getBpmnModel(pd.getId());
        List<BpmnNodeParser.ParsedNode> nodes = BpmnNodeParser.parse(model);
        if (nodes.isEmpty()) {
            return;
        }

        // 同一个业务版本重新部署过 —— 先把上一份节点配置清掉
        deleteByVersion(def.getFlowKey(), version.getVersion());

        int sort = 0;
        for (BpmnNodeParser.ParsedNode node : nodes) {
            BpmnProcessDefNode row = toRow(def, version, pd, node, sort++);
            nodeMapper.insert(row);
            for (BpmnNodeParser.ParsedCandidate candidate : node.candidates()) {
                BpmnNodeCandidate cand = new BpmnNodeCandidate();
                cand.setNodeId(row.getId());
                cand.setProcDefId(pd.getId());
                cand.setCandidateType(candidate.type());
                cand.setCandidateValue(candidate.value());
                cand.setCandidateDesc(candidate.desc());
                candidateMapper.insert(cand);
            }
        }
        log.info("流程 {}(v{}) 部署完成，写入 {} 个节点配置", def.getFlowKey(), version.getVersion(), nodes.size());
    }

    /**
     * 清掉某个业务版本上的旧节点配置（节点 + 候选）
     */
    private void deleteByVersion(String procDefKey, Integer procDefVersion) {
        List<BpmnProcessDefNode> old = nodeMapper.selectList(new LambdaQueryWrapper<BpmnProcessDefNode>()
                .eq(BpmnProcessDefNode::getProcDefKey, procDefKey)
                .eq(BpmnProcessDefNode::getProcDefVersion, procDefVersion));
        if (old.isEmpty()) {
            return;
        }
        List<Long> nodeIds = new ArrayList<>();
        for (BpmnProcessDefNode node : old) {
            nodeIds.add(node.getId());
        }
        candidateMapper.delete(new LambdaQueryWrapper<BpmnNodeCandidate>()
                .in(BpmnNodeCandidate::getNodeId, nodeIds));
        nodeMapper.delete(new LambdaQueryWrapper<BpmnProcessDefNode>()
                .in(BpmnProcessDefNode::getId, nodeIds));
    }

    private BpmnProcessDefNode toRow(FlowDefinition def, FlowVersion version, ProcessDefinition pd,
                                     BpmnNodeParser.ParsedNode node, int sort) {
        BpmnProcessDefNode row = new BpmnProcessDefNode();
        row.setProcDefId(pd.getId());
        row.setProcDefKey(def.getFlowKey());
        row.setProcDefVersion(version.getVersion());
        row.setNodeId(node.nodeId());
        row.setNodeKey(node.nodeKey());
        row.setNodeName(node.nodeName());
        row.setNodeType(node.nodeType());
        row.setAssigneeType(node.assigneeType());
        row.setAssigneeValue(node.assigneeValue());
        row.setIsMultiInstance(node.multiInstance() ? 1 : 0);
        row.setMultiCollection(node.multiCollection());
        row.setMultiElementVar(node.multiElementVar());
        row.setMultiCompletionCondition(node.multiCompletionCondition());
        row.setMultiInstanceType(node.multiInstanceType());
        row.setFormKey(node.formKey());
        row.setExtensionJson(toJson(node.extension()));
        row.setAllowReject(node.allowReject() ? 1 : 0);
        row.setAllowBack(node.allowBack() ? 1 : 0);
        // 退回到任意节点 / 固定驳回目标：设计器还没产出对应配置，先按默认值
        row.setAllowRollbackToAny(0);
        row.setRejectTargetNodeKey(null);
        row.setSort(sort);
        return row;
    }

    /**
     * 扩展属性序列化成 JSON；没有扩展属性时写 null
     */
    private String toJson(java.util.Map<String, Object> extension) {
        if (extension == null || extension.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(extension);
        } catch (Exception e) {
            log.warn("节点扩展属性序列化失败", e);
            return null;
        }
    }
}
