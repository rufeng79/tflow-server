package com.tflow.app.bpm.server.support;

import com.tflow.app.bpm.server.dto.ConditionNode;
import com.tflow.app.bpm.server.support.expression.BpmExpressionResolver;
import com.tflow.app.bpm.server.support.expression.BpmExpressionType;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BaseElement;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.Event;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.FlowableListener;
import org.flowable.bpmn.model.ImplementationType;
import org.flowable.bpmn.model.MultiInstanceLoopCharacteristics;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.ServiceTask;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;
import org.flowable.common.engine.impl.util.io.StringStreamSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * BPMN XML 的安全校验 —— 保存版本、部署版本时都要过这里。
 *
 * <p>设计器产出的 XML 会被 Flowable 原样执行，所以不能直接信任：
 * <ol>
 *   <li><b>节点白名单</b>：只允许设计器调色板里的 6 种节点
 *       （开始 / 结束 / 用户任务 / 服务任务 / 排他网关 / 并行网关）。
 *       ScriptTask、CallActivity、子流程、边界事件等一律拒绝 —— 它们能执行任意脚本或外部流程。</li>
 *   <li><b>表达式白名单</b>：非流转条件的 {@code ${...}}（处理人 / 候选人 / 会签集合 / 完成条件）
 *       只能是设计器生成的 {@code ${'{"expressionType":"...","params":{...}}'}} 信封，
 *       手写 UEL 一律拒绝；信封类型还要与所在位置匹配。</li>
 *   <li><b>服务任务</b>：不允许直接写实现类 / 表达式，只能是设计器提供的服务
 *       （{@code delegateExpression="${'{"expressionType":"serviceTask:xxx",...}"}"}）；
 *       监听器的 {@code flowable:class} 只允许配置里放行的包，
 *       {@code flowable:delegateExpression} 只允许 {@code ${beanName}}，{@code flowable:expression} 直接拒绝。</li>
 *   <li><b>流转条件结构</b>：解析出 JSON 后校验类型 / 运算符 / 嵌套深度与条数。</li>
 *   <li><b>出口完整性</b>：排他网关的每条出口连线必须有流转条件或为该网关的默认分支；
 *       用户任务的处理人 / 候选人 / 候选组至少要有一个 —— 否则流程跑到节点上必然卡死。</li>
 * </ol>
 *
 * <p>注意这里<strong>不改写</strong> XML：条件表达式原样保存为
 * {@code ${'{"expressionType":"...","params":{...}}'}}，由运行期的
 * {@code BpmExpressionManager} 翻译成可执行表达式。校验和执行分开，
 * 避免「存进去的」和「跑起来的」是两份不同的东西。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BpmnSecurityValidator {

    /**
     * 设计器支持的节点类型 —— 与前端 {@code palette.ts} 的 PALETTE_NODES 对齐。
     *
     * <p>并行网关不在调色板里（面板只能选排他网关），但上下文菜单能追加、历史流程也在用，放行。
     */
    private static final Set<String> SUPPORTED_NODE_TYPES = Set.of(
            "StartEvent", "EndEvent", "UserTask", "ServiceTask",
            "ExclusiveGateway", "ParallelGateway");

    /**
     * 监听器代理表达式只允许纯 bean 名：{@code ${helloListener}}
     */
    private static final Pattern DELEGATE_BEAN_EXPR = Pattern.compile(
            "^\\$\\{\\s*[A-Za-z_][A-Za-z0-9_]*\\s*}$");

    /**
     * 条件树最大嵌套层数 / 最多条件条数 / 单个值最大长度 —— 防畸形配置拖垮引擎
     */
    private static final int MAX_CONDITION_DEPTH = 5;
    private static final int MAX_CONDITION_RULES = 100;
    private static final int MAX_VALUE_LENGTH = 2000;

    private static final Set<String> VALUE_TYPES = Set.of("string", "number", "boolean", "user");

    private static final Set<String> OPERATORS = Set.of(
            "eq", "ne", "gt", "ge", "lt", "le", "in", "nin", "contains", "notcontains",
            "dept", "position", "level", "post");

    private final BpmnXMLConverter converter = new BpmnXMLConverter();

    private final BpmExpressionResolver expressionResolver;

    /**
     * 监听器 {@code flowable:class} 允许的类名前缀（逗号分隔），为空表示不允许任何 class 实现
     */
    @Value("${bpm.security.allowed-service-class-prefixes:com.tflow.}")
    private String allowedServiceClassPrefixes = "com.tflow.";

    /**
     * 校验 BPMN XML —— 不合法直接抛 {@link BizException}（错误码 {@code BPM-400}）
     */
    public void validate(String bpmnXml) {
        if (bpmnXml == null || bpmnXml.isBlank()) {
            throw invalid("BPMN 内容为空");
        }
        BpmnModel model = parseModel(bpmnXml);
        List<Process> processes = model.getProcesses();
        if (processes == null || processes.isEmpty()) {
            throw invalid("BPMN 缺少主流程定义");
        }
        for (Process process : processes) {
            // 流程级事件监听器 UI 上配不出来，且能监听所有引擎事件 —— 直接拒绝
            if (process.getEventListeners() != null && !process.getEventListeners().isEmpty()) {
                throw invalid("流程「" + display(process) + "」不支持事件监听器");
            }
            checkListeners(process.getExecutionListeners(), process);

            for (FlowElement element : process.getFlowElements()) {
                if (element instanceof SequenceFlow flow) {
                    checkCondition(flow);
                    continue;
                }
                if (element instanceof FlowNode node) {
                    checkNode(node);
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // 结构校验
    // ------------------------------------------------------------------

    private BpmnModel parseModel(String bpmnXml) {
        try {
            // safeBpmnXml = true：禁 DOCTYPE / 外部实体，防 XXE
            return converter.convertToBpmnModel(new StringStreamSource(bpmnXml), true, true);
        } catch (Exception e) {
            log.warn("BPMN XML 解析失败: {}", e.getMessage());
            throw invalid("BPMN XML 格式不合法：" + rootMessage(e));
        }
    }

    private void checkNode(FlowNode node) {
        String type = node.getClass().getSimpleName();
        if (!SUPPORTED_NODE_TYPES.contains(type)) {
            throw invalid("节点「" + display(node) + "」的类型 " + type
                    + " 不在允许范围内（仅支持开始节点、结束节点、用户任务、服务任务、排他网关、并行网关）");
        }

        if (node instanceof StartEvent start) {
            requireNoEventDefinition(start, "开始");
            return;
        }
        if (node instanceof EndEvent end) {
            requireNoEventDefinition(end, "结束");
            return;
        }
        if (node instanceof UserTask userTask) {
            checkUserTask(userTask);
            return;
        }
        if (node instanceof ServiceTask serviceTask) {
            checkServiceTask(serviceTask);
            return;
        }
        if (node instanceof ExclusiveGateway gateway) {
            checkExclusiveGateway(gateway);
        }
        // 并行网关没有额外配置，类型命中即可
    }

    /**
     * 排他网关：每条出口连线要么有流转条件，要么是网关的默认分支。
     *
     * <p>排他网关按顺序求值条件，全都不成立时才走 {@code default}；两者都没有的话
     * 引擎会抛「No outgoing sequence flow ... found」，流程直接卡在这个节点上，
     * 所以必须在保存时就拦下。
     */
    private void checkExclusiveGateway(ExclusiveGateway gateway) {
        String name = display(gateway);
        List<SequenceFlow> outgoing = gateway.getOutgoingFlows();
        if (outgoing == null || outgoing.isEmpty()) {
            throw invalid("排他网关「" + name + "」没有任何出口连线");
        }

        String defaultFlowId = gateway.getDefaultFlow();
        boolean defaultMatched = false;
        for (SequenceFlow flow : outgoing) {
            if (flow.getId().equals(defaultFlowId)) {
                defaultMatched = true;
                continue;
            }
            if (isBlank(flow.getConditionExpression())) {
                throw invalid("排他网关「" + name + "」的出口连线「" + display(flow)
                        + "」没有流转条件，请给它配置条件，或把它设为默认分支");
            }
        }

        // default 指向的连线不在这条网关的出口上：属性已失效，运行期会静默走不到任何分支
        if (!isBlank(defaultFlowId) && !defaultMatched) {
            throw invalid("排他网关「" + name + "」的默认分支 " + defaultFlowId + " 不是它的出口连线");
        }
    }

    /**
     * 只允许「空」事件：定时 / 消息 / 信号 / 错误 / 终止都会绕过人工审批
     */
    private void requireNoEventDefinition(Event event, String kind) {
        if (event.getEventDefinitions() != null && !event.getEventDefinitions().isEmpty()) {
            throw invalid(kind + "节点「" + display(event) + "」不支持事件定义"
                    + "（定时 / 消息 / 信号 / 错误 / 终止等），只能是普通" + kind + "节点");
        }
    }

    private void checkUserTask(UserTask task) {
        if (task.isForCompensation()) {
            throw invalid("节点「" + display(task) + "」不支持补偿处理");
        }
        // 处理人 / 候选人 / 候选组一个都没有 = 没有人能办理这个节点，流程一到这里就死住
        if (isBlank(task.getAssignee())
                && hasNoValue(task.getCandidateUsers())
                && hasNoValue(task.getCandidateGroups())) {
            throw invalid("节点「" + display(task) + "」还没有指定办理人，"
                    + "处理人、候选人、候选组至少配置一个");
        }
        checkExpression(task.getAssignee(), "节点「" + display(task) + "」的处理人",
                BpmExpressionType.Category.USER_TASK);
        checkExpressions(task.getCandidateUsers(), "节点「" + display(task) + "」的候选人",
                BpmExpressionType.Category.USER_TASK);
        checkExpressions(task.getCandidateGroups(), "节点「" + display(task) + "」的候选组",
                BpmExpressionType.Category.USER_TASK);
        checkListeners(task.getTaskListeners(), task);
        checkListeners(task.getExecutionListeners(), task);

        MultiInstanceLoopCharacteristics multi = task.getLoopCharacteristics();
        if (multi != null) {
            checkExpression(multi.getCollectionString(), "节点「" + display(task) + "」的会签集合",
                    BpmExpressionType.Category.MULTI_INSTANCE_COLLECTION);
            checkExpression(multi.getCompletionCondition(), "节点「" + display(task) + "」的会签完成条件",
                    BpmExpressionType.Category.MULTI_INSTANCE_COMPLETION);
        }
    }

    private void checkServiceTask(ServiceTask task) {
        if (task.getSkipExpression() != null && !task.getSkipExpression().isBlank()) {
            throw invalid("节点「" + display(task) + "」不支持跳过表达式");
        }
        String where = "服务任务「" + display(task) + "」";
        if (task.getImplementation() == null || task.getImplementation().isBlank()) {
            throw invalid(where + "还没有选择要执行的服务");
        }
        // 服务任务只能从设计器提供的服务里选，实现类 / 表达式都是现成的 RCE 入口，一律不收
        if (!ImplementationType.IMPLEMENTATION_TYPE_DELEGATEEXPRESSION.equals(task.getImplementationType())) {
            throw invalid(where + "只能使用设计器提供的服务，不支持直接配置实现类或表达式");
        }
        expressionResolver.checkServiceTask(task.getImplementation(), where);
        checkListeners(task.getExecutionListeners(), task);
    }

    /**
     * 监听器的实现方式白名单
     *
     * <p>{@code flowable:class} 会被反射实例化，{@code flowable:expression} 是任意 UEL ——
     * 两者都是现成的 RCE 入口，必须按类型分别限制。
     */
    private void checkListenerImplementation(String implementationType, String implementation, String where) {
        if (implementation == null || implementation.isBlank() || implementationType == null) {
            throw invalid(where + "没有配置实现类或代理表达式");
        }

        if (ImplementationType.IMPLEMENTATION_TYPE_CLASS.equals(implementationType)) {
            if (!classAllowed(implementation)) {
                throw invalid(where + "的实现类 " + implementation + " 不在允许范围内");
            }
        } else if (ImplementationType.IMPLEMENTATION_TYPE_DELEGATEEXPRESSION.equals(implementationType)) {
            if (!DELEGATE_BEAN_EXPR.matcher(implementation).matches()) {
                throw invalid(where + "的代理表达式只能是 ${beanName} 形式");
            }
        } else if (ImplementationType.IMPLEMENTATION_TYPE_EXPRESSION.equals(implementationType)) {
            throw invalid(where + "不支持表达式实现 —— 请改用实现类或代理表达式");
        } else {
            throw invalid(where + "的实现方式 " + implementationType + " 不在允许范围内");
        }
    }

    private boolean classAllowed(String className) {
        if (allowedServiceClassPrefixes == null || allowedServiceClassPrefixes.isBlank()) {
            return false;
        }
        for (String prefix : allowedServiceClassPrefixes.split(",")) {
            String trimmed = prefix.trim();
            if (!trimmed.isEmpty() && className.startsWith(trimmed)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 执行监听器：实现方式与 ServiceTask 同一套白名单
     */
    private void checkListeners(List<? extends FlowableListener> listeners, BaseElement owner) {
        if (listeners == null) {
            return;
        }
        String where = "「" + display(owner) + "」的监听器";
        for (FlowableListener listener : listeners) {
            checkListenerImplementation(listener.getImplementationType(), listener.getImplementation(), where);
        }
    }

    /**
     * 校验一段可能带 {@code ${...}} 的值。
     *
     * <p>不带表达式（纯 id / 姓名）时直接放过；带表达式时只认设计器生成的 JSON 信封，
     * 且信封类型必须属于这里允许的类别。流转条件不走这里 —— 它有自己的结构校验，
     * 见 {@link #checkCondition}。
     */
    private void checkExpression(String value, String where,
                                 BpmExpressionType.Category... allowed) {
        expressionResolver.checkExpression(value, where, allowed);
    }

    private void checkExpressions(List<String> values, String where,
                                  BpmExpressionType.Category... allowed) {
        if (values == null) {
            return;
        }
        for (String value : values) {
            checkExpression(value, where, allowed);
        }
    }

    // ------------------------------------------------------------------
    // 流转条件：解析信封 → 结构校验
    // ------------------------------------------------------------------

    private void checkCondition(SequenceFlow flow) {
        String expression = flow.getConditionExpression();
        if (expression == null || expression.isBlank()) {
            return;
        }
        String flowName = display(flow);
        ConditionNode config = expressionResolver.readCondition(expression, "连线「" + flowName + "」");
        checkConditionGroup(config, flowName);
    }

    /**
     * 条件树结构校验：分组 / 规则字段都是白名单，深度与条数有上限
     */
    private void checkConditionGroup(ConditionNode node, String flow) {
        int[] rules = {0};
        checkGroup(node, flow, 1, rules);
    }

    private void checkGroup(ConditionNode node, String flow, int depth, int[] rules) {
        if (depth > MAX_CONDITION_DEPTH) {
            throw invalid("连线「" + flow + "」的流转条件嵌套超过 " + MAX_CONDITION_DEPTH + " 层");
        }
        if (!ConditionNode.KIND_GROUP.equals(node.getKind())) {
            throw invalid("连线「" + flow + "」的流转条件最外层必须是条件组");
        }
        if (!"all".equals(node.getLogic()) && !"any".equals(node.getLogic())) {
            throw invalid("连线「" + flow + "」的条件组连接方式只能是 all / any");
        }
        if (node.getChildren() == null || node.getChildren().isEmpty()) {
            throw invalid("连线「" + flow + "」的条件组没有任何条件");
        }
        for (ConditionNode child : node.getChildren()) {
            if (child == null) {
                throw invalid("连线「" + flow + "」的流转条件里有空节点");
            }
            if (child.isGroup()) {
                checkGroup(child, flow, depth + 1, rules);
                continue;
            }
            rules[0]++;
            if (rules[0] > MAX_CONDITION_RULES) {
                throw invalid("连线「" + flow + "」的流转条件超过 " + MAX_CONDITION_RULES + " 条");
            }
            checkRule(child, flow);
        }
    }

    private void checkRule(ConditionNode rule, String flow) {
        if (!ConditionNode.KIND_RULE.equals(rule.getKind())) {
            throw invalid("连线「" + flow + "」的流转条件节点类型只能是 group / rule");
        }
        String variable = rule.getVariable();
        if (variable == null || variable.isBlank() || variable.length() > 128) {
            throw invalid("连线「" + flow + "」的条件缺少变量名或变量名过长");
        }
        if (variable.chars().anyMatch(Character::isISOControl)) {
            throw invalid("连线「" + flow + "」的条件变量名含非法字符");
        }
        if (!VALUE_TYPES.contains(defaultIfBlank(rule.getValueType(), "string"))) {
            throw invalid("连线「" + flow + "」的条件值类型 " + rule.getValueType() + " 不支持");
        }
        if (!OPERATORS.contains(defaultIfBlank(rule.getOperator(), "eq"))) {
            throw invalid("连线「" + flow + "」的条件运算符 " + rule.getOperator() + " 不支持");
        }
        if (rule.getValue() == null || rule.getValue().isBlank()) {
            throw invalid("连线「" + flow + "」的条件缺少比较值");
        }
        if (rule.getValue().length() > MAX_VALUE_LENGTH) {
            throw invalid("连线「" + flow + "」的条件比较值过长");
        }
    }

    // ------------------------------------------------------------------
    // 小工具
    // ------------------------------------------------------------------

    /**
     * 展示名：{@code BaseElement} 本身没有 name，只有流程与流元素有
     */
    private static String display(BaseElement element) {
        String name = element instanceof FlowElement flow ? flow.getName()
                : element instanceof Process process ? process.getName()
                : null;
        return name == null || name.isBlank() ? "#" + element.getId() : name;
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 候选人 / 候选组：null、空列表、只剩空白串都算没配 */
    private static boolean hasNoValue(List<String> values) {
        return values == null || values.stream().allMatch(v -> v == null || v.isBlank());
    }

    private static String abbreviate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 120 ? value : value.substring(0, 120) + "...";
    }

    private static String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName() : abbreviate(message);
    }

    private static BizException invalid(String message) {
        return new BizException("BPM-400", message);
    }
}
