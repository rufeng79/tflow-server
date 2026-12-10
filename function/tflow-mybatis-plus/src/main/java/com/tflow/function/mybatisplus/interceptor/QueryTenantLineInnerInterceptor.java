package com.tflow.function.mybatisplus.interceptor;

import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;

import java.sql.Connection;
import java.sql.SQLException;

public class QueryTenantLineInnerInterceptor extends TenantLineInnerInterceptor {

    public QueryTenantLineInnerInterceptor(TenantLineHandler tenantLineHandler) {
        super(tenantLineHandler);
    }

    @Override
    public void beforeQuery(Executor executor, MappedStatement ms, Object parameter, RowBounds rowBounds, ResultHandler resultHandler, BoundSql boundSql) {
        super.beforeQuery(executor, ms, parameter, rowBounds, resultHandler, boundSql);
    }

    @Override
    public void beforePrepare(StatementHandler sh, Connection connection, Integer transactionTimeout) {

    }

    @Override
    public void beforeUpdate(Executor executor, MappedStatement ms, Object parameter) throws SQLException {

    }

    @Override
    public Expression buildTableExpression(Table table, Expression where, String whereSegment) {
        Expression tenantExpression = super.buildTableExpression(table, where, whereSegment);

        if (tenantExpression == null) {
            return null;
        }

        if (!table.getName().equals("sys_permission") && !table.getName().equals("sys_oauth_client")) {
            return tenantExpression;
        }


        // tenant_id = 9 or (tenant_id = 1 and is_platform_only = 0)
        // 如果是查询 permission，那么就是查询租户自己的或者平台租户的非平台专用的权限
        EqualsTo platformTenant = new EqualsTo(new Column("tenant_id"), new LongValue(1));
        EqualsTo notPlatformOnly = new EqualsTo(new Column("is_platform_only"), new LongValue(0));
        AndExpression andSub = new AndExpression(platformTenant, notPlatformOnly);

        ParenthesedExpressionList<Expression> andSubWithBracket = new ParenthesedExpressionList<>(andSub);

        OrExpression orExpression = new OrExpression(tenantExpression, andSubWithBracket);

        return new ParenthesedExpressionList<>(orExpression);
    }
}
