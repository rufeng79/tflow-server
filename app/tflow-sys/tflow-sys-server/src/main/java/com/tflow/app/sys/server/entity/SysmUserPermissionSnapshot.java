package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

/**
 * 用户权限快照 —— 对应表 {@code sys_user_permission_snapshot}。
 *
 * <p><b>一行 = 一个用户</b>：{@link #roleIds} / {@link #permIds} 两个 JSON 数组，
 * 装下这个人拥有的全部角色 id 与权限 id。鉴权时按 {@code user_id}（唯一键）取一行，
 * 反序列化一次就得到两个 {@code Set<Long>}，不再从
 * {@code user_post → post_role → role_perm} 现算。
 *
 * <p><b>为什么是两个字段而不是按行存：</b>一个用户往往有几百个权限 id，
 * 按「用户 + 单个 id」存行的话，一次校验要回传几百行；JSON 数组永远只有一行。
 * 角色不区分 scope，直接存 id。
 *
 * <p><b>谁写：</b>{@code SysUserPermissionSnapshotService} —— 所有授权关系的变更点
 * （分配岗位、直授额外角色、岗位绑角色、角色绑权限）在事务内刷新；
 * 这是派生数据，随时可以由源表重建。
 *
 * <p><b>{@link #expireAt}：</b>额外角色可能带过期时间。快照物化之后读的时候没法再按行过滤，
 * 所以记下「这批角色里最早的到期时间」；读到时若已过期，先重建这一行再返回。
 */
@Data
@TableName("sys_user_permission_snapshot")
public class SysmUserPermissionSnapshot {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    private Long userId;

    /**
     * 角色 id 数组（JSON），如 {@code [1,3,7]}；不区分 scope
     */
    private String roleIds;

    /**
     * 权限 id 数组（JSON），如 {@code [12,15]}；角色带的权限并集
     */
    private String permIds;

    /**
     * 角色里最早的到期时间，{@code null} 表示都不会过期
     */
    private Date expireAt;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Date updateTime;
}
