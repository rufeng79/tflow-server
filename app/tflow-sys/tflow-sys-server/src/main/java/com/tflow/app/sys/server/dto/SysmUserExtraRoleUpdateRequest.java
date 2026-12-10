package com.tflow.app.sys.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.Date;
import java.util.List;

/**
 * 更新额外角色 —— docs/API.md §16.8.3。
 *
 * <p>未传的字段保持原值，显式传 {@code null} 有各自语义：
 * <ul>
 *   <li>{@code expireAt = null} —— 改为永久有效</li>
 *   <li>{@code dataScope = null} —— 取消覆盖，回到岗位配置（部门一并清空）</li>
 * </ul>
 */
@Data
public class SysmUserExtraRoleUpdateRequest {

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final FieldPresence presence = new FieldPresence();

    private Long postId;

    private String dataScope;

    private List<Long> dataScopeDeptIds;

    private Date expireAt;

    public void setPostId(Long postId) {
        this.postId = postId;
        presence.mark("postId");
    }

    public void setDataScope(String dataScope) {
        this.dataScope = dataScope;
        presence.mark("dataScope");
    }

    public void setDataScopeDeptIds(List<Long> dataScopeDeptIds) {
        this.dataScopeDeptIds = dataScopeDeptIds;
        presence.mark("dataScopeDeptIds");
    }

    public void setExpireAt(Date expireAt) {
        this.expireAt = expireAt;
        presence.mark("expireAt");
    }

    /**
     * {@code postId} 是否出现在请求体里
     */
    public boolean hasPostId() {
        return presence.has("postId");
    }

    /**
     * {@code dataScope} 是否出现在请求体里
     */
    public boolean hasDataScope() {
        return presence.has("dataScope");
    }

    /**
     * {@code dataScopeDeptIds} 是否出现在请求体里
     */
    public boolean hasDataScopeDeptIds() {
        return presence.has("dataScopeDeptIds");
    }

    /**
     * {@code expireAt} 是否出现在请求体里
     */
    public boolean hasExpireAt() {
        return presence.has("expireAt");
    }
}
