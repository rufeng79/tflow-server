package com.tflow.function.security.resource.dataperm;

import com.tflow.app.sys.api.dto.DataScopeType;
import com.tflow.app.sys.api.dto.DeptTreeItem;
import com.tflow.app.sys.api.feign.DataPermFeignClient;
import com.tflow.app.sys.api.feign.DeptFeignClient;
import com.tflow.function.common.security.RoleScope;
import com.tflow.function.common.security.UserUtils;
import com.tflow.function.common.security.entity.AuthUser;
import com.tflow.function.common.support.TenantSupport;
import com.tflow.function.mybatisplus.bo.DataPermLevel;
import com.tflow.function.mybatisplus.bo.DataPermRule;
import com.tflow.function.mybatisplus.spi.DataPermProvider;
import com.tflow.function.security.resource.client.ResourceServerClients;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 数据权限解析器 —— 每个资源服务器都注册一个，{@code @DataPerm} 标注的查询走这里。
 *
 * <p><b>数据全部来自本地（JWT），只有「权限点 → 角色」需要问 sys-server：</b>
 * <ol>
 *   <li>角色和范围：{@code AuthUser.userRoleCodes}（额外角色）+ {@code postRoleCodes}（岗位角色），
 *       元素格式 {@code 角色id:范围:部门id,部门id}，见 {@link RoleScope}</li>
 *   <li>当前岗位：{@code AuthUser.currentPostId}（JWT 的 {@code current_post_id}），
 *       岗位部门就是 {@code deptId} / {@code topDeptId} / {@code companyId} / {@code subsidiaryId}</li>
 *   <li>权限点授给了哪些角色：{@link DataPermFeignClient} 问 sys-server，
 *       那边按租户 + client 缓存在 Redis hash 里</li>
 *   <li>部门子树：{@link DeptFeignClient#listDeptTree()}，同样在 sys-server 侧缓存</li>
 * </ol>
 *
 * <p><b>范围选择：</b>额外角色优先 —— 当前岗位上只要有一条额外角色配了范围，
 * 就只在额外角色里挑；否则退回岗位角色。同一批里取最宽的那一档
 * （{@code COMPANY > SUBSIDIARY > TOP_DEPT > DEPT > SELF}），
 * 最宽一档里再取角色上选填的部门（有任意一条没限定就表示不额外限定）。
 *
 * <p><b>什么时候不过滤：</b>没有登录用户（内部调用 / 定时任务）、平台租户、
 * 权限点没绑任何角色、用户在这个权限点上没有任何角色配置 —— 一律返回 {@code null}。
 * 也就是「没配就当没限制」，避免给存量接口加注解后直接把人挡死。
 */
@Slf4j
@Component
// 没有 MyBatis-Plus 的应用（auth-server 把它排除了）不注册 —— 那边也没有 @DataPerm 的查询
@ConditionalOnClass(name = "com.tflow.function.mybatisplus.spi.DataPermProvider")
public class RemoteDataPermProvider implements DataPermProvider {

    /**
     * 范围从宽到窄 —— 同一个权限点被多个角色配置时取最宽的那个
     */
    private static final List<DataScopeType> SCOPE_BY_BREADTH = List.of(
            DataScopeType.COMPANY,
            DataScopeType.SUBSIDIARY,
            DataScopeType.TOP_DEPT,
            DataScopeType.DEPT,
            DataScopeType.SELF);

    private final DataPermFeignClient dataPermFeignClient;
    private final DeptFeignClient deptFeignClient;

    /**
     * 本进程的应用名（= OAuth client_id）—— 权限按 client 隔离，查角色时必须带上
     */
    private final String clientCode;

    public RemoteDataPermProvider(ResourceServerClients clients,
                                  @Value("${spring.application.name:}") String clientCode) {
        this.dataPermFeignClient = clients.dataPerm();
        this.deptFeignClient = clients.dept();
        this.clientCode = clientCode;
    }

    @Override
    public DataPermRule resolve(String permCode) {
        if (permCode == null || permCode.isBlank()) {
            return null;
        }
        AuthUser user = UserUtils.currentUser();
        if (user == null || user.getUserId() == null || user.getTenantId() == null) {
            return null;
        }
        // 平台租户是运营方，不参与租户内的数据权限
        if (TenantSupport.PLATFORM_TENANT_ID.equals(user.getTenantId())) {
            return null;
        }
        // 当前岗位直接取 JWT —— 不再回库查 user_post
        if (user.getCurrentPostId() == null) {
            return null;
        }

        Set<Long> roleIds = roleIdsWithPermission(permCode);
        if (roleIds.isEmpty()) {
            return null;
        }

        // 额外角色优先级第一：只要配了范围就盖过岗位角色
        List<Candidate> extraRoles = candidates(user.getUserRoleCodes(), roleIds);
        List<Candidate> candidates = extraRoles.isEmpty()
                ? candidates(user.getPostRoleCodes(), roleIds)
                : extraRoles;
        if (candidates.isEmpty()) {
            return null;
        }

        DataScopeType scope = widestScope(candidates);
        List<Long> limitedDeptIds = limitedDeptIds(candidates, scope);
        return toRule(scope, user, limitedDeptIds);
    }

    /**
     * 权限点对应的角色 id —— 问 sys-server（那边带 Redis 缓存）
     *
     * <p>拿不到就当作「没配」放行：数据权限是收窄查询的附加能力，
     * 不该因为一次内部调用失败让整个列表报错。
     */
    private Set<Long> roleIdsWithPermission(String permCode) {
        if (clientCode == null || clientCode.isBlank()) {
            log.warn("数据权限跳过：spring.application.name 未配置，无法确定 client");
            return Set.of();
        }
        try {
            List<Long> roleIds = dataPermFeignClient.listRoleIds(clientCode, permCode);
            return roleIds == null ? Set.of() : new LinkedHashSet<>(roleIds);
        } catch (RuntimeException e) {
            log.warn("查询数据权限角色失败，按未配置处理: client={}, permCode={}", clientCode, permCode, e);
            return Set.of();
        }
    }

    /**
     * 从 JWT 的角色编码里筛出「带这个权限点的角色」，并解析出范围
     */
    private List<Candidate> candidates(Set<String> roleCodes, Set<Long> roleIdsWithPermission) {
        List<Candidate> candidates = new ArrayList<>();
        for (RoleScope roleScope : RoleScope.parseAll(roleCodes)) {
            if (!roleIdsWithPermission.contains(roleScope.roleId())) {
                continue;
            }
            DataScopeType scope = DataScopeType.parse(roleScope.scope());
            if (scope == null) {
                // 额外角色没配范围（data_scope 为空）—— 这条不提供范围，交给岗位角色决定
                continue;
            }
            candidates.add(new Candidate(scope, roleScope.deptIds()));
        }
        return candidates;
    }

    /**
     * 最宽的范围
     */
    private DataScopeType widestScope(List<Candidate> candidates) {
        DataScopeType best = null;
        for (Candidate candidate : candidates) {
            if (best == null || breadth(candidate.scope()) < breadth(best)) {
                best = candidate.scope();
            }
        }
        return best;
    }

    /**
     * 索引越小范围越宽
     */
    private int breadth(DataScopeType scope) {
        int index = SCOPE_BY_BREADTH.indexOf(scope);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    /**
     * 最宽那一档里所有角色选的部门；只要有一条没限定部门，就表示不额外限定
     */
    private List<Long> limitedDeptIds(List<Candidate> candidates, DataScopeType scope) {
        Set<Long> deptIds = new LinkedHashSet<>();
        for (Candidate candidate : candidates) {
            if (candidate.scope() != scope) {
                continue;
            }
            if (candidate.deptIds().isEmpty()) {
                return List.of();
            }
            deptIds.addAll(candidate.deptIds());
        }
        return List.copyOf(deptIds);
    }

    /**
     * 范围 → 过滤规则
     *
     * @param limitedDeptIds 角色上选填的部门，空表示不额外限定
     */
    private DataPermRule toRule(DataScopeType scope, AuthUser user, List<Long> limitedDeptIds) {
        if (scope == DataScopeType.SELF) {
            return DataPermRule.self(user.getUserId());
        }

        // 范围基准 id：公司 → 公司；子公司没有就用公司；顶级部门没有就用本部门
        Long anchorId;
        DataPermLevel level;
        switch (scope) {
            case COMPANY -> {
                anchorId = firstNonNull(user.getCompanyId(), user.getDeptId());
                level = DataPermLevel.COMPANY;
            }
            case SUBSIDIARY -> {
                anchorId = firstNonNull(user.getSubsidiaryId(), user.getCompanyId(), user.getDeptId());
                level = DataPermLevel.SUBSIDIARY;
            }
            case TOP_DEPT -> {
                anchorId = firstNonNull(user.getTopDeptId(), user.getDeptId());
                level = DataPermLevel.TOP_DEPT;
            }
            default -> {
                anchorId = user.getDeptId();
                level = DataPermLevel.DEPT;
            }
        }

        DeptTreeIndex tree = deptTree();
        if (tree == null) {
            // 部门树拿不到（sys-server 短暂不可用）—— 退化成「只看本部门」，宁可看少了也不越权
            List<Long> deptIds = user.getDeptId() == null ? List.of() : List.of(user.getDeptId());
            return DataPermRule.dept(DataPermLevel.DEPT, restrict(deptIds, limitedDeptIds, null));
        }
        List<Long> deptIds = tree.subtree(anchorId);
        return DataPermRule.dept(level, restrict(deptIds, limitedDeptIds, tree));
    }

    /**
     * 与角色上选填的部门取交集；每个选定部门也展开成子树，选上级就含下级
     */
    private List<Long> restrict(List<Long> deptIds, List<Long> limitedDeptIds, DeptTreeIndex tree) {
        if (limitedDeptIds == null || limitedDeptIds.isEmpty()) {
            return deptIds;
        }
        DeptTreeIndex index = tree == null ? deptTree() : tree;
        if (index == null) {
            // 没有部门树就没法判断交集，保守起见按「都不给」处理
            return List.of();
        }
        Set<Long> allowed = new LinkedHashSet<>();
        for (Long deptId : limitedDeptIds) {
            allowed.addAll(index.subtree(deptId));
        }
        List<Long> result = new ArrayList<>();
        for (Long deptId : deptIds) {
            if (allowed.contains(deptId)) {
                result.add(deptId);
            }
        }
        return result;
    }

    /**
     * 取一次部门树并建索引；失败返回 {@code null}
     */
    private DeptTreeIndex deptTree() {
        try {
            List<DeptTreeItem> items = deptFeignClient.listDeptTree();
            return items == null ? null : new DeptTreeIndex(items);
        } catch (RuntimeException e) {
            log.warn("查询部门树失败，数据权限退化为仅本部门", e);
            return null;
        }
    }

    private static Long firstNonNull(Long... values) {
        for (Long value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    /**
     * 一个候选：某条角色绑定上的范围
     *
     * @param scope   范围
     * @param deptIds 角色上选填的部门（空表示不额外限定）
     */
    private record Candidate(DataScopeType scope, List<Long> deptIds) {
    }

    /**
     * 部门树的父子索引 —— 只在一次解析里用，不缓存（缓存的是 sys-server 侧的整棵树）
     */
    private static final class DeptTreeIndex {

        private final Map<Long, List<Long>> childrenByParent = new HashMap<>();

        DeptTreeIndex(List<DeptTreeItem> items) {
            for (DeptTreeItem item : items) {
                if (item == null || item.getId() == null) {
                    continue;
                }
                Long parentId = item.getParentId() == null ? 0L : item.getParentId();
                childrenByParent.computeIfAbsent(parentId, key -> new ArrayList<>()).add(item.getId());
            }
        }

        /**
         * 某部门及其全部下级
         */
        List<Long> subtree(Long deptId) {
            if (deptId == null) {
                return List.of();
            }
            Set<Long> result = new LinkedHashSet<>();
            Deque<Long> stack = new ArrayDeque<>();
            stack.push(deptId);
            while (!stack.isEmpty()) {
                Long current = stack.pop();
                if (!result.add(current)) {
                    continue;
                }
                List<Long> children = childrenByParent.get(current);
                if (children != null) {
                    children.forEach(stack::push);
                }
            }
            return List.copyOf(result);
        }
    }
}
