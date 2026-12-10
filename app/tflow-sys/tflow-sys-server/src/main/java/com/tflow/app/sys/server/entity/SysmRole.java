package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 新版「系统管理」角色 —— 对应表 {@code role}。
 *
 * <p>与老版 {@code sys_role} 是两套独立实现，数据互不相通。
 */
@Data
@TableName("sys_role")
public class SysmRole {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private String roleName;

    private String roleCode;

    private String remark;
}
