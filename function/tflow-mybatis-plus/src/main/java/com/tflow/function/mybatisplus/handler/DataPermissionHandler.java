package com.tflow.function.mybatisplus.handler;

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import com.tflow.function.mybatisplus.bo.DataPermRule;
import com.tflow.function.mybatisplus.bo.DataPermStrategy;
import com.tflow.function.mybatisplus.helper.DataPermHelper;
import com.tflow.function.mybatisplus.spi.DataPermProvider;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据权限 SQL 改写 —— 把「当前用户在该权限点上的最大范围」翻译成 WHERE 条件。
 *
 * <p>条件形式只有两种：
 * <ul>
 *   <li>仅本人：{@code userColumn = 当前用户 id}</li>
 *   <li>其它范围：{@code deptColumn IN (解析出来的部门 id)}；集合为空时退化成 {@code 1 = 0}（一条都不给）</li>
 * </ul>
 *
 * <p><b>解析器是懒加载的：</b>实现方是业务模块里的 Bean，构造拦截器时可能还没就绪，
 * 而且有些应用（比如纯内部任务）根本没有登录用户 —— 所以每次查询时才去取，取不到就放行。
 *
 * <p><b>递归保护：</b>解析器自己要查用户 / 角色表，如果那些 Mapper 也标了注解会再次进到这里；
 * 用 ThreadLocal 标记「正在解析」，嵌套时直接放行，避免无限递归。
 */
public class DataPermissionHandler implements MultiDataPermissionHandler {

    /**
     * 业务侧的数据权限解析器；没有实现 Bean 时为 null
     */
    private final ObjectProvider<DataPermProvider> dataPermProvider;

    /**
     * 当前线程是否正在解析数据权限
     */
    private static final ThreadLocal<Boolean> RESOLVING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public DataPermissionHandler(ObjectProvider<DataPermProvider> dataPermProvider) {
        this.dataPermProvider = dataPermProvider;
    }

    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        DataPermStrategy strategy = DataPermHelper.getDataPermStrategy(mappedStatementId);
        if (strategy == null) {
            return null;
        }
        if (table == null || !strategy.matchesTable(table.getName())) {
            return null;
        }

        DataPermRule rule = resolve(strategy.permCode());
        if (rule == null) {
            return new EqualsTo(new LongValue(1), new LongValue(0));
        }
        if (rule.isSelf()) {
            return new EqualsTo(new Column(table, strategy.userColumnOrDefault()), new LongValue(rule.userId()));
        }

        List<Long> deptIds = rule.deptIds();
        if (deptIds == null || deptIds.isEmpty()) {
            // 范围解析出来是空集合：这个人在这个权限点下一条都看不到
            return new EqualsTo(new LongValue(1), new LongValue(0));
        }
        List<Expression> values = new ArrayList<>(deptIds.size());
        for (Long deptId : deptIds) {
            if (deptId != null) {
                values.add(new LongValue(deptId));
            }
        }
        if (values.isEmpty()) {
            return new EqualsTo(new LongValue(1), new LongValue(0));
        }
        return new InExpression(new Column(table, strategy.deptColumnOrDefault()),
                new ParenthesedExpressionList<>(values));
    }

    /**
     * 取解析器并解析；解析期间置上标记，避免解析器内部的查询再次触发数据权限
     */
    private DataPermRule resolve(String permCode) {
        if (Boolean.TRUE.equals(RESOLVING.get())) {
            return null;
        }
        DataPermProvider provider = dataPermProvider.getIfAvailable();
        if (provider == null) {
            return null;
        }
        RESOLVING.set(Boolean.TRUE);
        try {
            return provider.resolve(permCode);
        } finally {
            RESOLVING.set(Boolean.FALSE);
        }
    }
}
