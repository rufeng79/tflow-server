package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmPositionCreateRequest;
import com.tflow.app.sys.server.dto.SysmPositionUpdateRequest;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPositionLevelResponse;
import com.tflow.app.sys.server.response.SysmPositionResponse;
import com.tflow.app.sys.server.service.SysmPositionService;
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
 * 新版「系统管理」职务接口 —— docs/API.md §16.2。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmPositionController {

    private final SysmPositionService positionService;

    /**
     * GET /api/sys-server/positions —— 分页查询职务
     */
    @GetMapping("/positions")
    @PreAuthorize("hasAuthority('position:api:list')")
    public Result<PageResponse<SysmPositionResponse>> listPositions(
            @RequestParam(required = false) String posName,
            @RequestParam(required = false) String posCode,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(positionService.listPositions(posName, posCode, page, size));
    }

    /**
     * GET /api/sys-server/positions/all —— 查询全部职务（扁平数组，不分页）
     */
    @GetMapping("/positions/all")
    @PreAuthorize("hasAuthority('position:api:list')")
    public Result<List<SysmPositionResponse>> listAllPositions() {
        return Result.ok(positionService.listAllPositions());
    }

    /**
     * GET /api/sys-server/positions/levels —— 查询所有职务等级（按等级分组，名称取同级最大值）
     *
     * <p>设计器「候选职级」用它取可选的职级；与职务列表共用读权限，
     * 避免再给「能进流程设计器、但看不了职务管理」的角色单独授权。
     */
    @GetMapping("/positions/levels")
    @PreAuthorize("hasAuthority('position:api:list')")
    public Result<List<SysmPositionLevelResponse>> listPositionLevels() {
        return Result.ok(positionService.listPositionLevels());
    }

    /**
     * POST /api/sys-server/position —— 创建职务
     */
    @PostMapping("/position")
    @PreAuthorize("hasAuthority('position:api:create')")
    public Result<SysmPositionResponse> createPosition(@RequestBody SysmPositionCreateRequest request) {
        return Result.ok(positionService.createPosition(request));
    }

    /**
     * PUT /api/sys-server/position/{id} —— 更新职务
     */
    @PutMapping("/position/{id}")
    @PreAuthorize("hasAuthority('position:api:update')")
    public Result<SysmPositionResponse> updatePosition(@PathVariable Long id,
                                                        @RequestBody SysmPositionUpdateRequest request) {
        return Result.ok(positionService.updatePosition(id, request));
    }

    /**
     * DELETE /api/sys-server/position/{id} —— 删除职务
     */
    @DeleteMapping("/position/{id}")
    @PreAuthorize("hasAuthority('position:api:delete')")
    public Result<SysmPositionResponse> deletePosition(@PathVariable Long id) {
        return Result.ok(positionService.deletePosition(id));
    }

    /**
     * GET /api/sys-server/position/export —— 导出职务为 xlsx（docs/API.md §16.2.6）
     *
     * <p>导出列与导入模板完全一致，所以导出的文件改完可以直接再导回来。
     */
    @GetMapping("/position/export")
    @PreAuthorize("hasAuthority('position:api:export')")
    public ResponseEntity<byte[]> exportPositions() {
        byte[] content = positionService.exportPositions();
        return xlsxResponse(content, "positions-" + LocalDate.now(todayZone()) + ".xlsx");
    }

    /**
     * GET /api/sys-server/position/import-template —— 下载职务导入模板（docs/API.md §16.2.7）
     *
     * <p>只有 1 行表头、无示例数据。
     */
    @GetMapping("/position/import-template")
    @PreAuthorize("hasAuthority('position:api:importTemplate')")
    public ResponseEntity<byte[]> downloadPositionImportTemplate() {
        byte[] content = positionService.getPositionImportTemplate();
        return xlsxResponse(content, "positions-import-template.xlsx");
    }

    /**
     * POST /api/sys-server/position/import —— 批量导入职务（docs/API.md §16.2.8）
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库；行级错误累积到 {@code failed[]}，
     * 不影响其它行落库。
     */
    @PostMapping(value = "/position/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('position:api:import')")
    public Result<SysmImportResult> importPositions(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "overwriteExisting", defaultValue = "false") boolean overwriteExisting) {
        return Result.ok(positionService.importPositions(file, overwriteExisting));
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
