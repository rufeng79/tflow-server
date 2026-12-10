package com.tflow.app.sys.server.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import com.tflow.app.sys.server.dto.ClientCreateRequest;
import com.tflow.app.sys.server.dto.ClientUpdateRequest;
import com.tflow.app.sys.server.entity.SysOAuthClient;

import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface SysOAuthClientService extends IService<SysOAuthClient> {

    SysOAuthClient createClient(ClientCreateRequest request);

    /**
     * 「客户端管理」列表。
     *
     * <p><b>平台视角</b>（{@code tenant_id = 1}）能看所有商户的 client：
     * {@code tenantId} 传了只看那家，传 null 就是全部 —— 这个页面本来就是
     * 平台运维在用的，要能一眼看全、也要能按商户筛。
     *
     * <p><b>普通商户</b>只能看自己的：{@code tenantId} 传什么都强制改写成
     * 当前商户，不给越权探知的入口。
     *
     */
    Page<SysOAuthClient> listClients(String clientId, Integer status, long page, long size);

    /**
     * 批量取商户名称（{@code id → tenantName}），给列表补展示名用。
     *
     * <p>列表里只有 {@code tenant_id}，前端要显示名称得再查一次，
     * 放在这里批量取，避免每条记录查一遍。
     *
     * @param tenantIds 商户 id 集合，空集合返回空 map
     */
    Map<Long, String> loadTenantNames(Collection<Long> tenantIds);

    /**
     * 查询全部客户端（扁平数组、不分页）—— docs/API.md §9.2。
     *
     * <p>给下拉选择用：「菜单管理」的所属客户端下拉、「角色授权」的客户端下拉都走它，
     * 不要拿分页接口凑。按 {@code client_id} 升序，选项顺序稳定。
     *
     * <p><b>范围 = 本商户的 client + 平台公共 client</b>（{@code is_platform_only = 0}），
     * 由租户拦截器统一收窄。这里刻意不按 {@code tenant_id} 再过滤一次：
     * 「角色授权」允许商户给自己分配 sys-server / bpm-server 那部分权限，
     * 只配自己 client 的「菜单管理」由前端按返回的 {@code tenantId} 过滤。
     */
    List<SysOAuthClient> listAllClients();

    List<SysOAuthClient> listSelfClients();

    SysOAuthClient getClientById(Long id);

    SysOAuthClient getClientByClientId(String clientId);

    /**
     * 按 OAuth client_id 字符串（= 各服务的 {@code spring.application.name}）
     * 查该 client 的主键 id —— {@code sys_oauth_client.id}。
     *
     * <p><b>用途：</b>新表 {@code permission} 按 client 严格隔离
     * （唯一键 {@code (client_id, perm_code)}），而调用方（各资源服务器）
     * 手里只有应用名。鉴权链路靠本方法把应用名翻译成主键，
     * 再按主键把权限查询限定到本 client 的作用域。
     *
     * <p><b>为什么缓存：</b>鉴权是高频读路径，每次都查库会多打一次 IO。
     * client_id 创建后不可改（{@link #updateClient} 不接受 clientId），
     * 所以「client_id → 主键」是稳定映射，可以放心缓存；
     * 新建 / 删除 client 时由实现类同步维护缓存。
     *
     * @param clientId OAuth client_id 字符串，如 {@code "sys-server"}
     * @return 查不到时返回 {@code null}
     */
    Long getClientIdByClientId(String clientId);

    SysOAuthClient updateClient(Long id, ClientUpdateRequest request);

    SysOAuthClient deleteClient(Long id);
}
