package com.tflow.app.bpm.server.service;

import com.tflow.app.bpm.server.dto.ApprovalParams;
import com.tflow.app.bpm.server.dto.ApprovalResult;
import com.tflow.app.bpm.server.dto.ClaimResult;
import com.tflow.app.bpm.server.dto.CurrentTaskResponse;
import com.tflow.app.bpm.server.dto.Operation;
import com.tflow.app.bpm.server.dto.ProcessAttachments;
import com.tflow.app.bpm.server.dto.ProcessDiagram;
import com.tflow.app.bpm.server.dto.ProcessInstance;
import com.tflow.app.bpm.server.dto.ProcessInstanceDetail;
import com.tflow.app.bpm.server.dto.ProcessInstanceItem;
import com.tflow.app.bpm.server.dto.ProcessInstanceStatus;
import com.tflow.app.bpm.server.dto.ProcessNodeTrace;
import com.tflow.app.bpm.server.dto.ReturnTargetData;
import com.tflow.app.bpm.server.dto.StartFormResponse;
import com.tflow.app.bpm.server.dto.StartProcessParams;
import com.tflow.app.bpm.server.dto.StartableProcess;
import com.tflow.app.bpm.server.dto.TaskItem;
import com.tflow.function.common.struct.PageResponse;

import java.util.Date;
import java.util.List;

/**
 * §13 流程运行时服务接口
 */
public interface RuntimeService {

    /**
     * §13.1 列出可发起的流程（分页）
     */
    PageResponse<StartableProcess> listStartable(String flowKey, String name, String category,
                                                 long page, long size);

    /**
     * §13.9 查询流程实例列表（流程查询页，不限定当前用户）
     *
     * @param flowDefinitionId 流程定义 id（精确匹配）
     * @param processInstanceId 实例 id（包含匹配，带不带 {@code PROC-} 前缀都行）
     * @param startByName      发起人登录名（包含匹配）
     * @param assigneeName     当前处理人登录名（包含匹配；只匹配运行中的任务）
     * @param status           <b>必选、可多选</b>：{@code running} / {@code completed} /
     *                         {@code rejected} / {@code cancelled}，其中 {@code running}
     *                         不能和其它三个一起传
     * @param startTimeStart   发起时间下界（含）
     * @param startTimeEnd     发起时间上界（含）
     * @param endTimeStart     结束时间下界（含）—— 状态里有已结束的就必须传，且不能早于两个月前
     * @param endTimeEnd       结束时间上界（含）
     * @param source           查哪张表：{@code auto}（默认，按状态判断：进行中查热表，
     *                         其它查历史表）/ {@code hot} / {@code his}
     */
    PageResponse<ProcessInstanceItem> listInstances(Long flowDefinitionId, String processInstanceId,
                                                    String startByName, String assigneeName, List<String> status,
                                                    Date startTimeStart, Date startTimeEnd,
                                                    Date endTimeStart, Date endTimeEnd,
                                                    String source, long page, long size);

    /**
     * §13.2 查询流程启动表单
     */
    StartFormResponse getStartForm(String flowKey);

    /**
     * §13.3 启动流程实例
     */
    ProcessInstance startProcess(StartProcessParams params);

    /**
     * §13.4 列出我的任务（分页）
     *
     * @param type     todo | started | unassigned
     * @param category 流程分类（精确匹配，可选）
     * @param keyword  流程名称或发起人姓名（模糊匹配二者取并集，可选）
     */
    PageResponse<TaskItem> listTasks(String type, String category, String keyword,
                                     long page, long size);

    /**
     * §13.5 查询任务详情（含 variables / formSchema / nodeHistories）
     */
    TaskItem getTask(String taskRef);

    /**
     * §13.7 按流程实例查询当前活动 userTask（实例已结束 → 抛 notask）
     */
    CurrentTaskResponse getCurrentTask(String instanceRef);

    /**
     * §13.7 设计器操作目录：返回系统全量支持的 Operation（如 pass / reject / return）
     */
    List<Operation> listOperations();

    /**
     * §13.6 审批任务
     *
     * <p>{@code action} 取值：{@code pass} 通过 / {@code reject} 拒绝（结束流程）/
     * {@code return} 驳回（退回指定节点）/ {@code transfer} 转办 / {@code delegate} 代办。
     */
    ApprovalResult approve(String taskRef, ApprovalParams params);

    /**
     * §13.13 驳回目标节点：该实例已经走过的 userTask（同一节点只保留最近一次）
     *
     * <p>驳回弹窗的可选项。不包含当前待办节点。
     */
    List<ReturnTargetData> listReturnTargets(String instanceRef);

    /**
     * §13.13 撤销流程实例
     *
     * <p>只有发起人能撤销；实例置「已撤销」，未办任务全部收尾（{@code task_status=4}）。
     */
    ApprovalResult cancelInstance(String instanceRef, String comment);

    /**
     * §13.10 认领任务（签收）—— 把任务处理人置为当前登录用户
     *
     * <p>任务已被他人认领时抛业务异常（TASK-409）。
     *
     * <p>认领前会校验当前用户是否在该任务的候选池里（候选用户 / 候选职务 / 候选职级，
     * 谓词与「待认领」列表一致）：不在候选范围抛 TASK-403；
     * 任务压根没有候选处理人（只能指派）也抛 TASK-403。
     */
    ClaimResult claim(String taskRef);

    /**
     * §13.11 查询流程实例当前状态（当前所在节点 / 已走过的节点 / 版本 id）
     */
    ProcessInstanceStatus getInstanceStatus(String instanceRef);

    /**
     * §13.12 查询流程实例详情：流程抬头 + 各节点表单数据 + 当前待办任务
     *
     * <p>详情页一次拿全，不用再按节点逐个查表单 / 变量。
     */
    ProcessInstanceDetail getInstanceDetail(String instanceRef);

    /**
     * §13.13 查询流程实例的节点轨迹：开始节点 + 各 userTask 的处理人与起止时间
     */
    ProcessNodeTrace getInstanceNodes(String instanceRef);

    /**
     * §13.14 查询流程图渲染数据：该实例所用版本的 BPMN XML + 各节点当前状态
     */
    ProcessDiagram getInstanceDiagram(String instanceRef);

    /**
     * §13.15 查询流程实例的全部附件
     *
     * <p>两段来源：{@code bpm_ru_flow_instance.start_attachment_ids}（发起时上传，category=start）
     * 与各 {@code bpm_ru_task.attachment_ids}（审批过程中上传，category=approval）。
     * 按「发起 → 各审批节点」的推进顺序平铺返回。
     */
    ProcessAttachments getInstanceAttachments(String instanceRef);
}