package com.tflow.app.sys.server.controller.external;

import com.tflow.app.sys.api.dto.DeptOrgPath;
import com.tflow.app.sys.api.dto.DeptTreeItem;
import com.tflow.app.sys.api.feign.external.ExternalDeptFeignClient;
import com.tflow.app.sys.server.service.SysmDeptService;
import com.tflow.app.sys.server.support.SysmDataPermCache;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 数据权限内部接口 —— 供各资源服务器的 {@code DataPermProvider} 调用。
 *
 * <p><b>只回答一个问题：</b>「这个 client 下的这个权限 code 授给了哪些角色」。
 * 用户当前岗位、额外角色、范围都在 JWT 里，调用方自己就有，不用回 sys 查 ——
 * 这也是数据权限能做成「一次查配置、剩下的本地算」的原因。
 *
 * <p>数据来自 {@link SysmDataPermCache}：Redis hash
 * （{@code sys-server:data-perm:{tenantId}:{clientCode}}），
 * 未命中时用 Redisson 分布式锁挡住并发回源。
 */
@RestController
@RequestMapping("/external/sys-server/dept")
@RequiredArgsConstructor
public class SysDeptExternalController implements ExternalDeptFeignClient {


    private final SysmDeptService deptService;

    @Override
    public List<DeptOrgPath> listOrgPaths(List<Long> deptIds) {
        return null;
    }

    @Override
    public List<DeptTreeItem> listDeptTree() {
        return deptService.getDeptTreeItems();
    }
}
