package com.tflow.app.bpm.server.support.archive;

import com.tflow.web.i18n.I18nUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 删除窗口里「热表有、历史表没有」时抛的异常。
 *
 * <p>出现这种情况说明有已结束的实例没被归档，却要被删掉 —— 删了就真丢了。
 * 所以整个窗口一条都不删，把差异写进 {@code bpm_archive_job.error_msg}，
 * 位点不推进，下次重跑同一窗口；运维照着 error_msg 里的 id 查完再重跑。
 */
public class ArchiveMismatchException extends RuntimeException {

    /**
     * 错误信息里最多列多少个 id —— 够定位就行，别把 500 字的字段撑爆
     */
    private static final int SAMPLE_SIZE = 10;

    public ArchiveMismatchException(LocalDateTime windowStart, LocalDateTime windowEnd,
                                    int hisCount, int ruCount, List<Long> notArchived) {
        super(buildMessage(windowStart, windowEnd, hisCount, ruCount, notArchived));
    }

    private static String buildMessage(LocalDateTime windowStart, LocalDateTime windowEnd,
                                       int hisCount, int ruCount, List<Long> notArchived) {
        String sample = notArchived.stream()
                .limit(SAMPLE_SIZE)
                .map(String::valueOf)
                .collect(Collectors.joining(", "));
        String more = notArchived.size() > SAMPLE_SIZE
                ? I18nUtils.msg("bpm.archive.mismatch.more", notArchived.size()) : "";
        return I18nUtils.msg("bpm.archive.mismatch",
                ArchiveTimes.display(windowStart), ArchiveTimes.display(windowEnd),
                hisCount, ruCount, notArchived.size(), sample, more);
    }
}
