package com.tflow.app.sys.server.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.HashSet;
import java.util.Set;

/**
 * 记录请求体里「哪些字段真的出现过」。
 *
 * <p>PUT 语义要求「未传的字段保持原值」，而 Jackson 把「字段缺失」和「字段显式传 null」
 * 都反序列化成 null —— 两者必须区分：
 * <ul>
 *   <li>字段缺失 → 保持原值</li>
 *   <li>字段显式传 null → 清空（见 docs/API.md §16.2.4 / §16.3.5 / §16.5.5 / §16.6.3 / §16.8.3）</li>
 * </ul>
 *
 * <p>用法：更新请求 DTO 手写 setter，在 setter 里 {@link #mark(String)} 字段名，
 * service 层用 {@link #has(String)} 判断。
 */
public class FieldPresence {

    @JsonIgnore
    private final Set<String> present = new HashSet<>();

    /**
     * 标记某字段出现在请求体里
     */
    public void mark(String field) {
        present.add(field);
    }

    /**
     * 某字段是否出现在请求体里
     */
    public boolean has(String field) {
        return present.contains(field);
    }
}
