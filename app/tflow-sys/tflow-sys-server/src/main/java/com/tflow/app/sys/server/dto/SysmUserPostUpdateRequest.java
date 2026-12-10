package com.tflow.app.sys.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.util.Date;

/**
 * 更新任职记录 —— docs/API.md §16.6.3。
 *
 * <p>未传的字段保持原值；{@code endAt} 传 {@code null} 表示恢复在职。
 */
@Data
public class SysmUserPostUpdateRequest {

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final FieldPresence presence = new FieldPresence();

    private Date startAt;

    private Date endAt;

    private Integer status;

    public void setEndAt(Date endAt) {
        this.endAt = endAt;
        presence.mark("endAt");
    }

    /**
     * {@code endAt} 是否出现在请求体里
     */
    public boolean hasEndAt() {
        return presence.has("endAt");
    }
}
