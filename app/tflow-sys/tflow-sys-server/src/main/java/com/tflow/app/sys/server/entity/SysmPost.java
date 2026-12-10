package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 新版「系统管理」岗位 —— 对应表 {@code post}。
 *
 * <p>岗位 = 部门 + 职务：{@code dept_id} 决定它在哪个部门下，{@code position_id}
 * 指向职务字典。用户不直接挂职务，而是挂岗位（{@code user_post}），
 * 权限链路是「用户 → 岗位 → 角色 → 权限」。
 */
@Data
@TableName("sys_post")
public class SysmPost {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /**
     * 所属部门 id —— 岗位只能挂在部门下，不允许为空
     */
    private Long deptId;

    /**
     * 关联职务 id（职务是扁平字典，见 {@link SysmPosition}）
     */
    private Long positionId;

    /**
     * 冗余：所属部门上溯到的<strong>公司</strong> id（最近的 {@code company} 祖先）
     *
     * <p>三列都是为了候选池圈人时不再沿部门树上溯 —— 流程节点选了「发起人所在 = 公司」
     * 就直接按 {@code company_id = 发起人的公司} 查岗位。冗余列的维护见
     * {@link com.tflow.app.sys.server.support.PostRedundantRefresher}，
     * 改动岗位部门或部门树（上级 / 机构类型）时重算。
     */
    private Long companyId;

    /**
     * 冗余：所属部门上溯到的<strong>子公司</strong> id（最近的 {@code subsidiary} 祖先）
     */
    private Long subsidiaryId;

    /**
     * 冗余：所属部门上溯到的<strong>顶级部门</strong> id —— 整条链上最高一级 {@code dept} 节点
     *
     * <p>部门直接挂在公司 / 子公司上（链上没有 dept 节点）时为 {@code null}。
     */
    private Long topDeptId;

    private String postName;

    private String postCode;

    /**
     * 排序，越小越靠前
     */
    private Integer sort;

    /**
     * 1 启用 / 0 停用
     */
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;
}
