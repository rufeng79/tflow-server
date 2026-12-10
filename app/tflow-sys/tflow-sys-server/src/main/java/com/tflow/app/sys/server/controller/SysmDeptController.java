package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmDeptCreateRequest;
import com.tflow.app.sys.server.dto.SysmDeptUpdateRequest;
import com.tflow.app.sys.server.response.SysmDeptNode;
import com.tflow.app.sys.server.response.SysmDeptResponse;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.service.SysmDeptService;
import com.tflow.app.sys.server.support.ExcelSupport;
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
 * 新版「系统管理」部门接口 —— docs/API.md §16.1。
 *
 * <p>与老版 {@code /api/department} 是两套独立实现，数据互不相通。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmDeptController {

    private final SysmDeptService deptService;

    /**
     * GET /api/sys-server/depts —— 查询部门树（不分页）
     */
    @GetMapping("/depts")
    @PreAuthorize("hasAuthority('dept:api:tree')")
    public Result<List<SysmDeptNode>> listDepts() {
        return Result.ok(deptService.getDeptTree());
    }

    /**
     * POST /api/sys-server/dept —— 创建部门
     */
    @PostMapping("/dept")
    @PreAuthorize("hasAuthority('dept:api:create')")
    public Result<SysmDeptResponse> createDept(@RequestBody SysmDeptCreateRequest request) {
        return Result.ok(deptService.createDept(request));
    }

    /**
     * PUT /api/sys-server/dept/{id} —— 更新部门
     */
    @PutMapping("/dept/{id}")
    @PreAuthorize("hasAuthority('dept:api:update')")
    public Result<SysmDeptResponse> updateDept(@PathVariable Long id, @RequestBody SysmDeptUpdateRequest request) {
        return Result.ok(deptService.updateDept(id, request));
    }

    /**
     * DELETE /api/sys-server/dept/{id} —— 删除部门
     */
    @DeleteMapping("/dept/{id}")
    @PreAuthorize("hasAuthority('dept:api:delete')")
    public Result<SysmDeptResponse> deleteDept(@PathVariable Long id) {
        return Result.ok(deptService.deleteDept(id));
    }

    /**
     * GET /api/sys-server/dept/export —— 导出部门树为 xlsx（docs/API.md §16.1.5）
     *
     * <p>导出列与导入模板完全一致，所以导出的文件改完可以直接再导回来。
     */
    @GetMapping("/dept/export")
    @PreAuthorize("hasAuthority('dept:api:export')")
    public ResponseEntity<byte[]> exportDepts() {
        byte[] content = deptService.exportDepts();
        return xlsxResponse(content, "depts-" + LocalDate.now(todayZone()) + ".xlsx");
    }

    /**
     * GET /api/sys-server/dept/import-template —— 下载部门导入模板（docs/API.md §16.1.6）
     *
     * <p>只有 1 行表头、无示例数据。
     */
    @GetMapping("/dept/import-template")
    @PreAuthorize("hasAuthority('dept:api:importTemplate')")
    public ResponseEntity<byte[]> downloadDeptImportTemplate() {
        byte[] content = deptService.getDeptImportTemplate();
        return xlsxResponse(content, "depts-import-template.xlsx");
    }

    /**
     * POST /api/sys-server/dept/import —— 批量导入部门（docs/API.md §16.1.7）
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库；行级错误累积到 {@code failed[]}，
     * 不影响其它行落库。
     */
    @PostMapping(value = "/dept/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('dept:api:import')")
    public Result<SysmImportResult> importDepts(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "overwriteExisting", defaultValue = "false") boolean overwriteExisting) {
        return Result.ok(deptService.importDepts(file, overwriteExisting));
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
