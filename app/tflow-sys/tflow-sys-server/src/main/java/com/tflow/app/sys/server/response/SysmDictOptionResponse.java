package com.tflow.app.sys.server.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 字典选项 —— 业务页下拉直接消费的 {label, value}
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SysmDictOptionResponse {

    /** 展示文案（{@code dict_item.item_label}） */
    private String label;

    /** 实际存值（{@code dict_item.item_value}） */
    private String value;
}
