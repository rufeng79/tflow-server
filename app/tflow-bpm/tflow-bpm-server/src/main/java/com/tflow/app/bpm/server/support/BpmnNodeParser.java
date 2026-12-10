package com.tflow.app.bpm.server.support;

import com.tflow.app.bpm.server.entity.BpmnNodeCandidate;
import com.tflow.app.bpm.server.entity.BpmnProcessDefNode;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExtensionAttribute;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.FlowElement;
import org.flowable.bpmn.model.FlowElementsContainer;
import org.flowable.bpmn.model.MultiInstanceLoopCharacteristics;
import org.flowable.bpmn.model.SubProcess;
import org.flowable.bpmn.model.UserTask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把 BPMN XML 解析成节点配置 —— 部署时用。
 *
 * <p>XML 由 Flowable 自己解析成 {@link BpmnModel}（{@code repositoryService.getBpmnModel}），
 * 这里只做「模型 → 表字段」的映射：
 * <ul>
 *   <li>办理人：{@code flowable:assignee} / {@code flowable:candidateUsers} / {@code flowable:candidateGroups}</li>
 *   <li>会签：{@code bpmn:multiInstanceLoopCharacteristics}（集合、循环变量、完成条件、并行 / 串行）</li>
 *   <li>表单：{@code flowable:formKey}</li>
 *   <li>自定义属性：节点上的 flowable 扩展属性 + {@code extensionElements} 里的自定义元素</li>
 * </ul>
 *
 * <p>候选组的来源类型看扩展元素 {@code flowable:candidateGroupType}：
 * {@code position} 是职务、{@code level} 是职级；设计器已不再提供候选角色，
 * 老流程上残留的 {@code role} 按「未知」入库（进池子、可认领，但不参与自动指派）。
 */
@Slf4j
public final class BpmnNodeParser {

    /**
     * 候选来源类型扩展元素：position = 职务，level = 职级
     */
    public static final String EXT_CANDIDATE_GROUP_TYPE = "candidateGroupType";

    /**
     * 候选来源组织类型扩展元素（发起人所在的公司 / 子公司 / 顶级部门 / 当前部门）
     *
     * <p>取值：{@code company} 公司、{@code subsidiary} 子公司、{@code topDept} 顶级部门、{@code dept} 当前部门。
     */
    public static final String EXT_CANDIDATE_GROUP_ORG_TYPE = "candidateGroupOrgType";

    /**
     * 自定义审核按钮扩展元素（可多个）
     */
    public static final String EXT_OPERATION = "operation";

    /**
     * 节点上的「可执行操作」属性，逗号分隔的 code 集合
     */
    private static final String ATTR_OPERATIONS = "operations";

    /**
     * 驳回操作码 —— 节点允许的操作里有它，就说明允许驳回
     */
    private static final String OPERATION_REJECT = "reject";

    /**
     * 退回操作码 —— 节点允许的操作里有它，就说明允许退回
     */
    private static final String OPERATION_RETURN = "return";

    private BpmnNodeParser() {
    }

    /**
     * 解析出流程里全部的用户任务节点（含子流程里的）
     */
    public static List<ParsedNode> parse(BpmnModel model) {
        List<ParsedNode> nodes = new ArrayList<>();
        if (model == null || model.getMainProcess() == null) {
            return nodes;
        }
        collect(model.getMainProcess(), nodes);
        return nodes;
    }

    private static void collect(FlowElementsContainer process, List<ParsedNode> nodes) {
        for (FlowElement element : process.getFlowElements()) {
            if (element instanceof UserTask userTask) {
                nodes.add(parseUserTask(userTask));
            } else if (element instanceof SubProcess subProcess) {
                collect(subProcess, nodes);
            }
        }
    }

