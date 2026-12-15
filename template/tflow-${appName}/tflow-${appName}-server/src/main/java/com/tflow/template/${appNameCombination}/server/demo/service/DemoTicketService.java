package com.tflow.template.${appNameCombination}.server.demo.service;

import com.tflow.template.${appNameCombination}.server.demo.dto.TicketResponse;
import com.tflow.template.${appNameCombination}.server.demo.dto.TicketSaveRequest;
import com.tflow.function.common.struct.PageResponse;

/**
 * 权限示例的工单服务。
 *
 * <p>注意这里<b>没有任何权限判断</b>：接口权限交给 Controller 上的
 * {@code @PreAuthorize}，数据权限交给 Mapper 上的 {@code @DataPerm}。
 * 把校验写在 service 里是最容易漏的口子（新加一个入口就忘了加一次判断）。
 */
public interface DemoTicketService {

    /**
     * 分页列表 —— 结果已经被数据权限收窄过
     */
    PageResponse<TicketResponse> page(String keyword, Integer status, int page, int size);

    /**
     * 详情 —— 越权的 id 会被数据权限挡成「不存在」
     */
    TicketResponse detail(Long id);

    /**
     * 新建
     *
     * @return 新工单 id
     */
    Long create(TicketSaveRequest request);

    /**
     * 修改
     */
    void update(Long id, TicketSaveRequest request);

    /**
     * 删除
     */
    void delete(Long id);
}
