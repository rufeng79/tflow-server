package com.tflow.template.${appNameCombination}.server.demo.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tflow.template.${appNameCombination}.server.demo.dto.TicketResponse;
import com.tflow.template.${appNameCombination}.server.demo.dto.TicketSaveRequest;
import com.tflow.template.${appNameCombination}.server.demo.entity.DemoTicket;
import com.tflow.template.${appNameCombination}.server.demo.mapper.DemoTicketMapper;
import com.tflow.template.${appNameCombination}.server.demo.service.DemoTicketService;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.web.exception.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 工单服务实现 —— 刻意保持「只有业务逻辑」。
 *
 * <p>三层权限各归各位：
 * <ul>
 *   <li>接口权限：{@code DemoTicketController} 的 {@code @PreAuthorize}</li>
 *   <li>数据权限：{@link DemoTicketMapper} 的 {@code @DataPerm}</li>
 *   <li>租户隔离：MyBatis-Plus 租户拦截器（这里完全看不到）</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class DemoTicketServiceImpl implements DemoTicketService {

    /**
     * 「不存在」和「无权访问」共用一条错误 —— 不告诉调用方「这条数据存在但你没权限」，
     * 避免用 id 探测别人的数据是否存在。
     */
    private static final String TICKET_NOT_FOUND = "工单不存在或无权访问";

    private final DemoTicketMapper ticketMapper;

    @Override
    public PageResponse<TicketResponse> page(String keyword, Integer status, int page, int size) {
        Page<DemoTicket> pageResult = ticketMapper.selectTicketPage(
                new Page<>(page, size), keyword, status);
        List<TicketResponse> list = pageResult.getRecords().stream()
                .map(TicketResponse::of)
                .toList();
        return new PageResponse<>(list, (int) pageResult.getCurrent(), (int) pageResult.getSize(),
                pageResult.getTotal());
    }

    @Override
    public TicketResponse detail(Long id) {
        return TicketResponse.of(loadInScope(id));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(TicketSaveRequest request) {
        DemoTicket ticket = new DemoTicket();
        ticket.setTitle(request.getTitle());
        ticket.setContent(request.getContent());
        ticket.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        ticket.setDeptId(request.getDeptId() == null ? currentDeptId() : request.getDeptId());
        // tenantId / createBy / createTime 由 CommonMetaObjectHandler 自动填充
        ticketMapper.insert(ticket);
        return ticket.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, TicketSaveRequest request) {
        // 先用「带数据权限」的查询确认这条数据在范围内，再改
        DemoTicket existing = loadInScope(id);

        existing.setTitle(request.getTitle());
        existing.setContent(request.getContent());
        if (request.getStatus() != null) {
            existing.setStatus(request.getStatus());
        }
        if (request.getDeptId() != null) {
            existing.setDeptId(request.getDeptId());
        }
        // 按 id + 租户更新（租户拦截器会给 UPDATE 补 tenant_id）
        ticketMapper.updateById(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        DemoTicket existing = loadInScope(id);
        ticketMapper.deleteById(existing.getId());
    }

    /**
     * 查一条「当前用户在数据权限范围内」的工单 —— 查不到就直接抛业务异常。
     *
     * <p>这是数据权限作用于写操作的关键：只给列表标注解的话，
     * 用户看不见别人的数据，但拿到 id 依然能改 / 删。
     */
    private DemoTicket loadInScope(Long id) {
        DemoTicket ticket = ticketMapper.selectTicketInScope(id);
        if (ticket == null) {
            throw new BizException("DEMO-TICKET-404", TICKET_NOT_FOUND);
        }
        return ticket;
    }

    /**
     * 当前登录用户 JWT 里的部门 —— 新建时没指定归属部门就用它
     */
    private Long currentDeptId() {
        AuthUser user = UserUtils.currentUser();
        return user == null ? null : user.getDeptId();
    }
}