    private static ParsedNode parseUserTask(UserTask userTask) {
        String assignee = userTask.getAssignee();
        Map<String, Object> extension = readExtension(userTask);

        String candidateGroupType = stringValue(extension.get(EXT_CANDIDATE_GROUP_TYPE));
        int groupType = candidateTypeOf(candidateGroupType);

        List<ParsedCandidate> candidates = new ArrayList<>();
        if (userTask.getCandidateUsers() != null) {
            for (String user : userTask.getCandidateUsers()) {
                if (user != null && !user.isBlank()) {
                    candidates.add(new ParsedCandidate(BpmnNodeCandidate.TYPE_USER, user.trim(), null));
                }
            }
        }
        if (userTask.getCandidateGroups() != null) {
            for (String group : userTask.getCandidateGroups()) {
                if (group == null || group.isBlank()) {
                    continue;
                }
                String value = group.trim();
                if (groupType == BpmnNodeCandidate.TYPE_POSITION && !isNumeric(value)) {
                    // 老流程的候选职务存的是 posCode（如 hr_supervisor），现在的口径是 position.id。
                    // 部署不拦，但要留痕：这类候选运行时解析不出人，节点会被当成「找不到处理人」跳过
                    log.warn("候选职务不是职务 id，运行时匹配不到处理人，请在设计器重新选择职务: task={}, value={}",
                            userTask.getId(), value);
                }
                candidates.add(new ParsedCandidate(groupType, value, null));
            }
        }

        MultiInstanceLoopCharacteristics loop = userTask.getLoopCharacteristics();
        boolean multiInstance = loop != null;
        String collection = null;
        String elementVar = null;
        String completionCondition = null;
        String instanceType = null;
        if (loop != null) {
            collection = loop.getCollectionString() != null
                    ? loop.getCollectionString()
                    : loop.getInputDataItem();
            elementVar = loop.getElementVariable();
            completionCondition = loop.getCompletionCondition();
            instanceType = loop.isSequential() ? "sequential" : "parallel";
        }

        Set<String> operations = parseOperations(userTask);

        return new ParsedNode(
                userTask.getId(),
                userTask.getId(),
                userTask.getName() != null ? userTask.getName() : userTask.getId(),
                "userTask",
                resolveAssigneeType(assignee),
                assignee,
                multiInstance,
                collection,
                elementVar,
                completionCondition,
                instanceType,
                userTask.getFormKey(),
                extension,
                operations.isEmpty() || operations.contains(OPERATION_REJECT),
                operations.isEmpty() || operations.contains(OPERATION_RETURN),
                candidates);
    }

    /**
     * 审批人类型：表达式 / 固定用户 / 候选池
     */
    private static String resolveAssigneeType(String assignee) {
        if (assignee != null && !assignee.isBlank()) {
            return assignee.contains("${")
                    ? BpmnProcessDefNode.ASSIGNEE_TYPE_EXPRESSION
                    : BpmnProcessDefNode.ASSIGNEE_TYPE_FIXED;
        }
        // 没写办理人 —— 走候选池
        return BpmnProcessDefNode.ASSIGNEE_TYPE_EMPTY;
    }

