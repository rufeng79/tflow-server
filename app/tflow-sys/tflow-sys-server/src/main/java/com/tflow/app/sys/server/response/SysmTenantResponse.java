package com.tflow.app.sys.server.response;

import lombok.Data;

import java.time.LocalDate;
import java.util.Date;

/**
 * 商户 —— docs/API.md §16.10.1。
 *
 * <p>{@code expireTime} 只到「日」，用 {@link LocalDate} 承载，
 * 序列化成 {@code yyyy-MM-dd}（{@code null} 表示长期有效）。
 */
@Data
public class SysmTenantResponse {

    private Long id;

    /**
     * 商户名称
     */
    private String tenantName;

    /**
     * 商户编码（全局唯一，业务标识）
     */
    private String tenantCode;

    /**
     * 联系人
     */
    private String contactName;

    /**
     * 联系电话
     */
    private String contactPhone;

    /**
     * 商户邮箱
     */
    private String email;

    /**
     * 商户 logo 地址
     */
    private String logo;

    /**
     * 商户地址
     */
    private String address;

    /**
     * 营业执照编号
     */
    private String businessLicense;

    /**
     * 状态：1 正常 0 禁用 -1 注销
     */
    private Integer status;

    /**
     * 到期时间，null 表示长期有效
     */
    private LocalDate expireTime;

    /**
     * 备注
     */
    private String remark;

    /**
     * 创建时间
     */
    private Date createTime;

    /**
     * 更新时间
     */
    private Date updateTime;
}
