package com.tflow.function.mybatisplus.handler;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.tflow.function.common.context.TenantContextHolder;
import com.tflow.function.common.security.UserUtils;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.util.Assert;

import java.util.Date;

public class CommonMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        Long userId = UserUtils.currentUserId();

        // 假设有一个租户上下文，能够从中获取当前用户的租户
        Long tenantId = TenantContextHolder.getTenantId();

        Assert.notNull(tenantId,"tenant id can't be null");

        this.strictInsertFill(metaObject, "tenantId", Long.class, tenantId);

        this.strictInsertFill(metaObject, "createBy", Long.class, userId);
        this.strictInsertFill(metaObject, "updateBy", Long.class, userId);
        this.strictInsertFill(metaObject, "createTime", Date.class, new Date());
        this.strictInsertFill(metaObject, "updateTime", Date.class, new Date());
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        Long userId = UserUtils.currentUserId();

        this.strictInsertFill(metaObject, "updateBy", Long.class, userId);
        this.strictUpdateFill(metaObject, "updateTime", Date.class, new Date());
    }
}
