package com.tflow.function.common.security;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link RoleScope} —— JWT 里 {@code user_role_codes} / {@code post_role_codes} 的编解码契约。
 */
class RoleScopeTest {

    @Test
    void format_should_join_role_scope_and_depts() {
        assertEquals("12:COMPANY:", RoleScope.format(12L, "COMPANY", List.of()));
        assertEquals("12:DEPT:38,39", RoleScope.format(12L, "DEPT", List.of(38L, 39L)));
        // 部门里的 null 直接跳过，不拼出空段
        assertEquals("12:DEPT:38", RoleScope.format(12L, "DEPT", java.util.Arrays.asList(38L, null)));
        // 范围为空（额外角色没配范围）时保留空段，解析回来 scope 为 null
        assertEquals("12::", RoleScope.format(12L, null, List.of()));
        assertNull(RoleScope.format(null, "DEPT", List.of()));
    }

    @Test
    void parse_should_split_three_segments() {
        RoleScope parsed = RoleScope.parse("12:DEPT:38,39");
        assertEquals(12L, parsed.roleId());
        assertEquals("DEPT", parsed.scope());
        assertEquals(List.of(38L, 39L), parsed.deptIds());

        RoleScope self = RoleScope.parse("12:SELF:");
        assertEquals(12L, self.roleId());
        assertEquals("SELF", self.scope());
        assertTrue(self.deptIds().isEmpty());
    }

    @Test
    void parse_should_return_null_for_unknown_format() {
        // 旧格式 部门id:角色id —— 没有范围，不能拿来算数据权限
        assertNull(RoleScope.parse("38:3"));
        assertNull(RoleScope.parse("abc:COMPANY:"));
        assertNull(RoleScope.parse(""));
        assertNull(RoleScope.parse(null));
    }

    @Test
    void parse_should_ignore_non_numeric_dept_ids() {
        RoleScope parsed = RoleScope.parse("12:DEPT:38,abc,39");
        assertEquals(List.of(38L, 39L), parsed.deptIds());
    }

    @Test
    void parseAll_should_skip_invalid_and_duplicate() {
        List<RoleScope> scopes = RoleScope.parseAll(List.of("12:COMPANY:", "38:3", "12:COMPANY:"));
        assertEquals(1, scopes.size());
        assertEquals(12L, scopes.get(0).roleId());
        assertTrue(RoleScope.parseAll(null).isEmpty());
    }

    @Test
    void roleIds_should_collect_distinct_ids() {
        Set<Long> roleIds = RoleScope.roleIds(List.of(
                new RoleScope(1L, "DEPT", List.of()),
                new RoleScope(2L, "SELF", List.of()),
                new RoleScope(1L, "COMPANY", List.of())));
        assertEquals(Set.of(1L, 2L), roleIds);
        assertTrue(RoleScope.roleIds(null).isEmpty());
    }
}
