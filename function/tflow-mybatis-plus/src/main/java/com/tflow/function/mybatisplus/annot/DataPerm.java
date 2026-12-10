package com.tflow.function.mybatisplus.annot;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Mapper 数据权限注解 —— 配合 MyBatis-Plus 的 {@code DataPermissionInterceptor} 使用。
 *
 * <p>标在 Mapper 接口上对整个 Mapper 生效，标在方法上只对该方法生效；
 * 方法上的非空取值会覆盖接口上的同名取值（见 {@code DataPermHelper}）。
 *
 * <p>命中注解后，拦截器会按 {@link #permCode()} 去解析「当前登录用户在这个权限点上
 * 最大的数据范围」，再把范围翻译成 SQL 条件追加到语句上：
 * <ul>
 *   <li>范围是「仅本人」时，加 {@code userColumn = 当前用户 id}</li>
 *   <li>其它范围（公司 / 子公司 / 顶级部门 / 本部门）时，加 {@code deptColumn IN (部门 id 集合)}</li>
 * </ul>
 *
 * <p><b>类级注解会影响这个 Mapper 的 select / update / delete：</b>查询按范围过滤，
 * 越权的更新 / 删除会变成「命中 0 行」。只希望影响查询的话，把注解标到具体的查询方法上。
 *
 * <p>示例：
 * <pre>{@code
 * @DataPerm(permCode = "user:data:list", deptColumn = "dept_id")
 * Page<SysmUser> selectUserPage(...);
 * }</pre>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DataPerm {

    /**
     * 数据权限标识 —— 对应 {@code permission.perm_code}（该权限的 {@code perm_type = 'data'}），
     * 例如 {@code user:data:list}
     *
     * <p>为空表示不启用数据权限（方法级留空时会继承接口上的取值）。
     */
    String permCode() default "";

    /**
     * 部门字段名，默认 {@code dept_id}
     *
     * <p>表里存的是公司 id 时填 {@code company_id}，存子公司 id 时填 {@code subsidiary_id}，
     * 依此类推 —— 范围解析出来的 id 会直接与这个列的取值比对。
     */
    String deptColumn() default "";

    /**
     * 创建人字段名，默认 {@code create_by}
     *
     * <p>「仅本人」范围用它做等值过滤；表里用的是 {@code user_id} / {@code start_by} 时改这里。
     */
    String userColumn() default "";

    /**
     * 只对指定表生效（物理表名，忽略别名与大小写）
     *
     * <p>留空表示语句里出现的每张表都加条件 —— 单表查询这样最省事；
     * 多表 JOIN 且只有主表有部门列时，务必填上主表名。
     */
    String table() default "";
}
