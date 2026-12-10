package com.tflow.function.mybatisplus.bo;

import java.util.Collection;
import java.util.List;

/**
 * 一次数据权限解析的结果 —— 拦截器据此拼 SQL。
 *
 * @param level   数据范围层级
 * @param deptIds 非 {@link DataPermLevel#SELF} 时用于 {@code deptColumn IN (...)} 的部门 id
 * @param userId  {@link DataPermLevel#SELF} 时用于 {@code userColumn = ?} 的用户 id
 */
public record DataPermRule(DataPermLevel level, List<Long> deptIds, Long userId) {

    /**
     * 仅本人
     */
    public static DataPermRule self(Long userId) {
        return new DataPermRule(DataPermLevel.SELF, List.of(), userId);
    }

    /**
     * 部门范围 —— {@code deptIds} 已经展开成「该范围下的所有部门」，允许为空（= 一条都看不到）
     */
    public static DataPermRule dept(DataPermLevel level, Collection<Long> deptIds) {
        return new DataPermRule(level, deptIds == null ? List.of() : List.copyOf(deptIds), null);
    }

    /**
     * 是否「仅本人」
     */
    public boolean isSelf() {
        return level == DataPermLevel.SELF;
    }
}
