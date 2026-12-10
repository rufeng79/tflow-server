package com.tflow.app.sys.server.controller.internal;

import com.tflow.app.sys.api.dto.DeptOrgPath;
import com.tflow.app.sys.api.dto.DeptTreeItem;
import com.tflow.app.sys.api.feign.DeptFeignClient;
import com.tflow.app.sys.server.service.SysmDeptService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Primary;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 部门组织链内部接口 —— 供其它模块的 {@link DeptFeignClient} 调用。
 *
 * <p>BPM 的候选池要按<strong>岗位部门</strong>算组织前缀（顶级部门 / 公司或子公司），
 * 而 BPM 自己没有部门树，只能回 sys 查。
 */
@RestController
@RequestMapping("/internal/dept")
@RequiredArgsConstructor
public class SysDeptInternalController implements DeptFeignClient {

    private final SysmDeptService deptService;

    @Override
    public List<DeptOrgPath> listOrgPaths(List<Long> deptIds) {
        return deptService.getDeptOrgPaths(deptIds);
    }

    @Override
    public List<DeptTreeItem> listDeptTree() {
        return deptService.getDeptTreeItems();
    }
}
