package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.api.dto.PermissionInfo;
import com.tflow.app.sys.server.dto.SysmPermissionCreateRequest;
import com.tflow.app.sys.server.dto.SysmPermissionDeleteRequest;
import com.tflow.app.sys.server.dto.SysmPermissionUpdateRequest;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPermissionDeleteResult;
import com.tflow.app.sys.server.service.SysmPermissionService;
import com.tflow.app.sys.server.support.ExcelSupport;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import com.tflow.function.common.zone.LocaleZoneContext;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

/**
 * 新版「系统管理」权限接口 —— docs/API.md §16.5。
 *
 * <p>与老版 {@code /api/permission} 是两套独立实现，数据互不相通。
 *
 * <p><b>client 维度：</b>权限按 client 严格隔离（唯一键
 * {@code (client_id, perm_code)}），所以列表接口支持按 {@code clientId} 过滤。
 *
 * <p><b>菜单树不在这个类里：</b>{@code GET /api/{appName}/menus} 是「会话上下文相关的
 * 读操作」，和 {@code /currentUser} 一样由资源服务器的 {@code MenuTreeFilter} 应答，
 * 数据走 {@code PermissionFeignClient} 调本服务的内部端点。这样菜单跟着登录态一起
 * 落在调用方自己的应用名下，前端不必知道 sys-server 是谁。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmPermissionController {

    private final SysmPermissionService permissionService;

    /**
     * GET /api/sys-server/permissions —— 分页查询权限（扁平数组）
     *
     * @param clientId 只看某个 client 的权限；省略 = 全部
     */
    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('permission:api:list')")
    public Result<PageResponse<PermissionInfo>> listPermissions(
            @RequestParam(required = false) String permName,
            @RequestParam(required = false) String permCode,
            @RequestParam(required = false) String permType,
            @RequestParam(required = false) Long clientId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(permissionService.listPermissions(permName, permCode, permType, clientId, page, size));
    }

    /**
     * GET /api/sys-server/permissions/all —— 查询全部权限（扁平数组，不分页）
     *
     * @param clientId 只看某个 client 的权限；省略 = 全部
     */
    @GetMapping("/permissions/all")
    @PreAuthorize("hasAuthority('permission:api:list')")
    public Result<List<PermissionInfo>> listAllPermissions(
            @RequestParam(required = false) Long clientId) {
        return Result.ok(permissionService.listAllPermissions(clientId));
    }

    /**
     * GET /api/sys-server/permission/{id} —— 查询权限详情
     */
    @GetMapping("/permission/{id}")
    @PreAuthorize("hasAuthority('permission:api:detail')")
    public Result<PermissionInfo> getPermission(@PathVariable Long id) {
        return Result.ok(permissionService.getPermission(id));
    }

    /**
     * POST /api/sys-server/permission —— 创建权限
     */
    @PostMapping("/permission")
    @PreAuthorize("hasAuthority('permission:api:create')")
    public Result<PermissionInfo> createPermission(@RequestBody SysmPermissionCreateRequest request) {
        return Result.ok(permissionService.createPermission(request));
    }

    /**
     * PUT /api/sys-server/permission/{id} —— 更新权限
     */
    @PutMapping("/permission/{id}")
    @PreAuthorize("hasAuthority('permission:api:update')")
    public Result<PermissionInfo> updatePermission(@PathVariable Long id,
                                                            @RequestBody SysmPermissionUpdateRequest request) {
        return Result.ok(permissionService.updatePermission(id, request));
    }

    /**
     * DELETE /api/sys-server/permission —— 删除权限（单个 / 批量）
     *
     * <p>请求体 {@code {ids, cascade, unbindRoles}}。全有或全无：
     * 只要有一个 id 不存在、或有权限不满足条件，就一条都不删。
     */
    @DeleteMapping("/permission")
    @PreAuthorize("hasAuthority('permission:api:delete')")
    public Result<SysmPermissionDeleteResult> deletePermissions(@RequestBody SysmPermissionDeleteRequest request) {
        return Result.ok(permissionService.deletePermissions(request));
    }

    /**
     * GET /api/sys-server/permission/export —— 导出菜单为 xlsx（docs/API.md §16.5.8）
     *
     * <p>导出列与导入模板完全一致，按树序排列（父在前），
     * 所以导出的文件改完可以直接再导回来。
     *
     * @param clientId 只导出该 client（{@code sys_oauth_client.id}）下的权限；缺省导出全部
     */
    @GetMapping("/permission/export")
    @PreAuthorize("hasAuthority('permission:api:menuExport')")
    public ResponseEntity<byte[]> exportPermissions(@RequestParam(required = false) Long clientId) {
        byte[] content = permissionService.exportPermissions(clientId);
        return xlsxResponse(content, "permissions-" + LocalDate.now(todayZone()) + ".xlsx");
    }

    /**
     * GET /api/sys-server/permission/import-template —— 下载菜单导入模板（docs/API.md §16.5.9）
     *
     * <p>只有 1 行表头、无示例数据。
     */
    @GetMapping("/permission/import-template")
    @PreAuthorize("hasAuthority('permission:api:menuImportTemplate')")
    public ResponseEntity<byte[]> downloadPermissionImportTemplate() {
        byte[] content = permissionService.getPermissionImportTemplate();
        return xlsxResponse(content, "permissions-import-template.xlsx");
    }

    /**
     * POST /api/sys-server/permission/import —— 批量导入菜单（docs/API.md §16.5.10）
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库；行级错误累积到 {@code failed[]}，
     * 不影响其它行落库。
     */
    @PostMapping(value = "/permission/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('permission:api:menuImport')")
    public Result<SysmImportResult> importPermissions(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "overwriteExisting", defaultValue = "false") boolean overwriteExisting) {
        return Result.ok(permissionService.importPermissions(file, overwriteExisting));
    }

    /**
     * 拼 xlsx 下载响应。
     */
    private ResponseEntity<byte[]> xlsxResponse(byte[] content, String filename) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(ExcelSupport.XLSX_CONTENT_TYPE))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentLength(content.length)
                .body(content);
    }

    /**
     * 导出文件名里的日期按请求时区算，取不到时用系统默认时区。
     */
    private ZoneId todayZone() {
        ZoneId zone = LocaleZoneContext.getZone();
        return zone == null ? ZoneOffset.UTC : zone;
    }
}
