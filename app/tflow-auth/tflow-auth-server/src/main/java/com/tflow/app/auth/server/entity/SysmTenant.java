package com.tflow.app.auth.server.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("sys_server.sys_tenant")
public class SysmTenant {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 租户名称/商户名称
     */
    private String tenantName;

    /**
     * 租户编码（唯一，网关域名解析出来的code）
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
     * 邮箱
     */
    private String email;

    /**
     * logo地址
     */
    private String logo;

    /**
     * 地址
     */
    private String address;

    /**
     * 营业执照编号
     */
    private String businessLicense;

    /**
     * 状态：1正常 0禁用 -1注销
     */
    private Integer status;

    /**
     * 到期时间
     */
    private Date expireTime;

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

    /**
     * 创建人userId（平台管理员）
     */
    private Long createBy;

    /**
     * 修改人userId
     */
    private Long updateBy;
}
