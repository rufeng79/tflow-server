package com.tflow.app.bpm.server.dto;

import lombok.Data;

/**
 * 「创建历史表」的入参。
 *
 * <p>只描述「往后建几个季度」：起始季度固定是<b>当前季度</b>，因为分表只可能从当下往后用，
 * 往前补的季度需要的是「数据归档」那条链路，不是这张表。
 */
@Data
public class HisTableCreateRequest {

    /** 往后建几个季度（含当前季度），可省，默认 4 个 = 一年 */
    private Integer quarters;
}
