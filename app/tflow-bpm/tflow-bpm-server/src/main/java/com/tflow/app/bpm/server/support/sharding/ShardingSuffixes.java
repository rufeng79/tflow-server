package com.tflow.app.bpm.server.support.sharding;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 分片表名后缀的公共处理。
 *
 * <p>两个算法都只做一件事：把分片键算成一个后缀（{@code _1} / {@code _2026q4}），
 * 再从 ``availableTargetNames`` 里挑出后缀匹配的那一张。挑不出来直接抛 ——
 * 静默返回一个错的表名会把数据写进别的分片，比启动时炸掉难查得多。
 */
final class ShardingSuffixes {

    private ShardingSuffixes() {
    }

    /**
     * 按后缀挑表。
     *
     * <p>{@code availableTargetNames} 是 {@code actual-data-nodes} 展开后的物理表名，
     * 比如 {@code bpm_ru_task_0}、{@code bpm_his_task_2026q4}。
     */
    static String pick(final Collection<String> availableTargetNames, final String suffix) {
        for (String name : availableTargetNames) {
            if (name.endsWith(suffix)) {
                return name;
            }
        }
        throw new IllegalStateException(
                "分片表不存在：" + suffix + "，可选 " + availableTargetNames);
    }

    /**
     * 解析表名末尾的季度后缀。
     *
     * @return 季度序号（{@code 2026q4} → {@code 2026 * 4 + 3}），解析不了返回 {@code null}
     */
    static Integer quarterIndexOf(final String tableName) {
        int underscore = tableName.lastIndexOf('_');
        if (underscore < 0 || underscore == tableName.length() - 1) {
            return null;
        }
        String suffix = tableName.substring(underscore + 1);
        int q = suffix.indexOf('q');
        if (q <= 0 || q == suffix.length() - 1) {
            return null;
        }
        try {
            int year = Integer.parseInt(suffix.substring(0, q));
            int quarter = Integer.parseInt(suffix.substring(q + 1));
            return toQuarterIndex(year, quarter);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 季度序号：同一年内 4 个季度连续，跨年也连续（{@code 2026q4} → 2027q1 差 1） */
    static int toQuarterIndex(final int year, final int quarter) {
        return year * 4 + (quarter - 1);
    }

    /** 季度序号还原成表名后缀，如 {@code 8107} → {@code 2026q4} */
    static String suffixOf(final int quarterIndex) {
        int year = Math.floorDiv(quarterIndex, 4);
        int quarter = Math.floorMod(quarterIndex, 4) + 1;
        return "_" + year + "q" + quarter;
    }

    /** 把可选表名按季度排序，范围查询返回结果时顺序稳定，便于断言 */
    static List<String> sortedByQuarter(final Collection<String> names) {
        List<String> sorted = new ArrayList<>(names);
        sorted.sort((a, b) -> {
            Integer left = quarterIndexOf(a);
            Integer right = quarterIndexOf(b);
            if (left == null || right == null) {
                return a.compareTo(b);
            }
            return Integer.compare(left, right);
        });
        return sorted;
    }
}
