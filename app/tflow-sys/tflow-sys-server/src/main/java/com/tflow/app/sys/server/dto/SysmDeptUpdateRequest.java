package com.tflow.app.sys.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 更新部门 —— docs/API.md §16.1.3。
 *
 * <p>未传的字段保持原值。{@code parentId} 传 {@code null} 视为提到顶级（等价于 0）。
 */
@Data
public class SysmDeptUpdateRequest {

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final FieldPresence presence = new FieldPresence();

    private Long parentId;

    private String deptName;

    private String deptCode;

    private String shortName;

    private String deptType;

    private String phone;

    private String fax;

    private String address;

    private String remark;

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
