package com.tflow.app.bpm.server.controller;

import com.tflow.app.bpm.server.dto.ApprovalParams;
import com.tflow.app.bpm.server.dto.ApprovalResult;
import com.tflow.app.bpm.server.dto.ClaimResult;
import com.tflow.app.bpm.server.dto.CurrentTaskResponse;
import com.tflow.app.bpm.server.dto.InstanceCancelParams;
import com.tflow.app.bpm.server.dto.Operation;
import com.tflow.app.bpm.server.dto.OperationsResponse;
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
import com.tflow.app.bpm.server.service.RuntimeService;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;
import java.util.List;

@RestController
@RequestMapping("/api/bpm-server/runtime")
@RequiredArgsConstructor
public class RuntimeController {

    private final RuntimeService runtimeService;

    /**
     * §13.1 列出可发起的流程
     */
    @GetMapping("/process/startable")
    @PreAuthorize("hasAuthority('bpm:api:startable')")
    public Result<PageResponse<StartableProcess>> listStartable(
            @RequestParam(required = false) String flowKey,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(runtimeService.listStartable(flowKey, name, category, page, size));
    }

    /**
     * §13.9 查询流程实例列表（流程查询页）
     *
     * <p>不限定当前用户，按多条件分页查询全部流程实例，按发起时间倒序。
     * 传 {@code PROC-} 前缀或裸实例 id 都可以。
     *
     * <p><b>状态必选、可多选</b>：{@code status=running,completed}（也可以重复 key）。
     * {@code running} 与其它三个互斥 —— 互斥了才能一句话决定查哪张表：
     * 进行中查 {@code bpm_ru_flow_instance}，已结束的查 {@code bpm_his_flow_instance}
     * （流程结束时会立刻复制过去，见 {@code FlowFinishArchiveListener}）。
     *
     * <p><b>结束时间</b>：状态里有已结束的就必须传 {@code endTimeStart} /
     * {@code endTimeEnd}，且只能查最近两个月（历史表是全量数据，不限时间等于全表扫）。
     *
     * <p>时间参数是 {@code java.util.Date}，按 ISO-8601 传（{@code 2026-11-29T00:00:00.000Z}）。
     *
     * <p>权限复用「实例详情」：列表是详情的入口，能看详情就该能查列表。
     */
    @GetMapping("/process/instances")
    @PreAuthorize("hasAuthority('bpm:api:instance-detail')")
    public Result<PageResponse<ProcessInstanceItem>> listInstances(
            @RequestParam(required = false) Long flowDefinitionId,
            @RequestParam(required = false) String processInstanceId,
            @RequestParam(required = false) String startByName,
            @RequestParam(required = false) String assigneeName,
            @RequestParam(required = false) List<String> status,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date startTimeStart,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date startTimeEnd,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date endTimeStart,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Date endTimeEnd,
            @RequestParam(required = false) String source,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(runtimeService.listInstances(flowDefinitionId, processInstanceId, startByName,
                assigneeName, status, startTimeStart, startTimeEnd, endTimeStart, endTimeEnd, source, page, size));
    }

    /**
     * §13.2 查询流程启动表单
     */
    @GetMapping("/process/{flowKey}/start-form")
    @PreAuthorize("hasAuthority('bpm:api:start-form')")
    public Result<StartFormResponse> getStartForm(@PathVariable String flowKey) {
        return Result.ok(runtimeService.getStartForm(flowKey));
    }

    /**
     * §13.3 启动流程实例
     */
    @PostMapping("/process/start")
    @PreAuthorize("hasAuthority('bpm:api:start')")
    public Result<ProcessInstance> startProcess(@Valid @RequestBody StartProcessParams params) {
        return Result.ok(runtimeService.startProcess(params));
    }

    /**
     * §13.4 列出我的待办任务
     *
     * <p>{@code category} 精确匹配流程分类；{@code keyword} 同时模糊匹配流程名称和
     * 发起人姓名（二者取并集）。两个条件都可选，同时传时按 AND 组合。
     */
    @GetMapping("/tasks")
    @PreAuthorize("hasAuthority('bpm:api:tasks')")
    public Result<PageResponse<TaskItem>> listTasks(
            @RequestParam String type,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(runtimeService.listTasks(type, category, keyword, page, size));
    }

    /**
     * §13.6 审批任务
     */
    @PostMapping("/tasks/{id}/approval")
    @PreAuthorize("hasAuthority('bpm:api:approve')")
    public Result<ApprovalResult> approveTask(@PathVariable String id,
                                               @Valid @RequestBody ApprovalParams params) {
        return Result.ok(runtimeService.approve(id, params));
    }

    /**
     * §13.10 认领任务（签收）—— 处理人置为当前登录用户
     */
    @PostMapping("/tasks/{id}/claim")
    @PreAuthorize("hasAuthority('bpm:api:claim')")
    public Result<ClaimResult> claimTask(@PathVariable String id) {
        return Result.ok(runtimeService.claim(id));
    }

