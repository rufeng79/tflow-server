package com.tflow.template.${appNameCombination}.server.demo.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 权限示例用的工单 —— 对应表 {@code demo_ticket}（见 {@code example/db/01-bpm-demo-ticket.sql}）。
 *
 * <p><b>为什么要有 {@code tenantId} / {@code deptId} / {@code createBy} 三列：</b>
 * <ul>
 *   <li>{@code tenant_id} —— MyBatis-Plus 的租户拦截器会给每条 SQL 自动补
 *       {@code tenant_id = 当前租户}，所以查询 / 更新 / 删除天然跨不了租户。
 *       实体上必须留这个字段并标 {@code FieldFill.INSERT}，插入时由
 *       {@code CommonMetaObjectHandler} 自动填，不需要业务代码手写。</li>
 *   <li>{@code dept_id} —— 数据权限里「部门范围」比对的列，
 *       对应 {@code @DataPerm(deptColumn = "dept_id")}。</li>
 *   <li>{@code create_by} —— 数据权限里「仅本人」比对的列，
 *       对应 {@code @DataPerm(userColumn = "create_by")}。</li>
 * </ul>
 */
@Data
@TableName("demo_ticket")
public class DemoTicket {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 —— 自动填充，业务侧不要手动赋值
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /**
     * 工单标题
     */
    private String title;

    /**
     * 工单内容
     */
    private String content;

    /**
     * 状态：1 待处理 / 2 处理中 / 3 已完成
     */
    private Integer status;

    /**
     * 归属部门 —— 数据权限的「部门范围」按它过滤
     */
    private Long deptId;

    /**
     * 创建人 —— 数据权限的「仅本人」按它过滤
     */
    @TableField(fill = FieldFill.INSERT)
    private Long createBy;

    @TableField(fill = FieldFill.INSERT)
    private Long updateBy;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
