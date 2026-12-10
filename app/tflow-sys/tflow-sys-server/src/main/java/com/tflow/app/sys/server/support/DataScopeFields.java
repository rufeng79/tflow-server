package com.tflow.app.sys.server.support;

import com.tflow.app.sys.api.dto.DataScopeType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * 数据权限字段的读写工具 —— 只做「枚举名 / 部门 id 列表 ↔ 数据库列」的转换与取值校验，
 * 不解析范围、不做任何数据过滤。
 *
 * <p>库里 {@code data_scope} 存 {@link DataScopeType} 的名字，{@code data_scope_depts}
 * 存逗号分隔的部门 id（选填）：字段少、不用建关联表，配置量也远小于行数。
 */
public final class DataScopeFields {

    private DataScopeFields() {
    }

    /**
     * 归一化范围取值：忽略大小写与空白；非法值返回 {@code null}，由调用方转成业务错误
     */
    public static String normalizeScope(String raw) {
        DataScopeType scope = DataScopeType.parse(raw);
        return scope == null ? null : scope.name();
    }

    /**
     * 清洗部门 id：去掉 null 与重复，保持传入顺序
     */
    public static List<Long> cleanDeptIds(List<Long> deptIds) {
        if (deptIds == null || deptIds.isEmpty()) {
            return List.of();
        }
        return List.copyOf(new LinkedHashSet<>(deptIds.stream().filter(Objects::nonNull).toList()));
    }

    /**
     * 部门 id 列表 → 数据库列；不填（空列表）落 {@code null}
     */
    public static String toDeptsColumn(List<Long> deptIds) {
        List<Long> cleaned = cleanDeptIds(deptIds);
        if (cleaned.isEmpty()) {
            return null;
        }
        return String.join(",", cleaned.stream().map(String::valueOf).toList());
    }

    /**
     * 数据库列 → 部门 id 列表；空值返回空列表
     */
    public static List<Long> fromDeptsColumn(String column) {
        if (column == null || column.isBlank()) {
            return List.of();
        }
        List<Long> deptIds = new ArrayList<>();
        for (String part : column.split(",")) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                deptIds.add(Long.valueOf(trimmed));
            } catch (NumberFormatException ignored) {
                // 脏值跳过，不让一条坏数据把整个列表打挂
            }
        }
        return deptIds;
    }
}
