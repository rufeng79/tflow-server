package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("sys_tenant")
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
     * 到期时间（落库按 UTC 零点，接口出入参是 {@code yyyy-MM-dd}）
     *
     * <p>{@code ALWAYS}：显式传 null 表示改成「长期有效」，必须落库，
     * 否则 {@code updateById} 会把 null 当成「没传」跳过。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Date expireTime;

    /**
     * 备注
     */
    private String remark;

    /**
     * 创建时间
     */
    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    /**
     * 更新时间
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;

    /**
     * 创建人userId（平台管理员）
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    /**
     * 修改人userId
     */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;
}
