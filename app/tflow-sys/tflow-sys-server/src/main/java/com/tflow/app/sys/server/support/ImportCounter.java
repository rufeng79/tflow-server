package com.tflow.app.sys.server.support;

import com.tflow.app.sys.server.response.SysmImportFailure;
import com.tflow.app.sys.server.response.SysmImportResult;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量导入的计数与行级错误收集器 —— docs/API.md §16.1.7 / §16.2.8 / §16.3.10 / §16.5.10。
 *
 * <p>四个模块的 {@code ImportResult} 结构一样，这里统一收口：
 * 新建 / 跳过 / 覆盖各计一次，行级错误攒起来最后一起返回。
 */
public class ImportCounter {

    /**
     * 新建成功的条数
     */
    private int imported;

    /**
     * 已存在且未覆盖，被跳过的条数
     */
    private int skipped;

    /**
     * 已存在且允许覆盖，被更新掉的条数
     */
    private int overwritten;

    /**
     * 行级错误明细
     */
    private final List<SysmImportFailure> failed = new ArrayList<>();

    /**
     * 记一次新建成功
     */
    public void imported() {
        imported++;
    }

    /**
     * 记一次跳过（业务编码已存在且没勾覆盖）
     */
    public void skipped() {
        skipped++;
    }

    /**
     * 记一次覆盖成功
     */
    public void overwritten() {
        overwritten++;
    }

    /**
     * 记一条行级错误 —— 多个原因用中文分号拼在一起。
     *
     * @param rowNumber Excel 里的行号（含表头）
     * @param code      该行的业务编码，空的记成 {@code -}
     * @param reasons   错误原因
     */
    public void fail(int rowNumber, String code, List<String> reasons) {
        SysmImportFailure failure = new SysmImportFailure();
        failure.setRow(rowNumber);
        failure.setCode(code == null || code.isEmpty() ? "-" : code);
        failure.setReason(String.join("；", reasons));
        failed.add(failure);
    }

    /**
     * 记一条行级错误（只有一条原因）
     */
    public void fail(int rowNumber, String code, String reason) {
        fail(rowNumber, code, List.of(reason));
    }

    /**
     * 汇总成响应对象
     */
    public SysmImportResult toResult() {
        SysmImportResult result = new SysmImportResult();
        result.setImported(imported);
        result.setSkipped(skipped);
        result.setOverwritten(overwritten);
        result.setFailed(failed);
        return result;
    }
}
