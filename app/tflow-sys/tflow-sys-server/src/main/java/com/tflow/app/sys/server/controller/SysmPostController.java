package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmPostCreateRequest;
import com.tflow.app.sys.server.dto.SysmPostUpdateRequest;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPostResponse;
import com.tflow.app.sys.server.service.SysmPostService;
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
 * 新版「系统管理」岗位接口 —— docs/API.md §16.11。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmPostController {

    private final SysmPostService postService;

    /**
     * GET /api/sys-server/posts —— 分页查询岗位
     */
    @GetMapping("/posts")
    @PreAuthorize("hasAuthority('post:api:list')")
    public Result<PageResponse<SysmPostResponse>> listPosts(
            @RequestParam(required = false) String postName,
            @RequestParam(required = false) String postCode,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long positionId,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(postService.listPosts(postName, postCode, deptId, positionId, status, page, size));
    }

    /**
     * GET /api/sys-server/posts/all —— 查询全部岗位（扁平数组，不分页）
     */
    @GetMapping("/posts/all")
    @PreAuthorize("hasAuthority('post:api:list')")
    public Result<List<SysmPostResponse>> listAllPosts(
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long positionId) {
        return Result.ok(postService.listAllPosts(deptId, positionId));
    }

    /**
     * POST /api/sys-server/post —— 创建岗位
     */
    @PostMapping("/post")
    @PreAuthorize("hasAuthority('post:api:create')")
    public Result<SysmPostResponse> createPost(@RequestBody SysmPostCreateRequest request) {
        return Result.ok(postService.createPost(request));
    }

    /**
     * PUT /api/sys-server/post/{id} —— 更新岗位
     */
    @PutMapping("/post/{id}")
    @PreAuthorize("hasAuthority('post:api:update')")
    public Result<SysmPostResponse> updatePost(@PathVariable Long id,
                                               @RequestBody SysmPostUpdateRequest request) {
        return Result.ok(postService.updatePost(id, request));
    }

    /**
     * DELETE /api/sys-server/post/{id} —— 删除岗位
     */
    @DeleteMapping("/post/{id}")
    @PreAuthorize("hasAuthority('post:api:delete')")
    public Result<SysmPostResponse> deletePost(@PathVariable Long id) {
        return Result.ok(postService.deletePost(id));
    }

    /**
     * GET /api/sys-server/post/export —— 导出岗位为 xlsx（docs/API.md §16.11.6）
     *
     * <p>导出列与导入模板完全一致，所以导出的文件改完可以直接再导回来。
     */
    @GetMapping("/post/export")
    @PreAuthorize("hasAuthority('post:api:export')")
    public ResponseEntity<byte[]> exportPosts() {
        byte[] content = postService.exportPosts();
        return xlsxResponse(content, "posts-" + LocalDate.now(todayZone()) + ".xlsx");
    }

    /**
     * GET /api/sys-server/post/import-template —— 下载岗位导入模板（docs/API.md §16.11.7）
     *
     * <p>只有 1 行表头、无示例数据。
     */
    @GetMapping("/post/import-template")
    @PreAuthorize("hasAuthority('post:api:importTemplate')")
    public ResponseEntity<byte[]> downloadPostImportTemplate() {
        byte[] content = postService.getPostImportTemplate();
        return xlsxResponse(content, "posts-import-template.xlsx");
    }

    /**
     * POST /api/sys-server/post/import —— 批量导入岗位（docs/API.md §16.11.8）
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库；行级错误累积到 {@code failed[]}，
     * 不影响其它行落库。
     */
    @PostMapping(value = "/post/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('post:api:import')")
    public Result<SysmImportResult> importPosts(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "overwriteExisting", defaultValue = "false") boolean overwriteExisting) {
        return Result.ok(postService.importPosts(file, overwriteExisting));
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
