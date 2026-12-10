package com.tflow.app.sys.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.tflow.app.sys.server.entity.SysmDept;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.mapper.SysmDeptMapper;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 岗位表冗余字段的维护者。
 *
 * <p>{@code post} 表冗余了三列，让候选池圈人时不用每次沿部门树上溯：
 * <ul>
 *   <li>{@code company_id} —— 所属部门上溯到的公司（最近的 {@code company} 祖先）</li>
 *   <li>{@code subsidiary_id} —— 所属部门上溯到的子公司（最近的 {@code subsidiary} 祖先）</li>
 *   <li>{@code top_dept_id} —— 所属部门上溯到的顶级部门（整条链上最高一级 {@code dept} 节点）</li>
 * </ul>
 *
 * <p>数据和 {@link UserRedundantRefresher} 是同一套口径（都从部门树算），差别是
 * 用户表只冗余公司 / 子公司，岗位还要 top_dept —— 流程节点选「发起人所在 = 顶级部门」
 * 时要按它查岗位，而顶级部门是「最高一级」而不是「最近一个」，方向上和公司 / 子公司相反。
 *
 * <p>所以任何能让部门树变化的地方都要回头重算：岗位增删改（部门变了）、
 * 部门改上级或改机构类型（子树里所有岗位都可能跟着变）。
 */
@Component
@RequiredArgsConstructor
public class PostRedundantRefresher {

    /**
     * 机构类型：company 公司
     */
    private static final String DEPT_TYPE_COMPANY = "company";

    /**
     * 机构类型：subsidiary 子公司
     */
    private static final String DEPT_TYPE_SUBSIDIARY = "subsidiary";

    /**
     * 机构类型：dept 部门
     */
    private static final String DEPT_TYPE_DEPT = "dept";

    /**
     * 顶级机构的 parentId
     */
    private static final Long ROOT_PARENT_ID = 0L;

    private final SysmPostMapper postMapper;
    private final SysmDeptMapper deptMapper;

    /**
     * 把三个冗余列算好填到实体上（<b>不落库</b>）—— 新增 / 修改岗位时随主记录一起写。
     */
    public void fill(SysmPost post) {
        if (post == null) {
            return;
        }
        fill(post, loadDeptMap());
    }

    /**
     * 重算单个岗位并落库
     */
    public void refreshPost(Long postId) {
        if (postId == null) {
            return;
        }
        refreshPosts(List.of(postId));
    }

    /**
     * 重算一批岗位并落库
     *
     * <p>批量入口：部门树一次查完，避免逐个岗位 N+1。
     */
    public void refreshPosts(Collection<Long> postIds) {
        if (postIds == null || postIds.isEmpty()) {
            return;
        }
        List<SysmPost> posts = postMapper.selectList(new LambdaQueryWrapper<SysmPost>()
                .in(SysmPost::getId, postIds));
        if (posts.isEmpty()) {
            return;
        }
        Map<Long, SysmDept> deptMap = loadDeptMap();
        for (SysmPost post : posts) {
            fill(post, deptMap);
            // 显式 set：部门挪到「链上没有部门节点」的位置时，top_dept_id 要从有值变成 null，
            // updateById 默认跳过 null 字段，脏值会留在库里
            postMapper.update(null, new LambdaUpdateWrapper<SysmPost>()
                    .eq(SysmPost::getId, post.getId())
                    .set(SysmPost::getCompanyId, post.getCompanyId())
                    .set(SysmPost::getSubsidiaryId, post.getSubsidiaryId())
                    .set(SysmPost::getTopDeptId, post.getTopDeptId()));
        }
    }

