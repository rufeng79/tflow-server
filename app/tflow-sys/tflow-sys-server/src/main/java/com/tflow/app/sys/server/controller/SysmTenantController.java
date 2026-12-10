package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmTenantCreateRequest;
import com.tflow.app.sys.server.dto.SysmTenantUpdateRequest;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmTenantCreateResponse;
import com.tflow.app.sys.server.response.SysmTenantResponse;
import com.tflow.app.sys.server.service.SysmTenantService;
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
 * 平台侧「商户管理」接口 —— docs/API.md §16.10。
 *
 * <p>商户（租户）是多租户体系里最外层的隔离单位，本接口只管商户档案本身；
 * 租户内的部门 / 职务 / 用户 / 角色等数据由各业务接口按 {@code tenantId} 自行过滤。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmTenantController {

    private final SysmTenantService tenantService;

    /**
     * GET /api/sys-server/tenants —— 分页查询商户
     */
    @GetMapping("/tenants")
    @PreAuthorize("hasAuthority('tenant:api:list')")
    public Result<PageResponse<SysmTenantResponse>> listTenants(
            @RequestParam(required = false) String tenantName,
            @RequestParam(required = false) String tenantCode,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(tenantService.listTenants(tenantName, tenantCode, status, page, size));
    }

    /**
     * GET /api/sys-server/tenants/all —— 查询全部商户（扁平数组，不分页）
     *
     * <p>顶栏「当前商户」切换下拉用的全量商户。<b>只有平台租户（tenant_id = 1）能调</b>，
     * 商户档案本身就是平台侧的东西，普通租户没有切换的余地。
     */
    @GetMapping("/tenants/all")
    @PreAuthorize("hasAuthority('tenant:api:list')")
    public Result<List<SysmTenantResponse>> listAllTenants() {
        return Result.ok(tenantService.listAllTenants());
    }

    /**
     * POST /api/sys-server/tenant —— 创建商户
     */
    @PostMapping("/tenant")
    @PreAuthorize("hasAuthority('tenant:api:create')")
    public Result<SysmTenantCreateResponse> createTenant(@RequestBody SysmTenantCreateRequest request) {
        return Result.ok(tenantService.createTenant(request));
    }

    /**
     * PUT /api/sys-server/tenant/{id} —— 更新商户（只更新传了的字段）
     */
    @PutMapping("/tenant/{id}")
    @PreAuthorize("hasAuthority('tenant:api:update')")
    public Result<SysmTenantResponse> updateTenant(@PathVariable Long id,
                                                    @RequestBody SysmTenantUpdateRequest request) {
        return Result.ok(tenantService.updateTenant(id, request));
    }

    /**
     * DELETE /api/sys-server/tenant/{id} —— 删除商户
     *
     * <p>会连带删掉该商户下的部门、职务、用户、角色、权限等数据。
     */
    @DeleteMapping("/tenant/{id}")
    @PreAuthorize("hasAuthority('tenant:api:delete')")
    public Result<SysmTenantResponse> deleteTenant(@PathVariable Long id) {
        return Result.ok(tenantService.deleteTenant(id));
    }

    /**
     * GET /api/sys-server/tenant/export —— 导出商户为 xlsx（docs/API.md §16.10.5）
     *
     * <p>导出列与导入模板完全一致，所以导出的文件改完可以直接再导回来。
     */
    @GetMapping("/tenant/export")
    @PreAuthorize("hasAuthority('tenant:api:export')")
    public ResponseEntity<byte[]> exportTenants() {
        byte[] content = tenantService.exportTenants();
        return xlsxResponse(content, "tenants-" + LocalDate.now(todayZone()) + ".xlsx");
    }

    /**
     * GET /api/sys-server/tenant/import-template —— 下载商户导入模板（docs/API.md §16.10.6）
     *
     * <p>只有 1 行表头、无示例数据。
     */
    @GetMapping("/tenant/import-template")
    @PreAuthorize("hasAuthority('tenant:api:importTemplate')")
    public ResponseEntity<byte[]> downloadTenantImportTemplate() {
        byte[] content = tenantService.getTenantImportTemplate();
        return xlsxResponse(content, "tenants-import-template.xlsx");
    }

    /**
     * POST /api/sys-server/tenant/import —— 批量导入商户（docs/API.md §16.10.7）
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库；行级错误累积到 {@code failed[]}，
     * 不影响其它行落库。
     */
    @PostMapping(value = "/tenant/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('tenant:api:import')")
    public Result<SysmImportResult> importTenants(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "overwriteExisting", defaultValue = "false") boolean overwriteExisting) {
        return Result.ok(tenantService.importTenants(file, overwriteExisting));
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
