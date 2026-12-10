package com.tflow.app.bpm.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.tflow.app.bpm.server.dto.FlowAuthResponse;
import com.tflow.app.bpm.server.dto.FlowAuthSaveRequest;
import com.tflow.app.bpm.server.dto.FlowAuthSubject;
import com.tflow.app.bpm.server.entity.FlowDefinition;

import java.util.List;

/**
 * 流程授权服务 —— 流程定义可以按岗位 / 用户授权，只有被授权的人才能发起。
 *
 * <p><b>没有授权记录 = 不限制</b>：存量流程定义不用一条条补授权，
 * 新流程在页面上配了名单之后才收紧。
 */
public interface FlowAuthService {

    /**
     * 某个流程定义的授权名单（岗位 + 用户，名称实时向 sys-server 取）
     */
    FlowAuthResponse getAuth(Long flowDefinitionId);

    /**
     * 整份替换授权名单 —— 先删后插，一个事务内完成
     */
    FlowAuthResponse saveAuth(Long flowDefinitionId, FlowAuthSaveRequest request);

    /**
     * 岗位下拉候选（当前租户的全部启用岗位）
     */
    List<FlowAuthSubject> listPostOptions();

    /**
     * 用户下拉候选 —— 按用户名 / 姓名搜索，{@code keyword} 为空时返回前若干条
     */
    List<FlowAuthSubject> searchUsers(String keyword);

    /**
     * 把「可发起」的过滤条件拼到流程定义查询上
     *
     * <p>条件 = 「这个流程没有任何授权记录」或「授权名单里命中了当前岗位 / 当前用户」。
     * 拼在查询上而不是查完再过滤，分页的 total 才是对的。
     *
     * @param wrapper 流程定义的查询条件
     * @param postId  当前岗位 id，可空
     * @param userId  当前用户 id，可空
     */
    void applyStartableFilter(LambdaQueryWrapper<FlowDefinition> wrapper, Long postId, Long userId);

    /**
     * 单个流程定义是否对当前岗位 / 当前用户开放
     *
     * <p>发起接口的兜底校验：列表过滤只是「看不到」，这里才是「发不了」。
     */
    boolean canStart(Long flowDefinitionId, Long postId, Long userId);
}
