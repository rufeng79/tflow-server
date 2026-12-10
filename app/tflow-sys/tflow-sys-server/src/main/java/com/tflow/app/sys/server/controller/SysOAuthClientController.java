package com.tflow.app.sys.server.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tflow.app.sys.server.dto.ClientCreateRequest;
import com.tflow.app.sys.server.dto.ClientUpdateRequest;
import com.tflow.app.sys.server.entity.SysOAuthClient;
import com.tflow.app.sys.server.response.ClientResponse;
import com.tflow.app.sys.server.service.SysOAuthClientService;
import com.tflow.function.common.struct.PageResponse;
import com.tflow.function.common.struct.Result;
import com.tflow.web.annotation.UserIdToUsername;
import com.tflow.web.utils.AssertUtils;
import jakarta.validation.Valid;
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
import java.util.Map;

@RestController
@RequestMapping("/api/sys-server")
@RequiredArgsConstructor
public class SysOAuthClientController {

    private final SysOAuthClientService clientService;

    @PostMapping("/client")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('client:api:create')")
    public Result<ClientResponse> createClient(@Valid @RequestBody ClientCreateRequest request) {
        SysOAuthClient client = clientService.createClient(request);
        return Result.ok(toClientResponse(client));
    }

    @GetMapping("/clients")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('client:api:list')")
    public Result<PageResponse<ClientResponse>> listClients(
            @RequestParam(required = false) String clientId,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        Page<SysOAuthClient> pageResult = clientService.listClients(clientId, status, page, size);
        // 一次把本页涉及的商户名查回来，避免每条记录查一遍
        Map<Long, String> tenantNames = clientService.loadTenantNames(
                pageResult.getRecords().stream().map(SysOAuthClient::getTenantId).toList());
        PageResponse<ClientResponse> response = new PageResponse<>(
                pageResult.getRecords().stream().map(client -> toClientResponse(client, tenantNames)).toList(),
                (int) pageResult.getCurrent(),
                (int) pageResult.getSize(),
                pageResult.getTotal()
        );
        return Result.ok(response);
    }

    /**
     * <p>返回本商户的 client + 平台公共 client（带 {@code tenantId}），
     */
    @GetMapping("/clients/all")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('client:api:list')")
    public Result<List<ClientResponse>> listAllClients() {
        List<SysOAuthClient> clients = clientService.listAllClients();
        Map<Long, String> tenantNames = clientService.loadTenantNames(
                clients.stream().map(SysOAuthClient::getTenantId).toList());
        return Result.ok(clients.stream().map(client -> toClientResponse(client, tenantNames)).toList());
    }


    @GetMapping("/clients/self")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('client:api:list')")
    public Result<List<ClientResponse>> listSelfClients() {
        List<SysOAuthClient> clients = clientService.listSelfClients();
        Map<Long, String> tenantNames = clientService.loadTenantNames(
                clients.stream().map(SysOAuthClient::getTenantId).toList());
        return Result.ok(clients.stream().map(client -> toClientResponse(client, tenantNames)).toList());
    }

    @GetMapping("/client/{id}")
    @UserIdToUsername
    @PreAuthorize("hasAuthority('client:api:detail')")
    public Result<ClientResponse> getClient(@PathVariable Long id) {
        SysOAuthClient client = clientService.getClientById(id);
        AssertUtils.assertTrue(client != null, "validation.client.notfound");
        return Result.ok(toClientResponse(client));
    }

    @PutMapping("/client/{id}")
    @PreAuthorize("hasAuthority('client:api:update')")
    public Result<ClientResponse> updateClient(@PathVariable Long id, @Valid @RequestBody ClientUpdateRequest request) {
        SysOAuthClient client = clientService.updateClient(id, request);
        return Result.ok(toClientResponse(client));
    }

    @DeleteMapping("/client/{id}")
    @PreAuthorize("hasAuthority('client:api:delete')")
    public Result<ClientResponse> deleteClient(@PathVariable Long id) {
        SysOAuthClient client = clientService.deleteClient(id);
        AssertUtils.assertTrue(client != null, "validation.client.notfound");
        return Result.ok(toClientResponse(client));
    }

    /**
     * 批量写法：列表已经预先查好了 {@code tenantId → tenantName}，直接取用
     */
    private ClientResponse toClientResponse(SysOAuthClient client, Map<Long, String> tenantNames) {
        ClientResponse resp = new ClientResponse();
        resp.setId(client.getId());
        resp.setTenantId(client.getTenantId());
        // Map.of() 的 get(null) 会抛 NPE，null 单独挡一下
        resp.setTenantName(client.getTenantId() == null ? null : tenantNames.get(client.getTenantId()));
        resp.setClientId(client.getClientId());
        resp.setScope(client.getScope());
        resp.setAuthorizedGrantTypes(client.getAuthorizedGrantTypes());
        resp.setRedirectUri(client.getRedirectUri());
        resp.setAccessTokenValidity(client.getAccessTokenValidity());
        resp.setRefreshTokenValidity(client.getRefreshTokenValidity());
        resp.setAdditionalInformation(client.getAdditionalInformation());
        resp.setStatus(client.getStatus());
        resp.setIsPlatformOnly(client.getIsPlatformOnly());
        resp.setCreateBy(client.getCreateBy());
        resp.setUpdateBy(client.getUpdateBy());
        resp.setCreateTime(client.getCreateTime());
        resp.setUpdateTime(client.getUpdateTime());
        return resp;
    }

    /**
     * 单条写法：新建 / 详情 / 更新 / 删除都只返回一条，这里自己查一次商户名
     */
    private ClientResponse toClientResponse(SysOAuthClient client) {
        Map<Long, String> tenantNames = client.getTenantId() == null
                ? Map.of()
                : clientService.loadTenantNames(List.of(client.getTenantId()));
        return toClientResponse(client, tenantNames);
    }
}
