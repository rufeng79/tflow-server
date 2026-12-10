package com.tflow.app.bpm.server.dto;

import com.tflow.app.bpm.server.entity.BizTask;
import lombok.Data;

import java.util.Date;
import java.util.List;

/**
 * 「流程查询」列表的查询条件 —— 直接作为 {@code SysFlowInstanceMapper#selectPermittedPage} 的入参。
 *
 * <p>把条件拆成字段而不是在 Service 里拼 SQL：真正落库的 SQL 全部写在
 * {@code mapper/SysFlowInstanceMapper.xml} 里，这里只负责把接口参数翻译成
 * 「哪几列要过滤」，改动查询条件时只用改 XML。
 *
 * <p><b>状态为什么是四个开关：</b>接口上的 {@code status} 是多选
 * （running / completed / rejected / cancelled），落到库里是
 * {@code status} + {@code result} 两列的组合；「进行中」与其它三个互斥，
 * 所以四个开关最多同时亮三个。翻译过程放在 {@code RuntimeServiceImpl#listInstances} 里，
 * SQL 只做无脑判断。
 *
 * <p><b>归档之后：</b>流程一结束就复制进 {@code bpm_his_flow_instance}，
 * 所以「查进行中」走热表、「查其它状态」走历史表，由 {@link #queryHistory} 表达。
 * 两张表的列完全一致。
 */
@Data
public class InstanceListQuery {

    /**
     * 当前处理人筛选要匹配的任务状态 —— 待认领 + 处理中
     *
     * <p>放在这里而不是写死在 XML 里，避免状态码在 Java / SQL 两处各维护一份。
     */
    private List<Integer> activeTaskStatuses = List.of(BizTask.STATUS_PENDING, BizTask.STATUS_PROCESSING);

    /** 流程定义 id */
    private Long flowDefinitionId;

    /** 实例 id 关键字（已去掉 PROC- 前缀，模糊匹配） */
    private String instanceKeyword;

    /** 发起人姓名关键字（模糊匹配） */
    private String startByName;

    /** 当前处理人关键字（模糊匹配，命中运行中的任务即算） */
    private String assigneeName;

    /**
     * 是否按状态过滤 —— 前端必选，所以正常情况恒为 {@code true}
     *
     * <p>为 {@code false} 时不加状态谓词（只有内部调用会这么用）。
     */
    private boolean statusFiltered;

    /** 多选里含「进行中」：{@code status = 1} */
    private boolean includeRunning;

    /** 多选里含「已完成」：结束且没有驳回 / 撤销（{@code result} 为空或 pass） */
    private boolean includeCompleted;

    /** 多选里含「已拒绝」：结束且 {@code result = reject} */
    private boolean includeRejected;

    /** 多选里含「已撤销」：{@code status = 3} */
    private boolean includeCancelled;

    /** 发起时间下界（含） */
    private Date startTimeFrom;

    /** 发起时间上界（含） */
    private Date startTimeTo;

    /** 结束时间下界（含）—— 查已结束的流程时必传，且不能早于两个月前 */
    private Date endTimeFrom;

    /** 结束时间上界（含） */
    private Date endTimeTo;

    /**
     * 是否查历史表（{@code bpm_his_flow_instance}）而不是热表
     *
     * <p>按状态决定：查「进行中」走热表（还在跑的数据一定在热表里），
     * 查已结束的状态走历史表（流程一结束就复制过去了，热表里那行只是等保留期过了才删）。
     */
    private boolean queryHistory;
}
