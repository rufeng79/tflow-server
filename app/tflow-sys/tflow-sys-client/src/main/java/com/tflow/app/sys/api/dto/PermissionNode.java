package com.tflow.app.sys.api.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.ArrayList;
import java.util.List;

/**
 * 权限树节点 —— docs/API.md §16.5.7 {@code GET /api/{appName}/menus}。
 *
 * <p>sys-server 组装好树，资源服务器的 {@code MenuTreeFilter} 原样透给前端，
 * 中途不再拆装，所以这个类必须放在 api 模块里两端共用。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PermissionNode extends PermissionInfo {

    private List<PermissionNode> children = new ArrayList<>();
}
