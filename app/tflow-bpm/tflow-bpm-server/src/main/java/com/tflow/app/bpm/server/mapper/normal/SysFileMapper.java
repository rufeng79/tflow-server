package com.tflow.app.bpm.server.mapper.normal;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.tflow.app.bpm.server.entity.SysFile;
import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

/**
 * 附件元数据 Mapper。
 *
 * <p>常规查询由多租户拦截器自动加 {@code tenant_id} 条件；
 * 只有「超时临时附件清理」是跨租户的运维动作，用
 * {@link InterceptorIgnore} 显式绕过 —— 定时线程里没有租户上下文。
 */
public interface SysFileMapper extends BaseMapper<SysFile> {

    /**
     * 跨租户捞超时未绑定的临时附件
     */
    @InterceptorIgnore(tenantLine = "true")
    List<SysFile> selectExpiredTemporary(@Param("before") Date before, @Param("limit") int limit);

    /**
     * 跨租户按 id 批量删除（清理用；对象体由调用方删除）
     */
    @InterceptorIgnore(tenantLine = "true")
    int deleteByIdsIgnoreTenant(@Param("ids") List<Long> ids);
}
