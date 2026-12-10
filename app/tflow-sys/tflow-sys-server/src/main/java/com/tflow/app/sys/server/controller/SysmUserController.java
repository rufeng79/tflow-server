package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmUserCreateRequest;
import com.tflow.app.sys.server.dto.SysmUserUpdateRequest;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmUserCreateResponse;
import com.tflow.app.sys.server.response.SysmUserPasswordResponse;
import com.tflow.app.sys.server.response.SysmUserResponse;
import com.tflow.app.sys.server.response.SysmUserSimpleResponse;
import com.tflow.app.sys.server.service.SysmUserService;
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
 * 新版「系统管理」用户接口 —— docs/API.md §16.3。
 *
 * <p>与老版 {@code /api/user} 是两套独立实现，数据互不相通。
 */
@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysmUserController {

    private final SysmUserService userService;

    /**
     * GET /api/sys-server/users —— 分页查询用户
     */
    @GetMapping("/users")
    @PreAuthorize("hasAuthority('user:api:list')")
    public Result<PageResponse<SysmUserResponse>> listUsers(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String displayName,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long leaderId,
            @RequestParam(required = false) Long postId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(userService.listUsers(username, displayName, email, status, deptId, leaderId,
                postId, page, size));
    }

    /**
     * GET /api/sys-server/users/all —— 查询全部用户（原始字段，不分页）
     */
    @GetMapping("/users/all")
    @PreAuthorize("hasAuthority('user:api:list')")
    public Result<List<SysmUserSimpleResponse>> listAllUsers() {
        return Result.ok(userService.listAllUsers());
    }

    /**
     * GET /api/sys-server/user/{id} —— 查询用户详情
     */
    @GetMapping("/user/{id}")
    @PreAuthorize("hasAuthority('user:api:detail')")
    public Result<SysmUserResponse> getUser(@PathVariable Long id) {
        return Result.ok(userService.getUser(id));
    }

    /**
     * POST /api/sys-server/user —— 创建用户
     */
    @PostMapping("/user")
    @PreAuthorize("hasAuthority('user:api:create')")
    public Result<SysmUserCreateResponse> createUser(@RequestBody SysmUserCreateRequest request) {
        return Result.ok(userService.createUser(request));
    }

    /**
     * PUT /api/sys-server/user/{id} —— 更新用户
     */
    @PutMapping("/user/{id}")
    @PreAuthorize("hasAuthority('user:api:update')")
    public Result<SysmUserResponse> updateUser(@PathVariable Long id, @RequestBody SysmUserUpdateRequest request) {
        return Result.ok(userService.updateUser(id, request));
    }

    /**
     * DELETE /api/sys-server/user/{id} —— 删除用户（级联清理职务绑定与额外角色）
     */
    @DeleteMapping("/user/{id}")
    @PreAuthorize("hasAuthority('user:api:delete')")
    public Result<SysmUserResponse> deleteUser(@PathVariable Long id) {
        return Result.ok(userService.deleteUser(id));
    }

    /**
     * PUT /api/sys-server/user/{id}/password —— 重置密码
     *
     * <p>服务端生成 16 位随机密码并落库哈希，明文邮件发给用户本人，
     * 同时把新密码放进响应，供前端一次性展示。
     */
    @PutMapping("/user/{id}/password")
    @PreAuthorize("hasAuthority('user:api:update')")
    public Result<SysmUserPasswordResponse> resetPassword(@PathVariable Long id) {
        return Result.ok(userService.resetPassword(id));
    }

    /**
     * GET /api/sys-server/user/export —— 导出用户为 xlsx（docs/API.md §16.3.8）
     *
     * <p>导出列与导入模板完全一致，所以导出的文件改完可以直接再导回来。
     */
    @GetMapping("/user/export")
    @PreAuthorize("hasAuthority('user:api:export')")
    public ResponseEntity<byte[]> exportUsers() {
        byte[] content = userService.exportUsers();
        return xlsxResponse(content, "users-" + LocalDate.now(todayZone()) + ".xlsx");
    }

    /**
     * GET /api/sys-server/user/import-template —— 下载用户导入模板（docs/API.md §16.3.9）
     *
     * <p>只有 1 行表头、无示例数据。
     */
    @GetMapping("/user/import-template")
    @PreAuthorize("hasAuthority('user:api:importTemplate')")
    public ResponseEntity<byte[]> downloadUserImportTemplate() {
        byte[] content = userService.getUserImportTemplate();
        return xlsxResponse(content, "users-import-template.xlsx");
    }

    /**
     * POST /api/sys-server/user/import —— 批量导入用户（docs/API.md §16.3.10）
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库；行级错误累积到 {@code failed[]}，
     * 不影响其它行落库。新建用户的初始密码由服务端生成并邮件下发。
     */
    @PostMapping(value = "/user/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('user:api:import')")
    public Result<SysmImportResult> importUsers(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "overwriteExisting", defaultValue = "false") boolean overwriteExisting) {
        return Result.ok(userService.importUsers(file, overwriteExisting));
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
