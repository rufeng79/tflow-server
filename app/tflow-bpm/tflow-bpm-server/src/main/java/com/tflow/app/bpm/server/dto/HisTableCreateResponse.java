package com.tflow.app.bpm.server.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 「创建历史表」的结果。
 *
 * <p>分开报「新建的」和「本来就有的」，是因为这个操作幂等：连点两次第二次应该全是
 * {@link #existing}，界面上一句「已存在」比「成功创建 0 张」好懂。
 */
@Data
public class HisTableCreateResponse {

    /** 本次真正建出来的表 */
    private List<String> created = new ArrayList<>();

    /** 已经存在、跳过的表 */
    private List<String> existing = new ArrayList<>();
}