    /**
     * 是否纯数字 —— 候选职务的口径是 {@code position.id}，老流程存的是 posCode
     */
    private static boolean isNumeric(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * 节点上允许的操作 code 集合（{@code flowable:operations}）
     */
    private static Set<String> parseOperations(UserTask userTask) {
        List<ExtensionAttribute> attrs = userTask.getAttributes() == null
                ? null : userTask.getAttributes().get(ATTR_OPERATIONS);
        if (attrs == null) {
            return Set.of();
        }
        for (ExtensionAttribute attr : attrs) {
            if (!"flowable".equals(attr.getNamespacePrefix())) {
                continue;
            }
            String value = attr.getValue();
            if (value == null || value.isBlank()) {
                return Set.of();
            }
            Set<String> codes = new java.util.LinkedHashSet<>();
            for (String raw : value.split(",")) {
                String code = raw.trim();
                if (!code.isEmpty()) {
                    codes.add(code);
                }
            }
            return codes;
        }
        return Set.of();
    }

    /**
     * 候选组来源类型（设计器里的 {@code candidateGroupType}）→ 候选类型码。
     *
     * <p>{@code position} 职务、{@code level} 职级；其余（历史流程上的 {@code role} 候选角色）返回
     * {@link BpmnNodeCandidate#TYPE_UNKNOWN}，候选仍然进池子、认领照常能匹配，但不参与自动指派 ——
     * 部署解析（本类）与运行时投影（{@code BizTaskWriter}）共用同一份映射。
     */
    public static int candidateTypeOf(String candidateGroupType) {
        if ("position".equalsIgnoreCase(candidateGroupType)) {
            return BpmnNodeCandidate.TYPE_POSITION;
        }
        if ("level".equalsIgnoreCase(candidateGroupType)) {
            return BpmnNodeCandidate.TYPE_LEVEL;
        }
        // 只在 debug 记一笔：这个方法每个任务创建都会走一次，warn 会把日志刷爆；
        // 真正需要人处理的时候由 CandidateAssigneeResolver 打 error
        log.debug("候选组来源类型无法识别（历史「候选角色」配置？），按未知处理: candidateGroupType={}",
                candidateGroupType);
        return BpmnNodeCandidate.TYPE_UNKNOWN;
    }

    /**
     * 节点上的自定义扩展属性：
     * <ul>
     *   <li>flowable 命名空间的自定义属性（如 {@code operations}、{@code resultVariable}）</li>
     *   <li>{@code extensionElements} 里的自定义元素（{@code candidateGroupType}、
     *       {@code candidateGroupOrgType}、{@code operation} 等）</li>
     * </ul>
     */
    private static Map<String, Object> readExtension(UserTask userTask) {
        Map<String, Object> extension = new LinkedHashMap<>();
        if (userTask.getAttributes() != null) {
            for (List<ExtensionAttribute> attrs : userTask.getAttributes().values()) {
                for (ExtensionAttribute attr : attrs) {
                    if (!"flowable".equals(attr.getNamespacePrefix())) {
                        continue;
                    }
                    extension.put(attr.getName(), attr.getValue());
                }
            }
        }
        if (userTask.getExtensionElements() != null) {
            for (Map.Entry<String, List<ExtensionElement>> entry : userTask.getExtensionElements().entrySet()) {
                List<ExtensionElement> elements = entry.getValue();
                if (elements == null || elements.isEmpty()) {
                    continue;
                }
                if (elements.size() == 1) {
                    extension.put(entry.getKey(), elementValue(elements.get(0)));
                } else {
                    List<Object> values = new ArrayList<>();
                    for (ExtensionElement element : elements) {
                        values.add(elementValue(element));
                    }
                    extension.put(entry.getKey(), values);
                }
            }
        }
        return extension;
    }

    /**
     * 扩展元素的值：有属性就取属性Map，没有就取文本
     */
    private static Object elementValue(ExtensionElement element) {
        Map<String, String> attrs = new LinkedHashMap<>();
        if (element.getAttributes() != null) {
            for (List<ExtensionAttribute> list : element.getAttributes().values()) {
                for (ExtensionAttribute attr : list) {
                    attrs.put(attr.getName(), attr.getValue());
                }
            }
        }
        if (!attrs.isEmpty()) {
            return attrs;
        }
        String text = element.getElementText();
        return text == null ? "" : text;
    }

    private static String stringValue(Object value) {
        return value instanceof String s ? s : null;
    }

    /**
     * 解析出来的一个用户任务节点
     *
     * @param extension 节点上的自定义扩展属性（写 {@code extension_json}）
     * @param candidates 候选审批人配置
     */
    public record ParsedNode(
            String nodeId,
            String nodeKey,
            String nodeName,
            String nodeType,
            String assigneeType,
            String assigneeValue,
            boolean multiInstance,
            String multiCollection,
            String multiElementVar,
            String multiCompletionCondition,
            String multiInstanceType,
            String formKey,
            Map<String, Object> extension,
            boolean allowReject,
            boolean allowBack,
            List<ParsedCandidate> candidates) {
    }

    /**
     * 候选审批人
     *
     * @param type 1 用户 / 2 角色 / 3 职务
     */
    public record ParsedCandidate(int type, String value, String desc) {
    }
}
