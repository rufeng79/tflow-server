package com.tflow.app.sys.api.dto;

import lombok.Data;

/**
 * 权限字段 —— 权限列表、「当前用户菜单树」共用的那一份。
 *
 * <p>放在 api 模块而不是 sys-server：菜单树现在是资源服务器上的
 * {@code MenuTreeFilter} 应答的，数据由 Feign 从 sys-server 取回，
 * 两端必须是同一个类，否则字段一改就得两边同步。
 *
 * <p>字段语义见 docs/API.md §16.5.1。
 */
@Data
public class PermissionInfo {

    private Long id;

    /**
     * 归属的 client —— 对应 {@code sys_oauth_client.id}
     */
    private Long clientId;

    /**
     * 是否只能平台使用：1-是，0-否
     */
    private Integer isPlatformOnly;

    /**
     * 父级权限 id，null 表示顶级
     */
    private Long parentId;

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
