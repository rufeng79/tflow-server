package com.tflow.app.sys.server.dto;

import lombok.Data;

/**
 * 创建权限 —— docs/API.md §16.5.4。
 */
@Data
public class SysmPermissionCreateRequest {

    /**
     * 归属的 client —— 对应 {@code sys_oauth_client.id}，必填。
     *
     * <p>权限按 client 严格隔离：同一个 {@code permCode} 在不同 client 下
     * 是不同的行、不同的 id。
     */
    private Long clientId;

    /**
     * 是否只能平台使用：1-是，0-否；缺省 0。
     *
     * <p>只有平台租户（tenant_id = 1）能定这个值 —— 租户管理员传了 1 会直接报错。
     */
    private Integer isPlatformOnly;

    private String permCode;

    private String permName;

    /**
     * menu 菜单 / api 接口 / button 按钮
     */
    private String permType;

    /**
     * 父级权限 id，null / 省略表示顶级
     */
    private Long parentId;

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

    /**
     * 排序值，默认 0
     */
    private Integer sort;
}
