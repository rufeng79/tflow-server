package com.tflow.app.sys.server.response;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量导入的结果汇总 —— docs/API.md §16.1.7 / §16.2.8 / §16.3.10 / §16.5.10。
 *
 * <p>行级错误不会导致整批回滚，而是累积到 {@link #failed} 里由前端展示。
 */
@Data
public class SysmImportResult {

    /**
     * 新建成功的条数
     */
    private int imported;

    /**
     * 业务编码已存在且未覆盖，被跳过的条数
     */
    private int skipped;

    /**
     * 业务编码已存在且允许覆盖，被更新掉的条数
     */
    private int overwritten;

    /**
     * 行级错误明细；这些条目不会计入上面三个计数
     */
    private List<SysmImportFailure> failed = new ArrayList<>();
}
