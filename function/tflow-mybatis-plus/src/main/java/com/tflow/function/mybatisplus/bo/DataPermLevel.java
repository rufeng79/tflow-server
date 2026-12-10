package com.tflow.function.mybatisplus.bo;

/**
 * 数据范围层级 —— 从窄到宽排列。
 *
 * <p>声明顺序就是「范围大小」的顺序：{@link #SELF} 最窄，{@link #COMPANY} 最宽。
 * 同一个权限点被多个角色配置了不同范围时，取最宽的那个。
 *
 * <p>这里的枚举是「MyBatis 侧」的中立定义，业务侧的枚举（例如 sys 的
 * {@code DataScopeType}）在 {@code DataPermProvider} 实现里翻译成它。
 */
public enum DataPermLevel {

    /**
     * 仅本人 —— 用 {@code userColumn} 做等值过滤
     */
    SELF,

    /**
     * 本部门 —— {@code deptColumn IN (本部门)}
     */
    DEPT,

    /**
     * 顶级部门 —— {@code deptColumn IN (顶级部门及其下级)}
     */
    TOP_DEPT,

    /**
     * 本子公司 —— {@code deptColumn IN (子公司下所有部门)}
     */
    SUBSIDIARY,

    /**
     * 本公司 —— {@code deptColumn IN (公司下所有部门)}
     */
    COMPANY;

    /**
     * 本层级是否比 {@code other} 更宽；{@code other} 为空时视为更宽
     */
    public boolean broaderThan(DataPermLevel other) {
        return other == null || ordinal() > other.ordinal();
    }
}
