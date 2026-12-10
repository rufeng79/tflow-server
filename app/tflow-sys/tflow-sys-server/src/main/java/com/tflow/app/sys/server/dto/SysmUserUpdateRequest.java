package com.tflow.app.sys.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 更新用户 —— docs/API.md §16.3.5。
 *
 * <p>未传的字段保持原值；{@code deptId} / {@code leaderId} 传 {@code null} 表示清空。
 */
@Data
public class SysmUserUpdateRequest {

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final FieldPresence presence = new FieldPresence();

    private String username;

    private String displayName;

    private String email;

    /**
     * 已废弃：部门由「当前登录岗位」决定，这里传了会被拒绝。
     *
     * <p>需要换部门请走岗位分配；用户自己换部门则是切换岗位。字段保留只为兼容旧版前端。
     */
    @Deprecated
    private Long deptId;

    private Long leaderId;

    private Integer status;

    public void setDeptId(Long deptId) {
        this.deptId = deptId;
        presence.mark("deptId");
    }

    public void setLeaderId(Long leaderId) {
        this.leaderId = leaderId;
        presence.mark("leaderId");
    }

    /**
     * {@code deptId} 是否出现在请求体里
     */
    public boolean hasDeptId() {
        return presence.has("deptId");
    }

    /**
     * {@code leaderId} 是否出现在请求体里
     */
    public boolean hasLeaderId() {
        return presence.has("leaderId");
    }
}
