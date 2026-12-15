package com.tflow.template.${appNameCombination}.server.demo.controller;

import com.tflow.template.${appNameCombination}.server.demo.DemoPermission;
import com.tflow.template.${appNameCombination}.server.demo.dto.TicketResponse;
import com.tflow.template.${appNameCombination}.server.demo.dto.TicketSaveRequest;
import com.tflow.template.${appNameCombination}.server.demo.service.DemoTicketService;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工单接口 —— <b>接口权限（api）的示例</b>。
 *
 * <p>{@code @PreAuthorize("hasAuthority('xxx')")} 里的 {@code xxx} 会被
 * {@code ApiAuthorizationManager} 送到 sys-server 校验：
 * 「当前用户有没有本 client 下的这条权限」。用户没登录 → 401；
 * 登录了但这个码没授给他 → 403（{@code ACCESS_DENIED}）。
 *
 * <p><b>四个层级在这里的配合方式：</b>
 * <pre>
 * 菜单码 demo:menu:ticket        → 侧边栏里有没有「工单」这一项
 * 按钮码 demo:button:ticketCreate → 页面上「新建」按钮显不显示
 * 接口码 demo:api:ticketCreate    → 这个 POST 到底能不能调（真正的闸门）
 * 数据码 demo:data:ticketList     → 查出来的列表里有哪些部门的数据
 * </pre>
 * 前两个是「体验」，后两个才是「安全」—— 所以示例里刻意让它们各自独立成码：
 * 只给按钮码不给接口码，按钮点下去会 403；这正是去掉前端判断后应该发生的事。
 *
 * <p><b>关于 {@code @PreAuthorize} 的 hot path：</b>每调一次接口都会走一次
 * Feign 到 sys-server（那边有缓存）。所以不要在一个方法上挂一长串
 * {@code hasAllAuthorities}，需要「一次校验多条」时优先用一个合并后的码。
 */
@RestController
@RequestMapping("/api/" + DemoPermission.APP_NAME + "/demo/tickets")
@RequiredArgsConstructor
public class DemoTicketController {

    private final DemoTicketService ticketService;

    /**
     * 分页列表
     *
     * <p>需要接口码；返回的数据还会被数据权限收窄一次 ——
     * 「能调接口」和「能看到几条」是两件事。
     */
    @GetMapping
    @PreAuthorize("hasAuthority('" + DemoPermission.API_TICKET_LIST + "')")
    public Result<PageResponse<TicketResponse>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(ticketService.page(keyword, status, page, size));
    }

    /**
     * 详情
     *
     * <p>越权的 id 返回的是业务错误 `DEMO-TICKET-404`（HTTP 200 + success=false），
     * 而不是 403 —— 不暴露「这条数据存在」。
     */
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + DemoPermission.API_TICKET_VIEW + "')")
    public Result<TicketResponse> detail(@PathVariable Long id) {
        return Result.ok(ticketService.detail(id));
    }

    /**
     * 新建
     */
    @PostMapping
    @PreAuthorize("hasAuthority('" + DemoPermission.API_TICKET_CREATE + "')")
    public Result<Long> create(@RequestBody @Valid TicketSaveRequest request) {
        return Result.ok(ticketService.create(request));
    }

    /**
     * 修改
     */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + DemoPermission.API_TICKET_UPDATE + "')")
    public Result<Void> update(@PathVariable Long id,
                               @RequestBody @Valid TicketSaveRequest request) {
        ticketService.update(id, request);
        return Result.ok();
    }

    /**
     * 删除
     */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('" + DemoPermission.API_TICKET_DELETE + "')")
    public Result<Void> delete(@PathVariable Long id) {
        ticketService.delete(id);
        return Result.ok();
    }
}
