package com.tflow.template.${appNameCombination}.server.demo.dto;

import com.tflow.template.${appNameCombination}.server.demo.entity.DemoTicket;
import lombok.Data;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Date;

/**
 * 工单出参。
 *
 * <p>直接把实体返回也能跑，但示例里单独留一层：
 * 真实项目里实体往往带 {@code tenantId} 之类的内部字段，不该出现在响应里。
 *
 * <p>时间转成 {@code yyyy-MM-dd HH:mm:ss} 字符串再返回 —— 项目里没有配置
 * Jackson 的日期格式，{@code Date} 默认会序列化成毫秒数，前端表格不好展示。
 */
@Data
public class TicketResponse {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private Long id;

    private String title;

    private String content;

    /**
     * 1 待处理 / 2 处理中 / 3 已完成
     */
    private Integer status;

    /**
     * 归属部门 —— 数据权限按它过滤，返回给前端便于对照「为什么这条我看得见 / 看不见」
     */
    private Long deptId;

    /**
     * 创建人 id
     */
    private Long createBy;

    private String createTime;

    private String updateTime;

    public static TicketResponse of(DemoTicket ticket) {
        TicketResponse response = new TicketResponse();
        response.setId(ticket.getId());
        response.setTitle(ticket.getTitle());
        response.setContent(ticket.getContent());
        response.setStatus(ticket.getStatus());
        response.setDeptId(ticket.getDeptId());
        response.setCreateBy(ticket.getCreateBy());
        response.setCreateTime(format(ticket.getCreateTime()));
        response.setUpdateTime(format(ticket.getUpdateTime()));
        return response;
    }

    private static String format(Date date) {
        return date == null
                ? null
                : TIME_FORMAT.format(date.toInstant().atZone(ZoneOffset.UTC));
    }
}
