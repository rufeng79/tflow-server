package com.tflow.app.sys.api.dto;

import org.jspecify.annotations.Nullable;

/**
 * 岗位下拉项 —— 供 BPM 的「流程授权 → 岗位授权」选择使用。
 *
 * @param id       岗位 id
 * @param postName 岗位名称
 * @param postCode 岗位编码
 * @param deptId   所属部门 id
 * @param deptName 所属部门名称（展示用）
 */
public record PostOption(
        Long id,
        String postName,
        String postCode,
        @Nullable Long deptId,
        @Nullable String deptName
) {
}
