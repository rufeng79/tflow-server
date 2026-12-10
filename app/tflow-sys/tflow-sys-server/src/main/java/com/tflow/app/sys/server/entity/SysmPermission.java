package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 新版「系统管理」权限 —— 对应表 {@code permission}。
 *
 * <p>权限是一棵树（{@code parentId} 自引用，null 表示顶级），三种类型：
 * {@code menu} 菜单 / {@code api} 接口 / {@code button} 按钮。
 */
@Data
@TableName("sys_permission")
public class SysmPermission {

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
     * <p>标记这条权限是平台公共资源（所有租户都能用），还是某个租户私有的。
     * <b>只有平台租户（tenant_id = 1）能改这个字段</b> —— 见
     * {@code SysmPermissionServiceImpl}。
     */
    private Integer isPlatformOnly;

    /**
     * 归属的 client —— 对应 {@code sys_oauth_client.id}。
     *
     * <p>权限按 client 严格隔离：同一个 {@code permCode} 在不同 client 下
     * 是不同的行、不同的 id（唯一键 {@code (client_id, perm_code)}）。
     * 鉴权时资源服务器用自己的应用名解析出 client 主键，只在自己的作用域里查。
     */
    private Long clientId;

    /**
     * 父级权限 id，null 表示顶级
     *
     * <p>{@code ALWAYS}：显式传 {@code null} 表示提到顶级，必须落库。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long parentId;

    /**
     * 权限标识（全局唯一）
     */
    private String permCode;

    private String permName;

    /**
     * menu 菜单 / api 接口 / button 按钮
     */
    private String permType;

    /**
     * 菜单图标（{@code @ant-design/icons} 导出名）
     */
    private String icon;

    /**
     * 组件路径
     */
    private String component;

    /**
     * 路由路径（menu）或接口路径（api）
     */
    private String path;

    /**
     * 请求方法（仅 api 类型有意义）
     */
    private String httpMethod;

    private Integer sort;
}
