package com.tflow.app.sys.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.time.LocalDate;

/**
 * 更新商户 —— docs/API.md §16.10.3。
 *
 * <p>未传的字段保持原值。{@code expireTime} 传 {@code null} 视为改成长期有效，
 * 所以这个字段要区分「没传」和「显式传 null」——用 {@link FieldPresence} 记录。
 */
@Data
public class SysmTenantUpdateRequest {

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final FieldPresence presence = new FieldPresence();

    private String tenantName;

    private String tenantCode;

    private String contactName;

    private String contactPhone;

    private String email;

    private String logo;

    private String address;

    private String businessLicense;

    /**
     * 状态：1 正常 0 禁用 -1 注销
     */
    private Integer status;

    /**
     * 到期时间，传 null 表示改为长期有效
     */
    private LocalDate expireTime;

    private String remark;

    public void setExpireTime(LocalDate expireTime) {
        this.expireTime = expireTime;
        presence.mark("expireTime");
    }

    /**
     * {@code expireTime} 是否出现在请求体里
     */
    public boolean hasExpireTime() {
        return presence.has("expireTime");
    }
}