    /**
     * 重算某棵部门子树下所有岗位的冗余列。
     *
     * <p>部门改了上级或机构类型时用它 —— 子树里每个岗位的公司 / 子公司 / 顶级部门都可能跟着变。
     */
    public void refreshPostsUnderDept(Long deptId) {
        if (deptId == null) {
            return;
        }
        Map<Long, SysmDept> deptMap = loadDeptMap();
        Set<Long> deptIds = descendantIds(deptMap, deptId);
        if (deptIds.isEmpty()) {
            return;
        }
        List<Long> postIds = postMapper.selectList(new LambdaQueryWrapper<SysmPost>()
                        .in(SysmPost::getDeptId, deptIds))
                .stream()
                .map(SysmPost::getId)
                .toList();
        refreshPosts(postIds);
    }

    /**
     * 全量重算 —— 存量数据修数据时用
     */
    public void refreshAll() {
        refreshPosts(postMapper.selectList(null).stream().map(SysmPost::getId).toList());
    }

    private void fill(SysmPost post, Map<Long, SysmDept> deptMap) {
        OrgIds orgIds = resolveOrgIds(post.getDeptId(), deptMap);
        post.setCompanyId(orgIds.companyId());
        post.setSubsidiaryId(orgIds.subsidiaryId());
        post.setTopDeptId(orgIds.topDeptId());
    }

    /**
     * 从岗位所属部门逐级上溯，找公司、子公司、顶级部门。
     *
     * <p>公司 / 子公司取<b>最近</b>的那一个（从自己这一层开始找，因为部门自己就可能是
     * 公司或子公司）；顶级部门反过来取<b>最高一级</b>，所以一路向上覆盖到链顶。
     */
    private OrgIds resolveOrgIds(Long deptId, Map<Long, SysmDept> deptMap) {
        Long companyId = null;
        Long subsidiaryId = null;
        Long topDeptId = null;
        Set<Long> visited = new HashSet<>();
        Long currentId = deptId;
        while (currentId != null && !ROOT_PARENT_ID.equals(currentId) && visited.add(currentId)) {
            SysmDept dept = deptMap.get(currentId);
            if (dept == null) {
                break;
            }
            String deptType = dept.getDeptType();
            if (DEPT_TYPE_COMPANY.equalsIgnoreCase(deptType)) {
                if (companyId == null) {
                    companyId = dept.getId();
                }
            } else if (DEPT_TYPE_SUBSIDIARY.equalsIgnoreCase(deptType)) {
                if (subsidiaryId == null) {
                    subsidiaryId = dept.getId();
                }
            } else if (DEPT_TYPE_DEPT.equalsIgnoreCase(deptType)) {
                topDeptId = dept.getId();
            }
            currentId = dept.getParentId();
        }
        return new OrgIds(companyId, subsidiaryId, topDeptId);
    }

    /**
     * 部门 id → 部门
     */
    private Map<Long, SysmDept> loadDeptMap() {
        Map<Long, SysmDept> deptMap = new LinkedHashMap<>();
        for (SysmDept dept : deptMapper.selectList(null)) {
            deptMap.put(dept.getId(), dept);
        }
        return deptMap;
    }

    /**
     * 某部门及其全部下级部门的 id（含自身）
     */
    private Set<Long> descendantIds(Map<Long, SysmDept> deptMap, Long deptId) {
        Set<Long> result = new LinkedHashSet<>();
        Map<Long, List<Long>> childrenMap = new HashMap<>();
        for (SysmDept dept : deptMap.values()) {
            Long parentId = dept.getParentId() == null ? ROOT_PARENT_ID : dept.getParentId();
            childrenMap.computeIfAbsent(parentId, k -> new ArrayList<>()).add(dept.getId());
        }
        Deque<Long> stack = new ArrayDeque<>();
        stack.push(deptId);
        while (!stack.isEmpty()) {
            Long current = stack.pop();
            if (!result.add(current)) {
                continue;
            }
            List<Long> children = childrenMap.get(current);
            if (children != null) {
                children.forEach(stack::push);
            }
        }
        return result;
    }

    /**
     * 公司 / 子公司 / 顶级部门 id
     */
    private record OrgIds(Long companyId, Long subsidiaryId, Long topDeptId) {
    }
}
