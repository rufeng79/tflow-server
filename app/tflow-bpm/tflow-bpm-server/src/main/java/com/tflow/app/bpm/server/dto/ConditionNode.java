package com.tflow.app.bpm.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;

import java.util.List;

/**
 * 设计器保存的流转条件（{@code flowable:ConditionConfig}）在服务端的结构。
 *
 * <p>与前端 {@code conditionModel.ts} 的 {@code ConditionNode} 一一对应，
 * 一个节点要么是分组（{@code kind=group}，带 {@code logic} 与 {@code children}），
 * 要么是一条条件（{@code kind=rule}，带变量名 / 操作 / 值）。
 *
 * <p>{@code id / fieldKey / source / valueLabel} 只用于设计器回显，求值时用不到，
 * 这里保留是为了让 JSON 能完整映射、排查问题时也能看到原始配置。
 */
@Data
public class ConditionNode {

    /** 节点类型：group 分组 / rule 单条条件 */
    public static final String KIND_GROUP = "group";

    /** 节点类型：单条条件 */
    public static final String KIND_RULE = "rule";

    private String id;

    /** group / rule */
    private String kind;

    /** 分组内各条件的连接方式：all = 且，any = 或 */
    private String logic;

    /** 子节点（仅 group 有） */
    private List<ConditionNode> children;

    /** 设计器里字段下拉的 key，仅回显用 */
    private String fieldKey;

    /** 真实流程变量名，求值时从流程变量里取这个键 */
    private String variable;

    /** 字段来源 system / form / approval，仅回显用 */
    private String source;

    /** 值类型 string / number / boolean / user */
    private String valueType;

    /** 比较方式；user 字段这里是选取维度 dept / position / level / post */
    private String operator;

    /** 比较值，多值以逗号分隔 */
    private String value;

    /** user 字段选中项的展示名，仅回显用 */
    private String valueLabel;

    /** 计算属性，不参与 JSON 序列化（否则会多出一个 {@code "group": false} 字段） */
    @JsonIgnore
    public boolean isGroup() {
        return KIND_GROUP.equals(kind);
    }
}
