package com.tflow.app.sys.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 更新当前登录用户的基本信息 —— docs/API.md §1.12 {@code PUT /api/currentUser}。
 *
 * <p>字段不传表示不修改；{@code phone} 显式传 {@code null} 表示清空。
 * 用 {@link FieldPresence} 区分「字段缺失」和「字段显式传 null」——
 * 这俩对手机号的业务含义正好相反。
 */
@Data
public class CurrentUserUpdateRequest {

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final FieldPresence presence = new FieldPresence();

    /**
     * 姓名 —— 去掉首尾空格后不能为空
     */
    private String displayName;

    /**
     * 邮箱 —— 需符合邮箱格式
     */
    private String email;

    /**
     * 手机号 —— 非空时需为 11 位、以 {@code 1} 开头；传 {@code null} 表示清空
     */
    private String phone;

    public void setPhone(String phone) {
        this.phone = phone;
        presence.mark("phone");
    }

    /**
     * {@code phone} 是否出现在请求体里（区分「没传」和「传了 null」）
     */
    public boolean hasPhone() {
        return presence.has("phone");
    }
}
