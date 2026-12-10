package com.tflow.app.sys.server.mapper;

import com.tflow.app.sys.server.entity.SysmUserPermissionSnapshot;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用户权限快照的 SQL 形态。
 *
 * <p>XML 靠 {@code mapper-locations} 加载，语法或占位符写错会让应用起不来，
 * 这里不连库先解析一遍，并断言几个关键写法（按用户唯一键读、整批 upsert、持有者并集）。
 */
class SnapshotMapperSqlTest {

    private static final String SNAPSHOT_NS = "com.tflow.app.sys.server.mapper.SysmUserPermissionSnapshotMapper";

    private static Configuration configuration;

    @BeforeAll
    static void parse() throws Exception {
        configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        parse("mapper/SysmUserPermissionSnapshotMapper.xml");
    }

    @Test
    @DisplayName("按用户扫一行：租户 + user_id 唯一键")
    void readByUserUsesUniqueKey() {
        String sql = sql(SNAPSHOT_NS + ".selectByUser", Map.of("tenantId", 1L, "userId", 2L));

        assertTrue(sql.contains("FROM sys_user_permission_snapshot"), sql);
        assertTrue(sql.contains("tenant_id = ?"), sql);
        assertTrue(sql.contains("user_id = ?"), sql);
        // 两个数组一起取回，读侧只查一次
        assertTrue(sql.contains("role_ids AS roleIds"), sql);
        assertTrue(sql.contains("perm_ids AS permIds"), sql);
    }

    @Test
    @DisplayName("整批写是 upsert：唯一键冲突时覆盖两个数组")
    void writeIsUpsert() {
        SysmUserPermissionSnapshot row = new SysmUserPermissionSnapshot();
        row.setTenantId(1L);
        row.setUserId(2L);
        row.setRoleIds("[1]");
        row.setPermIds("[10]");

        String sql = sql(SNAPSHOT_NS + ".upsertBatch", Map.of("rows", List.of(row)));

        assertTrue(sql.contains("INSERT INTO sys_user_permission_snapshot"), sql);
        assertTrue(sql.contains("ON DUPLICATE KEY UPDATE"), sql);
        assertTrue(sql.contains("role_ids = VALUES(role_ids)"), sql);
        assertTrue(sql.contains("perm_ids = VALUES(perm_ids)"), sql);
    }

    @Test
    @DisplayName("角色的持有者：岗位链路 ∪ 直授链路")
    void ownersUnionPostAndExtraRole() {
        String sql = sql(SNAPSHOT_NS + ".selectUserIdsByRoles",
                Map.of("tenantId", 1L, "roleIds", List.of(9L)));

        assertTrue(sql.contains("INNER JOIN post_role"), sql);
        assertTrue(sql.contains("up.status = 1"), sql);
        assertTrue(sql.contains("UNION"), sql);
        assertTrue(sql.contains("FROM user_extra_role"), sql);
    }

    private static void parse(String resource) throws Exception {
        try (InputStream in = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
        }
    }

    private String sql(String statementId, Map<String, Object> params) {
        MappedStatement statement = configuration.getMappedStatement(statementId);
        BoundSql boundSql = statement.getBoundSql(params);
        return boundSql.getSql().replaceAll("\\s+", " ");
    }
}
