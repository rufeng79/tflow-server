package com.tflow.app.sys.server.service;

import com.tflow.app.sys.api.dto.DeptOrgPath;
import com.tflow.app.sys.api.dto.DeptTreeItem;
import com.tflow.app.sys.server.dto.SysmDeptCreateRequest;
import com.tflow.app.sys.server.dto.SysmDeptUpdateRequest;
import com.tflow.app.sys.server.entity.SysmDept;
import com.tflow.app.sys.server.response.SysmDeptNode;
import com.tflow.app.sys.server.response.SysmDeptResponse;
import com.tflow.app.sys.server.response.SysmImportResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 新版「系统管理」部门服务 —— docs/API.md §16.1。
 */
public interface SysmDeptService {

    /**
     * 查询整棵部门树（含 children 嵌套），不分页
     */
    List<SysmDeptNode> getDeptTree();

    /**
     * 整棵部门树（扁平列表，按 sort / id 排序）—— 供其它模块在内存里拼树 / 展开子树
     *
     * <p>走 Redis 缓存：数据权限、候选池这类高频只读场景不再每次全表扫描。
     */
    List<DeptTreeItem> getDeptTreeItems();

    SysmDeptResponse createDept(SysmDeptCreateRequest request);

    SysmDeptResponse updateDept(Long id, SysmDeptUpdateRequest request);

    SysmDeptResponse deleteDept(Long id);

    /**
     * 按 id 取部门，不存在返回 {@code null}
     */
    SysmDept getDeptById(Long id);

    /**
     * 部门 id → 部门名称
     */
    Map<Long, String> getDeptNameMap();

    /**
     * 部门 id → 部门全路径，如「总公司 / 研发中心」
     */
    Map<Long, String> getDeptFullNameMap();

    /**
     * 某部门及其全部下级部门的 id（含自身），用于 {@code deptId} 过滤
     */
    Set<Long> getDeptAndDescendantIds(Long deptId);

    /**
     * 导出整棵部门树为 xlsx —— docs/API.md §16.1.5。
     *
     * <p>导出列与导入模板完全一致（{@code Sheet: Depts}，按树序排列，父在子前），
     * 所以导出的文件改完可以直接再导回来。
     *
     * @return xlsx 字节流
     */
    byte[] exportDepts();

    /**
     * 部门导入模板（只有 1 行表头、无示例数据）—— docs/API.md §16.1.6。
     *
     * @return xlsx 字节流
     */
    byte[] getDeptImportTemplate();

    /**
     * 批量导入部门 —— docs/API.md §16.1.7。
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库。行级错误（表头不符、必填项缺失、
     * 上级部门不存在、文件内部门编码重复等）不会导致整批回滚，而是累积到结果里的
     * {@code failed[]}。
     *
     * @param file              上传的 .xlsx 文件
     * @param overwriteExisting 部门编码已存在时是否覆盖更新；{@code false} = 跳过
     */
    SysmImportResult importDepts(MultipartFile file, boolean overwriteExisting);

    /**
     * 部门 id → 部门编码
     */
    Map<Long, String> getDeptCodeMap();

    /**
     * 顶级部门 id —— 从给定部门沿 {@code parentId} 向上回溯，
     * 取整条链上**最高一级**机构类型为「部门」（{@code deptType = dept}）的节点。
     *
     * <p>候选池「发起人所在 = 顶级部门」时两边都用它比对，从而按整棵子树圈人。
     *
     * @return 链上没有「部门」类型的节点（例如用户直接挂在公司 / 子公司上）时返回 {@code null}
     */
    Long getTopDeptId(Long deptId);

    /**
     * 批量取部门的组织链：顶级部门 + 第一个公司 / 子公司
     *
     * <p>候选池按<strong>岗位部门</strong>解析组织范围时用 —— 一个用户可能有多个岗位，
     * 岗位的部门不一定等于用户本人的部门，只能按编码里带的部门逐条查部门树。
     *
     * @param deptIds 部门 id 集合；为空时返回空列表
     * @return 只包含入参里存在（且属于当前商户）的部门
     */
    List<DeptOrgPath> getDeptOrgPaths(Collection<Long> deptIds);

    /**
     * 部门编码 → 部门 id
     */
    Map<String, Long> getDeptIdByCodeMap();
}
