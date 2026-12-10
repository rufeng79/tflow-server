package com.tflow.app.sys.server.dto;

import lombok.Data;

import java.util.Date;

/**
 * 快照重建时的中间行：用户某条授权关系的来源。
 *
 * <p>{@code expireAt} 只有「直授的额外角色」才有值；岗位带来的角色是永久的（{@code null}）。
 */
@Data
public class UserRoleRelation {

    private Long userId;

    private Long roleId;

    private Date expireAt;
}
