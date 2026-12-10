package com.tflow.app.sys.server.controller;

import com.tflow.app.sys.server.dto.SysmDictItemCreateRequest;
import com.tflow.app.sys.server.dto.SysmDictItemUpdateRequest;
import com.tflow.app.sys.server.dto.SysmDictTypeCreateRequest;
import com.tflow.app.sys.server.dto.SysmDictTypeUpdateRequest;
import com.tflow.app.sys.server.response.SysmDictItemResponse;
import com.tflow.app.sys.server.response.SysmDictOptionResponse;
import com.tflow.app.sys.server.response.SysmDictTypeResponse;
import com.tflow.app.sys.server.service.SysmDictService;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 数据字典接口 —— 系统管理 → 字典数据维护。
 *
 * <p>维护类接口按 {@code dict:api:*} 授权；{@link #listOptions(String)} 是业务页
 * 下拉用的只读接口（流程定义的「分类」就取它），只要求登录，
 * 免得「能配流程、看不了字典管理」的角色拿不到分类选项。
 */
@RestController
@RequestMapping("/api/sys-server/dict")
@RequiredArgsConstructor
public class SysmDictController {

    private final SysmDictService dictService;

    /**
     * GET /api/sys-server/dict/types —— 分页查询字典类型
     */
    @GetMapping("/types")
    @PreAuthorize("hasAuthority('dict:api:list')")
    public Result<PageResponse<SysmDictTypeResponse>> listTypes(
            @RequestParam(required = false) String dictCode,
            @RequestParam(required = false) String dictName,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(dictService.listTypes(dictCode, dictName, status, page, size));
    }

    /**
     * POST /api/sys-server/dict/type —— 新增字典类型
     */
    @PostMapping("/type")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('dict:api:create')")
    public Result<SysmDictTypeResponse> createType(@RequestBody SysmDictTypeCreateRequest request) {
        return Result.ok(dictService.createType(request));
    }

    /**
     * PUT /api/sys-server/dict/type/{id} —— 修改字典类型（编码不可改）
     */
    @PutMapping("/type/{id}")
    @PreAuthorize("hasAuthority('dict:api:update')")
    public Result<SysmDictTypeResponse> updateType(@PathVariable Long id,
                                                   @RequestBody SysmDictTypeUpdateRequest request) {
        return Result.ok(dictService.updateType(id, request));
    }

    /**
     * DELETE /api/sys-server/dict/type/{id} —— 删除字典类型（连同字典项）
     */
    @DeleteMapping("/type/{id}")
    @PreAuthorize("hasAuthority('dict:api:delete')")
    public Result<SysmDictTypeResponse> deleteType(@PathVariable Long id) {
        return Result.ok(dictService.deleteType(id));
    }

    /**
     * GET /api/sys-server/dict/items —— 某个字典下的全部字典项
     */
    @GetMapping("/items")
    @PreAuthorize("hasAuthority('dict:api:list')")
    public Result<List<SysmDictItemResponse>> listItems(@RequestParam String dictCode) {
        return Result.ok(dictService.listItems(dictCode));
    }

    /**
     * POST /api/sys-server/dict/item —— 新增字典项
     */
    @PostMapping("/item")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('dict:api:create')")
    public Result<SysmDictItemResponse> createItem(@RequestBody SysmDictItemCreateRequest request) {
        return Result.ok(dictService.createItem(request));
    }

    /**
     * PUT /api/sys-server/dict/item/{id} —— 修改字典项
     */
    @PutMapping("/item/{id}")
    @PreAuthorize("hasAuthority('dict:api:update')")
    public Result<SysmDictItemResponse> updateItem(@PathVariable Long id,
                                                   @RequestBody SysmDictItemUpdateRequest request) {
        return Result.ok(dictService.updateItem(id, request));
    }

    /**
     * DELETE /api/sys-server/dict/item/{id} —— 删除字典项
     */
    @DeleteMapping("/item/{id}")
    @PreAuthorize("hasAuthority('dict:api:delete')")
    public Result<SysmDictItemResponse> deleteItem(@PathVariable Long id) {
        return Result.ok(dictService.deleteItem(id));
    }

    /**
     * GET /api/sys-server/dict/options/{dictCode} —— 业务下拉选项（只返回启用项）
     */
    @GetMapping("/options/{dictCode}")
    public Result<List<SysmDictOptionResponse>> listOptions(@PathVariable String dictCode) {
        return Result.ok(dictService.listOptions(dictCode));
    }
}
