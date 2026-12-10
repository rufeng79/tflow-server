package com.tflow.app.sys.server.response;

import lombok.Data;

/**
 * 职务等级 —— 下拉选项用，docs/API.md §16.2.9。
 *
 * <p>按 {@code pos_level} 分组，名称取同级里的最大值（{@code MAX(pos_level_name)}）：
 * 同一等级的职务一般填同一个等级名，个别漏填 / 填错不影响整体展示。
 */
@Data
public class SysmPositionLevelResponse {

    /**
     * 职务等级 —— 数字越小等级越高
     */
    private Integer posLevel;

    /**
     * 职务等级名称 —— 该等级下所有职务里最大的那个；全都没填时为 {@code null}
     */
    private String posLevelName;
}
