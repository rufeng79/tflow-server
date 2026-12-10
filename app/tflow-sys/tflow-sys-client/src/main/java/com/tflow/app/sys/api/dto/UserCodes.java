package com.tflow.app.sys.api.dto;

import lombok.Data;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 用户的职务 / 角色标识 —— 登录时放进 JWT，业务侧按它圈候选人、算数据权限。
 *
 * <p><b>一律存 id，不存编码</b>：编码（{@code position.pos_code} / {@code role.role_code}）
 * 是业务可改的字段，改了名字历史候选池就对不上了；id 是稳定的。
 *
 * <p><b>token 只描述「当前登录的那一个岗位」</b>：
 * <ul>
 *   <li>{@code positionId} / {@code positionLevel} —— 当前岗位对应职务的 id 与等级，
 *       单值；岗位所属部门就是本对象里的 {@code deptId} / {@code topDeptId} /
 *       {@code companyId} / {@code subsidiaryId}，不再把部门拼进职务编码</li>
 *   <li>{@code postRoleCodes} —— 当前岗位通过 {@code post_role} 拿到的角色 + 数据范围，
 *       格式 {@code 角色id:范围:部门id,部门id}</li>
 *   <li>{@code userRoleCodes} —— 当前岗位上的额外角色（{@code user_extra_role}）+
 *       数据范围，格式同上；第三段为空表示这条额外角色没配范围</li>
 * </ul>
 * 范围取值见 {@code DataScopeType}：{@code COMPANY / SUBSIDIARY / TOP_DEPT / DEPT / SELF}，
 * 第三段部门是角色上选填的「再限定」。
 *
 * <p>另外带一个 {@code topDeptId}：当前岗位部门向上回溯到的最高一级「部门」，
 * 候选池按「发起人所在 = 顶级部门」圈人时用它比对。
 */
@Data
public class UserCodes {

    /**
     * 当前登录岗位对应的职务 id（{@code post.position_id}）—— 写进 {@code position_id}
     */
    private Long positionId;

    /**
     * 该职务的等级（{@code position.pos_level}）—— 写进 {@code position_level}
     */
    private Integer positionLevel;

    /**
     * 当前岗位带来的角色 + 数据范围，格式 {@code 角色id:范围:部门id,部门id}（如 {@code 12:COMPANY:}）
     */
    private Set<String> postRoleCodes = new LinkedHashSet<>();

    /**
     * 当前岗位上的额外角色 + 数据范围，格式同 {@link #postRoleCodes}
     */
    private Set<String> userRoleCodes = new LinkedHashSet<>();

    /**
     * 顶级部门 id —— 当前岗位部门向上回溯到的最高一级「部门」类型的部门；
     * 整条链上没有部门（例如直接挂在公司 / 子公司上）时为 {@code null}
     */
    private Long topDeptId;

    /**
     * 用户所属部门 —— 取当前登录岗位（{@code user_post.is_current = 1}）的部门
     *
     * <p>签发 token 时用它覆盖 {@code dept_id}：切换岗位后只要重新签发，
     * 部门上下文就跟着换，不依赖登录时的快照。
     */
    private Long deptId;

    /**
     * 当前登录岗位 id —— 取 {@code user_post.is_current = 1} 的那条任职记录的 {@code post_id}
     *
     * <p>签发 token 时写进 {@code current_post_id}。前端拿 {@code GET /currentUser}
     * 返回的值和界面上的岗位比对，发现 token 还没换过来就重新续签。
     */
    private Long currentPostId;

    /**
     * 所属公司 id —— 当前登录岗位部门上溯到的最近 {@code company} 节点
     */
    private Long companyId;

    /**
     * 所属子公司 id —— 当前登录岗位部门上溯到的最近 {@code subsidiary} 节点
     */
    private Long subsidiaryId;
}
