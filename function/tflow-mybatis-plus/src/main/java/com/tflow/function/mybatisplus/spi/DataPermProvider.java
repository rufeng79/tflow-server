package com.tflow.function.mybatisplus.spi;

import com.tflow.function.mybatisplus.bo.DataPermRule;

/**
 * 数据权限解析器 —— 由业务侧（拥有用户 / 角色 / 部门数据的服务）实现并注册成 Bean。
 *
 * <p>MyBatis 拦截器只认这个接口，不关心「角色怎么配范围、用户当前岗位是哪个」这些业务细节；
 * 没有实现 Bean 时拦截器直接放行（例如定时任务、内部调用这类没有登录用户的场景）。
 *
 * <p>实现方约定：
 * <ul>
 *   <li>拿不到当前登录用户、或用户是平台超管时，返回 {@code null}（不过滤）</li>
 *   <li>用户在这个权限点上没有任何角色配置时，也返回 {@code null}（不过滤）</li>
 *   <li>解析出来的部门集合为空时返回空列表 —— 表示一条都看不到</li>
 * </ul>
 */
public interface DataPermProvider {

    /**
     * 解析当前登录用户在指定数据权限点上的范围
     *
     * @param permCode 数据权限标识（{@code permission.perm_code}，类型为 {@code data}）
     * @return 过滤规则；{@code null} 表示不做数据权限过滤
     */
    DataPermRule resolve(String permCode);
}