    /**
     * §13.5 查询任务详情
     */
    @GetMapping("/tasks/{id}")
    @PreAuthorize("hasAuthority('bpm:api:task-detail')")
    @Deprecated
    public Result<TaskItem> getTask(@PathVariable String id) {
        return Result.ok(runtimeService.getTask(id));
    }

    /**
     * §13.7 按流程实例查询当前活动 userTask
     */
    @GetMapping("/process/{instanceId}/current-task")
    @PreAuthorize("hasAuthority('bpm:api:current-task')")
    @Deprecated
    public Result<CurrentTaskResponse> getCurrentTask(@PathVariable String instanceId) {
        return Result.ok(runtimeService.getCurrentTask(instanceId));
    }

    /**
     * §13.7 设计器操作目录：返回系统全量支持的 Operation 列表
     * 流程设计器选中 userTask 节点后，「可执行操作」多选框的可选项来自此接口
     */
    @GetMapping("/operations")
    @PreAuthorize("hasAuthority('bpm:api:operations')")
    @Deprecated
    public Result<OperationsResponse> listOperations() {
        List<Operation> ops = runtimeService.listOperations();
        OperationsResponse resp = new OperationsResponse();
        resp.setOperations(ops);
        return Result.ok(resp);
    }

    /**
     * §13.11 查询流程实例当前状态（当前所在节点 / 已走过的节点 / 版本 id）
     */
    @GetMapping("/process/{instanceId}/status")
    @PreAuthorize("hasAuthority('bpm:api:instance-status')")
    @Deprecated
    public Result<ProcessInstanceStatus> getInstanceStatus(@PathVariable String instanceId) {
        return Result.ok(runtimeService.getInstanceStatus(instanceId));
    }

    /**
     * §13.13 驳回目标节点：该实例已经走过的 userTask（同一节点只保留最近一次）
     *
     * <p>驳回弹窗的可选项，不含当前待办节点。传 {@code PROC-} 前缀或裸实例 id 都可以。
     */
    @GetMapping("/process/{instanceId}/return-targets")
    @PreAuthorize("hasAuthority('bpm:api:instance-detail')")
    public Result<List<ReturnTargetData>> listReturnTargets(@PathVariable String instanceId) {
        return Result.ok(runtimeService.listReturnTargets(instanceId));
    }

    /**
     * §13.13 撤销流程实例（仅发起人）
     *
     * <p>实例置「已撤销」，未办任务全部收尾；已结束的实例不能撤销。
     */
    @PostMapping("/process/{instanceId}/cancel")
    @PreAuthorize("hasAuthority('bpm:api:instance-detail')")
    public Result<ApprovalResult> cancelInstance(
            @PathVariable String instanceId,
            @RequestBody(required = false) InstanceCancelParams params) {
        return Result.ok(runtimeService.cancelInstance(instanceId,
                params == null ? null : params.getComment()));
    }

    /**
     * §13.12 查询流程实例详情：流程抬头 + 各节点表单数据 + 当前待办任务
     *
     * <p>传 {@code PROC-} 前缀或裸实例 id 都可以。
     */
    @GetMapping("/process/{instanceId}/detail")
    @PreAuthorize("hasAuthority('bpm:api:instance-detail')")
    public Result<ProcessInstanceDetail> getInstanceDetail(@PathVariable String instanceId) {
        return Result.ok(runtimeService.getInstanceDetail(instanceId));
    }

    /**
     * §13.13 查询流程实例节点轨迹：开始节点 + 各 userTask 的处理人与起止时间
     *
     * <p>传 {@code PROC-} 前缀或裸实例 id 都可以。
     */
    @GetMapping("/process/{instanceId}/nodes")
    @PreAuthorize("hasAuthority('bpm:api:instance-nodes')")
    public Result<ProcessNodeTrace> getInstanceNodes(@PathVariable String instanceId) {
        return Result.ok(runtimeService.getInstanceNodes(instanceId));
    }

    /**
     * §13.14 查询流程图渲染数据：该实例所用版本的 BPMN XML + 各节点当前状态
     *
     * <p>传 {@code PROC-} 前缀或裸实例 id 都可以。
     */
    @GetMapping("/process/{instanceId}/diagram")
    @PreAuthorize("hasAuthority('bpm:api:instance-diagram')")
    public Result<ProcessDiagram> getInstanceDiagram(@PathVariable String instanceId) {
        return Result.ok(runtimeService.getInstanceDiagram(instanceId));
    }

    /**
     * §13.15 查询流程实例的全部附件
     *
     * <p>发起时上传的附件 {@code category=start}，审批过程中上传的 {@code category=approval}，
     * 按「发起 → 各审批节点」的顺序返回。传 {@code PROC-} 前缀或裸实例 id 都可以。
     */
    @GetMapping("/process/{instanceId}/attachments")
    @PreAuthorize("hasAuthority('bpm:api:file:view')")
    public Result<ProcessAttachments> listInstanceAttachments(@PathVariable String instanceId) {
        return Result.ok(runtimeService.getInstanceAttachments(instanceId));
    }
}