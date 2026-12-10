package com.tflow.app.sys.api.feign;

import com.tflow.app.sys.api.dto.DeptOrgPath;
import com.tflow.app.sys.api.dto.DeptTreeItem;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;

/**
 * 部门组织链的 Feign 端点 —— 供 BPM 候选池按岗位部门解析组织范围。
 *
 * <p>目标服务：{@code sys-server} 暴露的 {@code SysDeptInternalController}
 * （{@code /internal/dept}）。
 *
 * <p><b>{@code X-User-Context} header：</b>由
 * {@code tflow-open-feign.FeignConfig.requestInterceptor} 从
 * {@code SecurityContextHolder} 自动填充 —— Feign 方法签名不接收此 header，
 * 调用方无需显式透传；sys-server 据此按当前商户过滤部门树。
 */
@FeignClient(
        name = "sys-server",
        path = "/internal/dept"
)
public interface DeptFeignClient {

    /**
     * 批量取部门的组织链（顶级部门 + 第一个公司 / 子公司）
     *
     * <p>不存在的部门不会出现在结果里。
     */
    @PostMapping("/org-paths")
    List<DeptOrgPath> listOrgPaths(@RequestBody List<Long> deptIds);

    /**
     * 整棵部门树（扁平列表，按 {@code sort} / {@code id} 排序）
     *
     * <p>数据权限把范围展开成「部门及其下级」时用：调用方在自己进程里按
     * {@code parentId} 拼出父子关系即可，不必每个部门各调一次。
     * sys-server 侧按租户缓存在 Redis 里，部门增删改后自动失效。
     */
    @GetMapping("/tree")
    List<DeptTreeItem> listDeptTree();
}
