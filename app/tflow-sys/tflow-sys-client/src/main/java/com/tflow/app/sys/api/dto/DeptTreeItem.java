package com.tflow.app.sys.api.dto;

import lombok.Data;

/**
 * 部门树里的一个节点（扁平）—— 供其它模块在内存里拼树 / 算子树。
 *
 * <p>只带结构字段，不带创建人、更新时间这类管理信息：调用方要么用来展开「某部门及其下级」，
 * 要么用来画下拉树。
 */
@Data
public class DeptTreeItem {

    private Long id;

    /**
     * 上级部门 id；顶级节点的 {@code parentId} 是 {@code 0}
     */
    private Long parentId;

    private String deptName;

    private String deptCode;

    /**
     * 机构类型：{@code company} 公司 / {@code subsidiary} 子公司 / {@code dept} 部门
     */
    private String deptType;

    /**
     * 同级排序
     */
    private Integer sort;
}
