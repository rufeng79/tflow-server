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
 * 流程运行时实例镜像表（write-through 写入，查询不走 Flowable ACT_*）
 */
@Data
@TableName(ShardingTables.RU_FLOW_INSTANCE)
public class SysFlowInstance {

    /** 状态：running */
    public static final int STATUS_RUNNING = 1;
    /** 状态：finished */
    public static final int STATUS_FINISHED = 2;
    /** 状态：cancelled */
    public static final int STATUS_CANCELLED = 3;

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     *
     * <p>租户拦截器按这一列过滤 —— 租户 A 看不到租户 B 的流程数据。
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** Flowable 流程实例 UUID（不带 PROC- 前缀） */
    private String flowableInstanceId;

    private Long flowDefinitionId;

    private Long flowVersionId;

    private Long startBy;

    private String startByName;

    /**
     * 发起人所在公司 id —— 发起流程时的快照
     *
     * <p>候选池按「发起人所在」圈人时用（见 {@code bpm_ru_task_candidate.candidate_org_id}）。
     */
    private Long startCompanyId;

    /**
     * 发起人所在子公司 id —— 发起流程时的快照
     */
    private Long startSubsidiaryId;

    /**
     * 发起人所在部门 id —— 发起流程时的快照（取当前岗位所在部门）
     *
     * <p>两处用到：
     * <ul>
     *   <li>候选池 {@code candidate_org_type = 'dept'} 时按它圈人</li>
     *   <li>流程查询的数据权限：{@code @DataPerm(deptColumn = "start_dept_id")}，
     *       公司 / 子公司 / 顶级部门范围会展开成一整棵部门子树，落在这一个列上做 IN</li>
     * </ul>
     */
    private Long startDeptId;

    /**
     * 发起人所属的顶级部门 id —— 发起流程时的快照
     *
     * <p>候选池 {@code candidate_org_type = 'topDept'} 时按它圈人（两边比顶级部门 id，
     * 相等即在同一棵部门子树下）。
     */
    private Long startTopDeptId;

    private Date startTime;

    private Date endTime;

    private Integer status;

    /** 流程最终结果（仅结束时写入）：pass / reject；running 时为 NULL */
    private String result;

    /**
     * 流程变量快照（JSON 字符串）
     *
     * <p>发起时整份写入，之后每次任务提交把提交的变量合并进来 ——
     * 待办 / 详情接口直接读这一列，不再回查 Flowable 的运行时变量表
     * （实例结束后 ACT_RU_VARIABLE 就没了，ACT_HI_VARINST 还受历史等级影响）。
     */
    private String variables;

    /**
     * 发起流程时上传的附件 id 数组（JSON 字符串，元素是 {@code bpm_file.id}）
     *
     * <p>发起节点的附件不属于任何 userTask，单独挂在实例上；审批节点上传的
     * 落在 {@code bpm_ru_task.attachment_ids}。
     * 文件元数据仍以 {@code bpm_file} 为准，这一列只表达归属关系。
     */
    private String startAttachmentIds;

    /**
     * 发起 + 各审批节点上传的附件总数（不含表单 Upload 字段里的附件）
     *
     * <p>详情页「附件」页签一进页面就要显示数字，存成计数列后不必为了这个数字
     * 去查一遍附件列表。发起时写初值，之后每次审批按本次附件数累加。
     */
    private Integer attachmentCount;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;

    /**
     * 归档到历史表时带过去的分片时间（= 实例的 {@code end_time}）。
     *
     * <p>热表里没有这一列，日常查询也不会读它 —— 只有复制进 {@code bpm_his_*} 时
     * 才由归档逻辑填上，历史表主表靠 {@code end_time}、子表靠它按季度分片。
     */
    @TableField(exist = false)
    private Date instanceCompleteTime;
}