package com.tflow.app.bpm.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 节点候选审批人配置（{@code bpm_node_candidate}）。
 *
 * <p>部署时从 BPMN 的 {@code flowable:candidateUsers} / {@code flowable:candidateGroups}
 * 解析出来；运行时投影成 {@code bpm_ru_task_candidate} 的候选池。
 */
@Data
@TableName("bpm_node_candidate")
public class BpmnNodeCandidate {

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

    /**
     * 候选类型：不认识 —— 历史流程上残留的「候选角色」配置落到这里
     *
     * <p>这类候选仍然进候选池（认领按编码匹配，照常能看见），但不参与自动指派。
     */
    public static final int TYPE_UNKNOWN = 0;

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /** 关联 {@code bpm_process_def_node.id} */
    private Long nodeId;

    /** 冗余流程定义 id，方便查询 */
    private String procDefId;

    /** 候选类型：1 用户 / 3 职务 / 4 职级（0 = 不认识，见 {@link #TYPE_UNKNOWN}） */
    private Integer candidateType;

    /**
     * 候选值：用户用登录名（{@code user.username}），职务用 <b>id</b>，职级用等级值。
     *
     * <p>用户存登录名而不是主键：BPMN 里写的就是登录名，而本模块其它地方
     * （{@code bpm_ru_task.assignee}）也是按登录名对齐的。
     * 职务存 id 不存编码：编码是业务可改的字段，改了名字历史候选池就对不上。
     */
    private String candidateValue;

    /** 描述，仅展示 */
    private String candidateDesc;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;
}
