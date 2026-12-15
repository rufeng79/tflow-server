package com.tflow.template.${appNameCombination}.server.demo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tflow.template.${appNameCombination}.server.demo.DemoPermission;
import com.tflow.template.${appNameCombination}.server.demo.entity.DemoTicket;
import com.tflow.function.mybatisplus.annot.DataPerm;
import org.apache.ibatis.annotations.Param;

/**
 * 工单 Mapper —— <b>数据权限（data）的示例就在这里</b>。
 *
 * <p>{@code @DataPerm} 的语义：命中注解后，MyBatis-Plus 的
 * {@code DataPermissionInterceptor} 会回调 {@code RemoteDataPermProvider}，
 * 拿到「当前登录用户在这个权限点上最宽的数据范围」，再把它翻译成 SQL 条件追加到语句上：
 * <ul>
 *   <li>范围是 {@code SELF}（仅本人）→ 追加 {@code create_by = 当前用户 id}</li>
 *   <li>其它范围（公司 / 子公司 / 顶级部门 / 本部门）→ 追加 {@code dept_id IN (部门 id 集合)}</li>
 * </ul>
 *
 * <p><b>三个参数怎么填：</b>
 * <ul>
 *   <li>{@code permCode} —— 必须是 {@code perm_type = 'data'} 的权限码，
 *       而且这条权限已经授给了角色、角色上还配了 {@code data_scope}；
 *       三者缺一，解析结果就是 {@code null}，拦截器直接放行（「没配＝没限制」）。</li>
 *   <li>{@code deptColumn} —— 表里存部门 id 的列。业务表存的是公司 id 就写 {@code company_id}。</li>
 *   <li>{@code userColumn} —— 「仅本人」时比对的列，默认 {@code create_by}，这里显式写出来便于阅读。</li>
 *   <li>{@code table} —— 只对这张表加条件。单表查询可以省略，写上是好习惯
 *       （避免以后 JOIN 进来别的表时，把条件加到没有 dept_id 的表上直接报错）。</li>
 * </ul>
 *
 * <p><b>为什么「写操作」也要标：</b>下面 {@link #selectTicketInScope} 是 service
 * 在改 / 删之前用来「按数据权限查一次」的方法。只给列表标注解的话，
 * 用户虽然看不见别人的工单，但只要知道 id 就能直接 PUT / DELETE 改别人的数据 ——
 * 数据权限只作用于查询，不会自动拦住按 id 的写操作。
 */
public interface DemoTicketMapper extends BaseMapper<DemoTicket> {

    /**
     * 工单分页列表 —— 数据权限在这里生效
     *
     * <p>SQL 见 {@code resources/mapper/DemoTicketMapper.xml}。
     * {@code tenant_id} 不用自己写：租户拦截器会补。
     *
     * @param page    分页参数（必须是第一个参数，分页插件靠它取当前页）
     * @param keyword 标题模糊匹配，可空
     * @param status  状态过滤，可空
     */
    @DataPerm(
            permCode = DemoPermission.DATA_TICKET_LIST,
            deptColumn = "dept_id",
            userColumn = "create_by",
            table = "demo_ticket"
    )
    Page<DemoTicket> selectTicketPage(@Param("page") Page<DemoTicket> page,
                                      @Param("keyword") String keyword,
                                      @Param("status") Integer status);

    /**
     * 按 id 查一条 —— 同样带数据权限，越权的 id 查不到（返回 {@code null}）
     *
     * <p>service 用它做「详情 / 修改 / 删除」的前置校验：
     * 查不到就按「不存在或无权访问」返回，天然挡住了跨部门按 id 直改。
     */
    @DataPerm(
            permCode = DemoPermission.DATA_TICKET_LIST,
            deptColumn = "dept_id",
            userColumn = "create_by",
            table = "demo_ticket"
    )
    DemoTicket selectTicketInScope(@Param("id") Long id);
}
