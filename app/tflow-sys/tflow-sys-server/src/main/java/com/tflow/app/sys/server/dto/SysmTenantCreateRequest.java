package com.tflow.app.sys.server.dto;

import lombok.Data;

import java.time.LocalDate;

/**
 * 创建商户 —— docs/API.md §16.10.2。
 *
 * <p>{@code expireTime} 只到「日」，用 {@link LocalDate} 承载：
 * 线上是 {@code yyyy-MM-dd}，跟导入模板里的「到期时间」列是同一个格式。
 */
@Data
public class SysmTenantCreateRequest {

    /**
     * 商户名称
     */
    private String tenantName;

    /**
     * 商户编码（全局唯一），字母开头，只能含字母、数字、下划线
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
     * 状态：1 正常 0 禁用 -1 注销，缺省 1
     */
    private Integer status;

    /**
     * 到期时间，null / 省略表示长期有效
     */
    private LocalDate expireTime;

    /**
     * 备注
     */
    private String remark;
}
