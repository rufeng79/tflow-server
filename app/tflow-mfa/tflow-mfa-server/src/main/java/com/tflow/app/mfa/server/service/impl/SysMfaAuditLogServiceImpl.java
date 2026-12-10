package com.tflow.app.mfa.server.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.app.mfa.server.dto.AuditLogItemResponse;
import com.tflow.app.mfa.server.entity.SysMfaAuditLog;
import com.tflow.app.mfa.server.mapper.SysMfaAuditLogMapper;
import com.tflow.app.mfa.server.service.SysMfaAuditLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Date;

/**
 * {@link SysMfaAuditLogService} 实现。
 *
 * <p>本表 insert-only：service 没有任何写入 / 修改方法，
 * 写入由 §1 / §2 / §3 / §4 端点在各自子任务中埋点。
 */
@Service
@RequiredArgsConstructor
public class SysMfaAuditLogServiceImpl
        extends ServiceImpl<SysMfaAuditLogMapper, SysMfaAuditLog>
        implements SysMfaAuditLogService {

    @Override
    public PageResponse<AuditLogItemResponse> listForCurrentUser(Long userId, String action, String outcome,
                                                                 Date start, Date end,
                                                                 int page, int size) {
        LambdaQueryWrapper<SysMfaAuditLog> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SysMfaAuditLog::getUserId, userId);
        applyFilters(wrapper, action, outcome, start, end);
        return queryPage(page, size, wrapper);
    }

    @Override
    public PageResponse<AuditLogItemResponse> listForAdmin(Long userId, String action, String outcome,
                                                           Date start, Date end,
                                                           int page, int size) {
        LambdaQueryWrapper<SysMfaAuditLog> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.eq(SysMfaAuditLog::getUserId, userId);
        }
        applyFilters(wrapper, action, outcome, start, end);
        return queryPage(page, size, wrapper);
    }

    private static void applyFilters(LambdaQueryWrapper<SysMfaAuditLog> wrapper,
                                     String action, String outcome,
                                     Date start, Date end) {
        if (action != null && !action.isBlank()) {
            wrapper.eq(SysMfaAuditLog::getAction, action);
        }
        if (outcome != null && !outcome.isBlank()) {
            wrapper.eq(SysMfaAuditLog::getOutcome, outcome);
        }
        if (start != null) {
            wrapper.ge(SysMfaAuditLog::getCreateTime, start);
        }
        if (end != null) {
            wrapper.lt(SysMfaAuditLog::getCreateTime, end);
        }
        wrapper.orderByDesc(SysMfaAuditLog::getId);
    }

    private PageResponse<AuditLogItemResponse> queryPage(int page, int size,
                                                        LambdaQueryWrapper<SysMfaAuditLog> wrapper) {
        Page<SysMfaAuditLog> pageRequest = new Page<>(page, size);
        Page<SysMfaAuditLog> pageResult = baseMapper.selectPage(pageRequest, wrapper);
        return new PageResponse<>(
                pageResult.getRecords().stream().map(AuditLogItemResponse::from).toList(),
                (int) pageResult.getCurrent(),
                (int) pageResult.getSize(),
                pageResult.getTotal()
        );
    }
}