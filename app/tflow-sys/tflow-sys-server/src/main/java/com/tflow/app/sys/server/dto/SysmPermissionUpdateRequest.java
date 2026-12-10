package com.tflow.app.sys.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 更新权限 —— docs/API.md §16.5.5。
 *
 * <p>只覆盖请求体里真正带上的字段；{@code parentId} 传 {@code null} 表示提到顶级。
 */
@Data
public class SysmPermissionUpdateRequest {

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final FieldPresence presence = new FieldPresence();

    private String permCode;

    private String permName;

    private String permType;

    /**
     * 归属的 client —— 对应 {@code sys_oauth_client.id}。
     *
     * <p>省略表示不修改；改 client 会把这条权限移到另一个 client 的作用域下。
     */
    private Long clientId;

    /**
     * 是否只能平台使用：1-是，0-否；省略表示不修改。
     *
     * <p>只有平台租户（tenant_id = 1）能改这个字段。
     */
    private Integer isPlatformOnly;

    private Long parentId;

    private String icon;

    private String component;

    private String path;

    private String httpMethod;

    private Integer sort;

    public void setParentId(Long parentId) {
        this.parentId = parentId;
        presence.mark("parentId");
    }

    /**
     * {@code parentId} 是否出现在请求体里
     */
    public boolean hasParentId() {
        return presence.has("parentId");
    }
}
