package com.tflow.function.mybatisplus.bo;

/**
 * 一个 Mapper 类 / 方法上解析出来的数据权限配置。
 *
 * <p>三个字段保留注解里的原始取值（可能为空串）：「空」有语义 ——
 * 方法上的空取值要继承接口上的取值，所以不能在建这个对象时就把默认值填进去。
 * 真正的默认值在 {@link #deptColumnOrDefault()} / {@link #userColumnOrDefault()} 里兜底。
 */
public record DataPermStrategy(String permCode, String deptColumn, String userColumn, String table) {

    /**
     * 部门列的默认值
     */
    public static final String DEFAULT_DEPT_COLUMN = "dept_id";

    /**
     * 创建人列的默认值
     */
    public static final String DEFAULT_USER_COLUMN = "create_by";

    /**
     * 部门列，空则 {@code dept_id}
     */
    public String deptColumnOrDefault() {
        return deptColumn == null || deptColumn.isBlank() ? DEFAULT_DEPT_COLUMN : deptColumn.trim();
    }

    /**
     * 创建人列，空则 {@code create_by}
     */
    public String userColumnOrDefault() {
        return userColumn == null || userColumn.isBlank() ? DEFAULT_USER_COLUMN : userColumn.trim();
    }

    /**
     * 这份配置是否对指定表生效 —— {@code table} 留空时对每张表都生效
     */
    public boolean matchesTable(String tableName) {
        if (table == null || table.isBlank()) {
            return true;
        }
        return tableName != null && table.trim().equalsIgnoreCase(tableName);
    }

    /**
     * 合并：{@code method} 上非空的取值覆盖本对象（接口级）的同名取值
     */
    public DataPermStrategy mergeWith(DataPermStrategy method) {
        if (method == null) {
            return this;
        }
        return new DataPermStrategy(
                pick(method.permCode(), permCode),
                pick(method.deptColumn(), deptColumn),
                pick(method.userColumn(), userColumn),
                pick(method.table(), table));
    }

    private static String pick(String first, String second) {
        return first == null || first.isBlank() ? second : first;
    }
}
