package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmPostCreateRequest;
import com.tflow.app.sys.server.dto.SysmPostUpdateRequest;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPostResponse;
import com.tflow.function.common.struct.PageResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 新版「系统管理」岗位服务 —— docs/API.md §16.11。
 *
 * <p>岗位 = 部门 + 职务。职务是扁平字典（{@code position}），
 * 岗位是它在某个部门下的具体坑位（{@code post}）。
 */
public interface SysmPostService {

    /**
     * 分页查询岗位
     *
     * @param deptId 按部门过滤时含该部门的下级部门
     */
    PageResponse<SysmPostResponse> listPosts(String postName, String postCode, Long deptId,
                                             Long positionId, Integer status, int page, int size);

    /**
     * 查询全部岗位（扁平数组，不分页）—— 给下拉和「分配岗位」用
     */
    List<SysmPostResponse> listAllPosts(Long deptId, Long positionId);

    SysmPostResponse createPost(SysmPostCreateRequest request);

    SysmPostResponse updatePost(Long id, SysmPostUpdateRequest request);

    SysmPostResponse deletePost(Long id);

    /**
     * 按 id 取岗位，不存在返回 {@code null}
     */
    SysmPost getPostById(Long id);

    /**
     * 岗位 id → 岗位名称
     */
    Map<Long, String> getPostNameMap();

    /**
     * 导出全部岗位为 xlsx（列与导入模板一致，按 sort 升序）
     */
    byte[] exportPosts();

    /**
     * 岗位导入模板的字节内容
     */
    byte[] getPostImportTemplate();

    /**
     * 批量导入岗位
     *
     * <p>「角色编码」列可以填多个角色编码（逗号分隔）—— 填了就按文件整体覆盖该岗位的
     * 角色绑定，留空表示不修改现有绑定。
     *
     * @param overwriteExisting 为 {@code true} 时按岗位编码覆盖已存在的岗位，否则跳过
     */
    SysmImportResult importPosts(MultipartFile file, boolean overwriteExisting);
}
