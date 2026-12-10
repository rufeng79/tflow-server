package com.tflow.app.bpm.server.dto;

import com.tflow.web.i18n.I18nUtils;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 系统全量支持的操作目录。
 *
 * - §13.7 设计器目录：{@link #toDto()} 提供给 Setting 面板「可执行操作」多选框
 * - §13.6 审批入参：{@code ApprovalParams.action} 必须命中 {@link #SUPPORTED_CODES}
 *
 * 注意：本枚举是后端"白名单"。BPMN 端 userTask 节点 {@code flowable.operations} 字段里配置的
 * code 集合必须是此枚举的子集；不在此枚举里的 code 视为非法操作，§13.6 会拒绝。
 */
public enum OperationEnum {

    PASS("pass", "bpm.operation.pass", "primary", "CheckCircleOutlined"),
    REJECT("reject", "bpm.operation.reject", "danger", "CloseCircleOutlined"),
    RETURN("return", "bpm.operation.return", "default", "RollbackOutlined"),
    /** 转办：把任务处理人换成别人，原处理人不再持有该任务 */
    TRANSFER("transfer", "bpm.operation.transfer", "default", "SwapOutlined"),
    /** 代办：委派他人代办，办完回到原处理人确认（Flowable delegateTask / resolveTask） */
    DELEGATE("delegate", "bpm.operation.delegate", "default", "UserSwitchOutlined");

    /** §13.6 审批入参 action 的合法 code 集合（用于快速校验） */
    public static final Set<String> SUPPORTED_CODES = Arrays.stream(values())
            .map(OperationEnum::getCode)
            .collect(Collectors.toUnmodifiableSet());

    /**
     * code → enum 反查；非法 code 返回 null。
     * 用于解析 BPMN userTask 上 {@code flowable:operations} 属性的逗号分隔 code 列表。
     */
    public static OperationEnum fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (OperationEnum e : values()) {
            if (e.code.equals(code)) {
                return e;
            }
        }
        return null;
    }

    private final String code;
    private final String name;
    private final String buttonType;
    private final String icon;

    OperationEnum(String code, String name, String buttonType, String icon) {
        this.code = code;
        this.name = name;
        this.buttonType = buttonType;
        this.icon = icon;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return I18nUtils.msg(name);
    }

    public String getButtonType() {
        return buttonType;
    }

    public String getIcon() {
        return icon;
    }

    /** 转 DTO（§13.7 设计器目录输出） */
    public Operation toDto() {
        Operation op = new Operation();
        op.setCode(code);
        op.setName(I18nUtils.msg(name));
        op.setButtonType(buttonType);
        op.setIcon(icon);
        return op;
    }
}