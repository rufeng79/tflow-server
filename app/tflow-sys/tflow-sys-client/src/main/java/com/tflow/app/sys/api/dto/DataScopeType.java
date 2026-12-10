package com.tflow.app.sys.api.dto;

import java.util.Locale;

/**
 * 数据权限范围 —— {@code post_role.data_scope} 与 {@code user_extra_role.data_scope} 的取值。
 *
 * <p>范围是<strong>相对当前登录岗位所在组织</strong>来理解的，从上到下逐级收窄：
 * <ul>
 *   <li>{@link #COMPANY} —— 当前岗位所属公司</li>
 *   <li>{@link #SUBSIDIARY} —— 当前岗位所属子公司</li>
 *   <li>{@link #TOP_DEPT} —— 当前岗位所在部门往上追到的顶级部门（含其下级）</li>
 *   <li>{@link #DEPT} —— 仅当前岗位所在部门</li>
 *   <li>{@link #SELF} —— 仅本人（默认）</li>
 * </ul>
 *
 * <p>另外 {@code data_scope_depts} 是可选填的部门 id 列表，填了就在所选范围上再限定到这些部门。
 *
 * <p>这里只定义取值，不含任何解析或过滤逻辑。
 */
public enum DataScopeType {

    COMPANY,
    SUBSIDIARY,
    TOP_DEPT,
    DEPT,
    SELF;

    /**
     * 默认范围 —— 与 {@code post_role.data_scope} 的列默认值保持一致
     */
    public static final DataScopeType DEFAULT = SELF;

    /**
     * 宽松解析：忽略大小写与首尾空白，非法值返回 {@code null}
     */
    public static DataScopeType parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
