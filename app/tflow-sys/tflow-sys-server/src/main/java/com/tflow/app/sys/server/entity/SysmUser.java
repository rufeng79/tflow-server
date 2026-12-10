package com.tflow.app.sys.server.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.tflow.app.sys.server.support.LongListJsonTypeHandler;
import lombok.Data;
import org.apache.ibatis.type.JdbcType;

import java.util.Date;
import java.util.List;

/**
 * 新版「系统管理」用户 —— 对应表 {@code user}。
 *
 * <p>与老版 {@code sys_user}（登录账号表）是两套独立实现，数据互不相通：
 * 老表负责认证（username / password），本表负责组织人事信息。
 * 两者的关联靠 {@code username} —— 登录用户按用户名映射到本表，
 * 从而算出他的角色与菜单（见 {@code SysmPermissionServiceImpl#getMenuTree}）。
 *
 * <p>{@code autoResultMap}：冗余的 id list 列用 {@link LongListJsonTypeHandler} 读写，
 * 需要实体自己声明结果映射。
 */
@Data
@TableName(value = "sys_user", autoResultMap = true)
public class SysmUser {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属租户 id，插入时按当前租户上下文自动填充
     */
    @TableField(fill = FieldFill.INSERT)
    private Long tenantId;

    /**
     * 行政直接上级的用户 id
     *
     * <p>{@code ALWAYS}：显式传 {@code null} 表示清空直属上级，必须落库。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long leaderId;

    private String username;

    /**
     * 姓名
     */
    private String displayName;

    private String email;

    /**
     * 手机号 —— docs/API.md §1.1 / §1.12 的个人资料字段，未填写为 {@code null}。
     */
    private String phone;

    /**
     * 登录密码 —— 落库的是 {@code DelegatingPasswordEncoder} 哈希（形如
     * {@code {bcrypt}$2a$10$...}），明文只在创建 / 重置密码时通过邮件下发一次。
     */
    private String password;

    /**
     * 1 启用 / 0 禁用
     */
    private Integer status;

    /**
     * 冗余：在职（status = 1）的岗位 id list，JSON 数组，如 {@code [12,15]}。
     *
     * <p>来源是 {@code user_post} 表，由 {@code UserRedundantRefresher} 维护。
     * 用户挂的是岗位，岗位再关联职务与部门。
     */
    @TableField(value = "post_ids", typeHandler = JacksonTypeHandler.class, jdbcType = JdbcType.VARCHAR)
    private List<Long> postIds;

    /**
     * 冗余：额外角色 id list，JSON 数组，如 {@code [3,7]}。
     *
     * <p>来源是 {@code user_extra_role} 表，由 {@code UserRedundantRefresher} 维护。
     */
    @TableField(value = "extra_role_ids", typeHandler = JacksonTypeHandler.class, jdbcType = JdbcType.VARCHAR)
    private List<Long> extraRoleIds;

    /**
     * 冗余：所属公司 id —— 从所属部门逐级上溯取到的最近 {@code company} 部门。
     */
    private Long companyId;

    /**
     * 冗余：所属子公司 id —— 从所属部门逐级上溯取到的最近 {@code subsidiary} 部门。
     */
    private Long subsidiaryId;

    @TableField(fill = FieldFill.INSERT)
    private Date createTime;
}
