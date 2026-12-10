package com.tflow.app.bpm.server.support.archive;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * 归档相关的 {@link Date} ↔ {@link LocalDateTime} 互转。
 *
 * <p><b>为什么进出口一律用 {@link Date}：</b>接口入参 / 出参、实体字段、mapper 参数
 * 统一用 {@code java.util.Date}（与项目里其它 DTO 一致，JDBC 也直接支持），
 * 只有在<b>算窗口</b>的时候才转成 {@link LocalDateTime} —— 那里需要
 * 「取当天 0 点」「减 7 天」这类日历运算，用 {@code Date} 写出来又长又容易错。
 *
 * <p>换算走 JVM 默认时区，与 JDBC 把 {@code DATETIME} 读成 {@code Date} 的口径一致。
 */
public final class ArchiveTimes {

    /**
     * 只用于日志 / 错误信息里的可读时间（{@code 2026-11-22 00:00:00}）。
     * 接口出参是 {@link Date}，序列化交给 Jackson，不经过这里。
     */
    public static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ArchiveTimes() {
    }

    /**
     * {@code null} 原样返回，省掉调用方的判空
     */
    public static LocalDateTime toLocalDateTime(Date date) {
        return date == null ? null : LocalDateTime.ofInstant(date.toInstant(), ZoneOffset.UTC);
    }

    public static Date toDate(LocalDateTime time) {
        return time == null ? null : Date.from(time.atZone(ZoneOffset.UTC).toInstant());
    }

    /**
     * 把时间格式化成日志里好看的样子；{@code null} → {@code null}
     */
    public static String display(Date date) {
        LocalDateTime time = toLocalDateTime(date);
        return time == null ? null : DISPLAY.format(time);
    }

    public static String display(LocalDateTime time) {
        return time == null ? null : DISPLAY.format(time);
    }
}
