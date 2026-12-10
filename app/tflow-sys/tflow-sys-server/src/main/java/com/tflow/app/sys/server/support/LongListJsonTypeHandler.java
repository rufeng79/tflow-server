package com.tflow.app.sys.server.support;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code List<Long>} ↔ JSON 数组（如 {@code [12,15]}）的类型处理器。
 *
 * <p>冗余列 {@code user.post_ids} / {@code user.extra_role_ids} 是 MySQL 的 JSON 列，
 * 落库的是 JSON 数组文本；空列表写 {@code []}，不写 NULL。
 *
 * <p>MySQL 会把 JSON 列规范化后再返回（元素之间带空格），所以解析时逐个 trim；
 * 遇到脏数据（非数字）直接跳过 —— 一条坏 id 不该把整个用户查崩。
 */
@MappedTypes(List.class)
public class LongListJsonTypeHandler extends BaseTypeHandler<List<Long>> {

    /**
     * 覆盖父类实现：父类在参数为 null 且 jdbcType 未指定时会抛异常，
     * 这里统一按 NULL 落库。
     */
    @Override
    public void setParameter(PreparedStatement ps, int i, List<Long> parameter, JdbcType jdbcType)
            throws SQLException {
        if (parameter == null) {
            ps.setNull(i, JdbcType.VARCHAR.TYPE_CODE);
            return;
        }
        ps.setString(i, toJson(parameter));
    }

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, List<Long> parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, toJson(parameter));
    }

    @Override
    public List<Long> getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return parseJson(rs.getString(columnName));
    }

    @Override
    public List<Long> getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return parseJson(rs.getString(columnIndex));
    }

    @Override
    public List<Long> getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return parseJson(cs.getString(columnIndex));
    }

    /**
     * 序列化成 JSON 数组文本 —— 元素都是数字，不需要转义。
     */
    static String toJson(List<Long> ids) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (Long id : ids) {
            if (id == null) {
                continue;
            }
            if (!first) {
                sb.append(',');
            }
            sb.append(id);
            first = false;
        }
        return sb.append(']').toString();
    }

    /**
     * 解析 JSON 数组文本。
     *
     * <p>除了标准 JSON 数组，也认「12,15」这种裸列表（早期数据 / 手工改过库），
     * 免得读不出来。
     */
    static List<Long> parseJson(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        String body = text.trim();
        if (body.startsWith("[")) {
            body = body.substring(1);
        }
        if (body.endsWith("]")) {
            body = body.substring(0, body.length() - 1);
        }
        body = body.trim();
        if (body.isEmpty()) {
            return List.of();
        }
        List<Long> ids = new ArrayList<>();
        for (String part : body.split(",")) {
            String value = part.trim();
            if (value.isEmpty()) {
                continue;
            }
            // 理论上不会有带引号的数字，兼容一下
            if (value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1).trim();
            }
            try {
                ids.add(Long.valueOf(value));
            } catch (NumberFormatException e) {
                // 脏数据跳过
            }
        }
        return ids;
    }
}
