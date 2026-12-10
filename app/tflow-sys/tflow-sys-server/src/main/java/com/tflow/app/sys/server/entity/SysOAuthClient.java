package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("sys_oauth_client")
public class SysOAuthClient {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /**
     * 是否只能平台使用：1-是，0-否
     *
     * <p>平台自己的几个内部 client（auth-server / sys-server / bpm-server / mfa-server）
     * 是 1；租户自建的 client 是 0。
     * <b>只有平台租户（tenant_id = 1）能改这个字段</b>。
     */
    private Integer isPlatformOnly;

    private String clientId;

    private String clientSecret;

    private String scope;

    private String authorizedGrantTypes;

    private String redirectUri;

    private Integer accessTokenValidity;

    private Integer refreshTokenValidity;

    private String additionalInformation;

    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
