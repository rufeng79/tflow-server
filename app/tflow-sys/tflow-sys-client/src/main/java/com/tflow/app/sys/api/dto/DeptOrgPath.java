package com.tflow.app.sys.api.dto;

import lombok.Data;

/**
 * 一个部门在组织树上的位置 —— 供 BPM 候选池按<strong>岗位部门</strong>解析组织范围。
 *
 * <p>用户可能有多个岗位，岗位的部门不一定等于用户的部门，所以职务 / 职级 / 岗位角色
 * 的组织前缀（顶级部门、公司或子公司）必须按编码里带的那个部门各自算，
 * 不能拿登录 token 上本人的组织值。
 */
@Data
public class DeptOrgPath {

    /**
     * 传入的部门 id
     */
    private Long deptId;

    /**
     * 顶级部门 —— 沿 {@code parentId} 向上回溯，整条链上**最高一级**「部门」
     * （{@code deptType = dept}）类型的节点
     *
     * <p>链上没有「部门」类型的节点（部门直接挂在公司 / 子公司上）时为 {@code null}
     */
    private Long topDeptId;

    /**
     * 公司或子公司 —— 沿 {@code parentId} 向上<strong>第一个</strong>机构类型为
     * 「公司」（{@code company}）或「子公司」（{@code subsidiary}）的节点
     *
     * <p>部门自己就是公司 / 子公司时，值就是这个部门本身
     */
    private Long companyOrSubsidiaryId;
}
