package com.tflow.function.common.security.entity;

import lombok.Data;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

@Data
public class AuthUser extends User {

    private Long userId;
    private Long tenantId;

    /**
     * 所属公司 id —— 登录时从人事表带出来，放进 JWT
     */
    private Long companyId;

    /**
     * 所属子公司 id —— 登录时从人事表带出来，放进 JWT
     */
    private Long subsidiaryId;

    /**
     * 所属部门 id —— 登录时从人事表带出来，放进 JWT
     *
     * <p>候选池按「发起人所在部门」圈人时用（{@code candidate_org_type = 'dept'}）。
     * 用户直接挂在公司 / 子公司节点上时，这个值就是那个公司 / 子公司的 id。
     */
    private Long deptId;

    /**
     * 当前登录岗位 id —— 登录时从人事表带出来，放进 JWT 的 {@code current_post_id}
     *
     * <p>用户切换岗位后重新签发的 token 才会变；{@code GET /currentUser} 把它回给前端，
     * 前端拿来和自己界面上的当前岗位比对，不一致就再续一次 token。
     */
    private Long currentPostId;

    /**
     * 当前登录岗位对应的职务 id（{@code post.position_id}）—— 登录时放进 JWT。
     *
     * <p>token 只描述「当前登录的那一个岗位」，所以这里是单值，不再按岗位拼一串编码。
     * 岗位所属部门就是本对象的 {@link #deptId} / {@link #topDeptId} /
     * {@link #companyId} / {@link #subsidiaryId} —— 不再需要把部门拼进职务编码里。
     *
     * <p>存 id 不存编码：{@code position.pos_code} 是业务可改的，改了历史候选池就对不上。
     */
    private Long positionId;

    /**
     * 当前登录岗位对应职务的等级（{@code position.pos_level}）—— 登录时放进 JWT。
     */
    private Integer positionLevel;

    /**
     * 顶级部门 id —— 部门向上回溯到的最高一级「部门」类型的节点
     *
     * <p>候选池按「发起人所在 = 顶级部门」圈人时用
     * （{@code candidate_org_type = 'topDept'}，比对的是两边各自的顶级部门 id，
     * 相等即表示处在同一棵部门子树下）。
     */
    private Long topDeptId;

    /**
     * 当前岗位带来的角色 + 数据范围 —— 登录时放进 JWT 的 {@code post_role_codes}。
     *
     * <p>格式 {@code 角色id:范围:部门id,部门id}，见 {@link com.tflow.function.common.security.RoleScope}。
     */
    private Set<String> postRoleCodes = new LinkedHashSet<>();

    /**
     * 额外授予的角色 + 数据范围 —— 登录时放进 JWT 的 {@code user_role_codes}。
     *
     * <p>格式同 {@link #postRoleCodes}。额外角色的范围优先于岗位角色，
     * 数据权限解析时先在这里找，找不到才退回岗位角色。
     */
    private Set<String> userRoleCodes = new LinkedHashSet<>();

    public AuthUser(Long tenantId, Long userId, String username, @Nullable String password, Collection<? extends GrantedAuthority> authorities) {
        this(tenantId, userId, username, password, authorities, null, null);
    }

    public AuthUser(Long tenantId, Long userId, String username, @Nullable String password,
                    Collection<? extends GrantedAuthority> authorities,
                    @Nullable Long companyId, @Nullable Long subsidiaryId) {
        this(tenantId, userId, username, password, authorities, companyId, subsidiaryId, null);
    }

    public AuthUser(Long tenantId, Long userId, String username, @Nullable String password,
                    Collection<? extends GrantedAuthority> authorities,
                    @Nullable Long companyId, @Nullable Long subsidiaryId, @Nullable Long deptId) {
        super(username, password, authorities);
        this.userId = userId;
        this.tenantId = tenantId;
        this.companyId = companyId;
        this.subsidiaryId = subsidiaryId;
        this.deptId = deptId;
    }
}
