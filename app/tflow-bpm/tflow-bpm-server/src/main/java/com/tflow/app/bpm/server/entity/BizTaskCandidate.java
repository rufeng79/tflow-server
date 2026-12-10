package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.tflow.app.bpm.server.support.sharding.ShardingTables;
import lombok.Data;

import java.util.Date;

/**
 * 任务候选池（{@code bpm_ru_task_candidate}）—— 一条候选一行。
 *
 * <p>来源是节点上的候选配置（{@code bpm_node_candidate}），
 * 运行时按任务实例投影一份，业务系统按「用户 / 职务 / 职级」查待办。
 */
@Data
@TableName(ShardingTables.RU_TASK_CANDIDATE)
public class BizTaskCandidate {

    /**
     * 候选类型：用户
     */
    public static final int TYPE_USER = 1;

    /**
     * 候选类型：职务
     */
    public static final int TYPE_POSITION = 3;

    /**
     * 候选类型：职级（职务等级 {@code position.pos_level}）
     */
    public static final int TYPE_LEVEL = 4;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 关联 {@code bpm_ru_task.id} */
    private Long bizTaskId;

    /** Flowable 原生 taskId */
    private String flowTaskId;

    /** 候选类型：1 用户 / 3 职务 / 4 职级（{@code 2} 是已下线的「候选角色」，历史数据里可能还有） */
    private Integer candidateType;

    /**
     * 候选值。
     *
     * <p>候选用户是登录名；职务 / 职级是「组织 id:标识」（如 {@code 38:7}、{@code 38:3}），
     * 组织 id 是发起人所在的组织，标识分别是职务 id / 职级值 ——
     * 认领时拿自己的当前部门 / 顶级部门 / 公司各拼一份去 IN 匹配，
     * 格式约定见 {@link com.tflow.app.bpm.server.support.CandidateCodes}。
     */
    private String candidateCode;

    /**
     * 候选来源的组织类型：company 公司 / subsidiary 子公司 / topDept 顶级部门 / dept 当前部门
     *
     * <p>来自节点的 {@code candidateGroupOrgType} —— 决定 {@link #candidateCode} 里拼的是哪个组织 id。
     * 认领匹配已经直接用编码里的组织前缀，这一列保留用于排查。
     */
    private String candidateOrgType;

    /**
     * 候选来源的组织 id —— 按 {@link #candidateOrgType} 取发起人的公司 / 子公司 / 部门 id
     */
    private Long candidateOrgId;

    /**
     * 归档到历史表时带过去的分片时间（= 所属实例的 {@code end_time}）。
     *
     * <p>候选池自己没有任何时间列，按季度分表只能靠归档时补的这一列。
     */
    @TableField(exist = false)
    private Date instanceCompleteTime;
}
