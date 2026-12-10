package com.tflow.app.sys.server.response;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.ArrayList;
import java.util.List;

/**
 * 部门树节点 —— docs/API.md §16.1.1 {@code GET /api/sys-server/depts}。
 *
 * <p>叶子节点的 {@code children} 为空数组（不返回 null）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysmDeptNode extends SysmDeptResponse {

    private List<SysmDeptNode> children = new ArrayList<>();
}
