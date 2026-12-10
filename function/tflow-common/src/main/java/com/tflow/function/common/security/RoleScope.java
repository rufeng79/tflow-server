package com.tflow.function.common.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 「角色 + 数据范围」编码 —— JWT 里 {@code user_role_codes} / {@code post_role_codes} 的元素。
 *
 * <p><b>格式：</b>{@code 角色id:范围:部门id,部门id}，例如
 * <ul>
 *   <li>{@code 12:COMPANY:} —— 角色 12，本公司范围，不限部门</li>
 *   <li>{@code 12:DEPT:38,39} —— 角色 12，本部门范围，但只看 38 / 39 两个部门</li>
 * </ul>
 * 第三段（部门）是选填的，留空表示不额外限定部门。
 *
 * <p>存 id 不存编码：角色编码 / 部门编码都是业务可改的字段，改了历史 token 就对不上了。
 *
 * <p>范围是 {@code post_role} / {@code user_extra_role} 上配的那套
 * （{@code COMPANY / SUBSIDIARY / TOP_DEPT / DEPT / SELF}）。解析时对未知值返回 {@code null}，
 * 由调用方按「没配范围」处理。
 */
public record RoleScope(Long roleId, String scope, List<Long> deptIds) {

    private static final char SEPARATOR = ':';
    private static final String DEPT_SEPARATOR = ",";

    /**
     * 拼成 JWT 里存的字符串
     *
     * @param deptIds 选填，空集合会拼成空串
     */
    public static String format(Long roleId, String scope, Collection<Long> deptIds) {
        if (roleId == null) {
            return null;
        }
        StringBuilder builder = new StringBuilder()
                .append(roleId)
                .append(SEPARATOR)
                .append(scope == null ? "" : scope)
                .append(SEPARATOR);
        if (deptIds != null) {
            boolean first = true;
            for (Long deptId : deptIds) {
                if (deptId == null) {
                    continue;
                }
                if (!first) {
                    builder.append(DEPT_SEPARATOR);
                }
                builder.append(deptId);
                first = false;
            }
        }
        return builder.toString();
    }

    /**
     * 解析一条编码；格式不对（角色 id 不是数字）返回 {@code null}
     *
     * <p>兼容只有两段的旧数据（{@code 部门id:角色id}）：这种没有范围，按「没配范围」返回，
     * 调用方会忽略它 —— 数据权限是这次新加的，旧 token 不应该因此把人挡死。
     */
    public static RoleScope parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split(String.valueOf(SEPARATOR), 3);
        if (parts.length < 3) {
            return null;
        }
        Long roleId = parseLong(parts[0]);
        if (roleId == null) {
            return null;
        }
        String scope = parts[1] == null || parts[1].isBlank() ? null : parts[1].trim();
        List<Long> deptIds = new ArrayList<>();
        if (parts[2] != null && !parts[2].isBlank()) {
            for (String item : parts[2].split(DEPT_SEPARATOR)) {
                Long deptId = parseLong(item);
                if (deptId != null) {
                    deptIds.add(deptId);
                }
            }
        }
        return new RoleScope(roleId, scope, List.copyOf(deptIds));
    }

    /**
     * 批量解析 —— 解析不出来的条目直接丢掉
     */
    public static List<RoleScope> parseAll(Collection<String> raws) {
        if (raws == null || raws.isEmpty()) {
            return List.of();
        }
        List<RoleScope> result = new ArrayList<>(raws.size());
        Set<String> seen = new LinkedHashSet<>();
        for (String raw : raws) {
            RoleScope roleScope = parse(raw);
            if (roleScope != null && seen.add(raw)) {
                result.add(roleScope);
            }
        }
        return result;
    }

    /**
     * 角色 id 集合（去重）
     */
    public static Set<Long> roleIds(Collection<RoleScope> scopes) {
        Set<Long> roleIds = new LinkedHashSet<>();
        if (scopes != null) {
            for (RoleScope scope : scopes) {
                if (scope != null && scope.roleId() != null) {
                    roleIds.add(scope.roleId());
                }
            }
        }
        return roleIds;
    }

    private static Long parseLong(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
