package com.tflow.app.sys.server.service;

import com.tflow.app.sys.server.dto.SysmPermissionCreateRequest;
import com.tflow.app.sys.server.dto.SysmPermissionDeleteRequest;
import com.tflow.app.sys.server.dto.SysmPermissionUpdateRequest;
import com.tflow.app.sys.server.response.SysmImportResult;
import com.tflow.app.sys.server.response.SysmPermissionDeleteResult;
import com.tflow.app.sys.api.dto.PermissionNode;
import com.tflow.app.sys.api.dto.PermissionInfo;
import com.tflow.function.common.struct.PageResponse;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 新版「系统管理」权限服务 —— docs/API.md §16.5。
 *
 * <p><b>client 维度：</b>权限按 client 严格隔离，同一个 {@code permCode} 在不同
 * client 下是不同的行、不同的 id（唯一键 {@code (client_id, perm_code)}）。
 * 所有按权限码查 id 的方法都必须带 {@code clientId}，否则会跨 client 串号。
 */
public interface SysmPermissionService {

    /**
     * @param clientId 只看某个 client 的权限；{@code null} = 全部
     */
    PageResponse<PermissionInfo> listPermissions(String permName, String permCode, String permType,
                                                          Long clientId, int page, int size);

    /**
     * 查询权限（扁平数组，不分页，按 sort 再 id 升序）
     *
     * @param clientId 只看某个 client 的权限；{@code null} = 全部
     */
    List<PermissionInfo> listAllPermissions(Long clientId);

    PermissionInfo getPermission(Long id);

    PermissionInfo createPermission(SysmPermissionCreateRequest request);

    PermissionInfo updatePermission(Long id, SysmPermissionUpdateRequest request);

    /**
     * 删除权限（单个 / 批量）—— docs/API.md §16.5.6。
     *
     * <p>整个请求<b>全有或全无</b>：只要有一个 id 不存在、或有权限不满足条件，
     * 就一条都不删。
     *
     * <ul>
     *   <li>存在下级权限且下级不在待删集合里 → 拒绝（{@code PERM-409}）；</li>
     *   <li>待删权限被角色引用且未开 {@code unbindRoles} → 拒绝（{@code PERM-409}）。</li>
     * </ul>
     *
     * @param request 待删 id 列表 + {@code cascade} / {@code unbindRoles} 开关
     * @return 本次删除的结果汇总（请求数、实际删除数、删除的 id 列表）
     */
    SysmPermissionDeleteResult deletePermissions(SysmPermissionDeleteRequest request);

    /**
     * 某个用户的菜单树 —— docs/API.md §16.5.7。
     *
     * <p>只返回 {@code permType = menu} 且该用户有权看到的菜单；
     * 授权上溯（授予子菜单时自动带上父菜单）。
     *
     * <p><b>SUPER_ADMIN 例外：</b>{@link com.tflow.function.common.support.TenantSupport#isSuperAdmin}
     * 为真的用户不看 {@code role_perm} 授权，直接返回该 client 下的<b>全部</b>菜单。
     *
     * <p>用户 id 由调用方显式传入，不在这里读 {@code SecurityContext} ——
     * 这个方法的调用方是内部端点（Feign 调用），用户来自 {@code X-User-Context}
     * 而不是当前线程的安全上下文。
     *
     * @param userId   要取菜单的用户 id
     * @param clientId 菜单所属的 client —— 菜单按 client 各存一份，
     *                 {@code null} 表示不限定作用域
     */
    List<PermissionNode> getMenuTree(Long userId, Long clientId);

    /**
     * 某个用户的有效角色 id 集合 —— 新版权限模型的「授权链路」入口。
     *
     * <p>读的是用户权限快照（{@code sys_user_permission_snapshot}），
     * 由 {@code SysUserPermissionSnapshotService} 在授权变更点同步维护；
     * 链路本身是 {@code user_post}（在职）→ {@code post_role}，
     * 加上 {@code user_extra_role} 直授的额外角色（未过期的才算）。
     *
     * @param userId 新版 {@code user.id}（= 登录用户 id）
     */
    Set<Long> getUserRoleIds(Long userId);

    /**
     * 某个用户的有效权限 id 集合 —— 直接读用户权限快照里的 {@code perm} 行。
     *
     * <p>返回的是全部 client 作用域下的权限 id；鉴权时与
     * {@link #getPermIdByCodes(Long, List)} 的结果取交集即可落到具体 client。
     *
     * @param userId 新版 {@code user.id}（= 登录用户 id）
     */
    Set<Long> getUserPermIds(Long userId);

    /**
     * 给定角色 id 集合，返回它们经 {@code role_perm} 展开出的权限 id 集合。
     *
     * <p><b>鉴权热路径不再用它</b>：接口鉴权与菜单都直接读用户权限快照
     * （{@code SysUserPermissionSnapshotService#getPermIds}），一次索引查询就够。
     * 这个方法保留给「按角色预览权限」这类管理侧场景。
     *
     * @param roleIds 角色 id 集合，为空时返回空集合
     */
    Set<Long> getPermIdsByRoleIds(Set<Long> roleIds);

    /**
     * 权限码 → 权限 id（新表 {@code permission.perm_code}，在指定 client 作用域内唯一）。
     *
     * <p>查不到的码不在返回的 map 里；同一个码在不同 client 下对应不同 id。
     *
     * @param clientId 权限所属的 client（{@code sys_oauth_client.id}）
     */
    Map<String, Long> getPermIdByCodes(Long clientId, List<String> permCodes);

    /**
     * 角色码 → 角色 id（新表 {@code role.role_code}，全局唯一）。
     *
     * <p>角色没有 client 维度 —— 角色是全局的，只是通过 {@code role_perm}
     * 绑到各 client 的权限上。
     *
     * <p>查不到的码不在返回的 map 里。
     */
    Map<String, Long> getRoleIdByCodes(List<String> roleCodes);

    /**
     * 导出菜单 / 按钮 / 接口权限为 xlsx —— docs/API.md §16.5.8。
     *
     * <p>导出列与导入模板完全一致（{@code Sheet: Permissions}），
     * 按树序排列（父在前），所以导出的文件改完可以直接再导回来。
     *
     * @param clientId 只导出该 client 下的权限（{@code sys_oauth_client.id}）；
     *                 {@code null} = 全部
     * @return xlsx 字节流
     */
    byte[] exportPermissions(Long clientId);

    /**
     * 菜单导入模板（只有 1 行表头、无示例数据）—— docs/API.md §16.5.9。
     *
     * @return xlsx 字节流
     */
    byte[] getPermissionImportTemplate();

    /**
     * 批量导入菜单 —— docs/API.md §16.5.10。
     *
     * <p>整份 .xlsx 交给后端解析、校验、入库。行级错误（表头不符、必填项缺失、
     * 客户端不存在、上级权限不存在或不是菜单、文件内权限标识重复等）不会导致整批回滚，
     * 而是累积到结果里的 {@code failed[]}。
     *
     * <p>权限标识在同一个 client 下唯一 —— 上级权限可以是本批里新导入的菜单，
     * 行序不限；但上级必须与本行属于同一个 client，且必须是菜单类型。
     *
     * @param file              上传的 .xlsx 文件
     * @param overwriteExisting 权限标识已存在时是否覆盖更新；{@code false} = 跳过
     */
    SysmImportResult importPermissions(MultipartFile file, boolean overwriteExisting);
}
