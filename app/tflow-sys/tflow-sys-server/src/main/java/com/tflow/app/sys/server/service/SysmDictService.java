package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmDictItemCreateRequest;
import com.tflow.app.sys.server.dto.SysmDictItemUpdateRequest;
import com.tflow.app.sys.server.dto.SysmDictTypeCreateRequest;
import com.tflow.app.sys.server.dto.SysmDictTypeUpdateRequest;
import com.tflow.app.sys.server.response.SysmDictItemResponse;
import com.tflow.app.sys.server.response.SysmDictOptionResponse;
import com.tflow.app.sys.server.response.SysmDictTypeResponse;
import com.tflow.function.common.struct.PageResponse;

import java.util.List;

/**
 * 数据字典服务 —— 系统内的枚举下拉统一由字典维护。
 *
 * <p>字典按租户隔离（每张表都有 {@code tenant_id}，由租户拦截器自动过滤），
 * 新建商户时会把平台租户的字典整份复制过去，所以新商户开箱就有「流程分类」等默认字典。
 */
public interface SysmDictService {

    /**
     * 分页查询字典类型
     */
    PageResponse<SysmDictTypeResponse> listTypes(String dictCode, String dictName, Integer status, int page, int size);

    SysmDictTypeResponse createType(SysmDictTypeCreateRequest request);

    SysmDictTypeResponse updateType(Long id, SysmDictTypeUpdateRequest request);

    /**
     * 删除字典类型 —— 连同它下面的字典项一起删
     */
    SysmDictTypeResponse deleteType(Long id);

    /**
     * 某个字典下的全部字典项（含停用的，维护页要看到）
     */
    List<SysmDictItemResponse> listItems(String dictCode);

    SysmDictItemResponse createItem(SysmDictItemCreateRequest request);

    SysmDictItemResponse updateItem(Long id, SysmDictItemUpdateRequest request);

    SysmDictItemResponse deleteItem(Long id);

    /**
     * 业务下拉用的选项 —— 只返回启用状态的字典项，按 sort 升序
     *
     * <p>字典本身停用 / 不存在时返回空集合，调用方按「没有可选值」处理即可。
     */
    List<SysmDictOptionResponse> listOptions(String dictCode);
}
