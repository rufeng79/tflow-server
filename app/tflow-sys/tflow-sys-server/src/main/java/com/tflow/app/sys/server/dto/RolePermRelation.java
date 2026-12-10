package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 快照重建时的中间行：角色带了哪些权限。
 */
@Data
public class RolePermRelation {

    private Long roleId;

    private Long permId;
}
