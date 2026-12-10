package com.tflow.app.sys.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.tflow.app.sys.server.entity.SysmDept;
import com.tflow.app.sys.server.entity.SysmPost;
import com.tflow.app.sys.server.entity.SysmUser;
import com.tflow.app.sys.server.entity.SysmUserExtraRole;
import com.tflow.app.sys.server.entity.SysmUserPost;
import com.tflow.app.sys.server.mapper.SysmDeptMapper;
import com.tflow.app.sys.server.mapper.SysmPostMapper;
import com.tflow.app.sys.server.mapper.SysmUserExtraRoleMapper;
import com.tflow.app.sys.server.mapper.SysmUserMapper;
import com.tflow.app.sys.server.mapper.SysmUserPostMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 用户表冗余字段的维护者。
 *
 * <p>{@code user} 表冗余了四列，避免每次都去 join：
 * <ul>
 *   <li>{@code post_ids} —— 在职（status = 1）的岗位 id list</li>
 *   <li>{@code extra_role_ids} —— 额外角色 id list</li>
 *   <li>{@code company_id} —— 当前岗位所属部门上溯到的公司 id</li>
 *   <li>{@code subsidiary_id} —— 当前岗位所属部门上溯到的子公司 id</li>
 * </ul>
 *
 * <p><b>用户所属部门不再落在 {@code user} 表上</b>，而是取「当前登录岗位」
 * （{@code user_post.is_current = 1} 且在职）的 {@code post.dept_id}。
 *
 * <p>这里有两套标记，职责不同，不要混用：
 * <ul>
 *   <li>{@code is_default} —— 管理员在「分配岗位」里设置的默认岗位，只由后台维护</li>
 *   <li>{@code is_current} —— 用户当前登录使用的岗位，切换岗位只改它</li>
 * </ul>
 * 两者都要求「有且只有一个」，且都只在职岗位上。当前岗位失效时退回默认岗位。
 *
 * <p>冗余列的数据都来自别处（两张绑定表 + 部门树），所以任何改动这些数据的地方
 * 都要回头重算一遍 —— 切换岗位、岗位分配增删改、额外角色绑定增删改、
 * 部门改上级或改机构类型。
 */
@Component
@RequiredArgsConstructor
public class UserRedundantRefresher {

    /**
     * 机构类型：company 公司
     */
    private static final String DEPT_TYPE_COMPANY = "company";

    /**
     * 机构类型：subsidiary 子公司
     */
    private static final String DEPT_TYPE_SUBSIDIARY = "subsidiary";

    /**
     * 顶级部门的 parentId
     */
    private static final Long ROOT_PARENT_ID = 0L;

    private final SysmUserMapper userMapper;
    private final SysmDeptMapper deptMapper;
    private final SysmUserPostMapper userPostMapper;
    private final SysmUserExtraRoleMapper userExtraRoleMapper;
    private final SysmPostMapper postMapper;

    /**
     * 重算单个用户的冗余列
     */
    public void refreshUser(Long userId) {
        if (userId == null) {
            return;
        }
        refreshUsers(List.of(userId));
    }

    /**
     * 重算一批用户的冗余列
     *
     * <p>批量入口：绑定表一次查完，避免逐个用户 N+1 查询。
     */
    public void refreshUsers(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        List<SysmUser> users = userMapper.selectBatchIds(userIds);
        if (users.isEmpty()) {
            return;
        }
        Map<Long, SysmDept> deptMap = loadDeptMap();
        Map<Long, List<Long>> postIds = activePostIdsByUser(userIds);
        Map<Long, Long> currentDeptIds = currentDeptIdByUser(userIds);
        Map<Long, List<Long>> roleIds = extraRoleIdsByUser(userIds);
        for (SysmUser user : users) {
            apply(user, deptMap, postIds, currentDeptIds, roleIds);
        }
    }

    /**
     * 重算某棵部门子树下所有用户的冗余列。
     *
     * <p>部门改了上级或机构类型时用它 —— 子树里每个人的公司 / 子公司都可能跟着变。
     *
     * <p>「子树下的用户」按<b>岗位所属部门</b>算：只在该部门有岗位的人才会受影响，
     * 这在语义上比原来的 {@code user.dept_id} 更准确（兼任多个部门的人都在范围内）。
     */
    public void refreshUsersUnderDept(Long deptId) {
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
        if (postIds.isEmpty()) {
            return;
        }
        List<Long> userIds = userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                        .in(SysmUserPost::getPostId, postIds)
                        .eq(SysmUserPost::getStatus, 1))
                .stream()
                .map(SysmUserPost::getUserId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (userIds.isEmpty()) {
            return;
        }
        refreshUsers(userIds);
    }

    /**
     * 把算出来的值写回用户行
     */
    private void apply(SysmUser user, Map<Long, SysmDept> deptMap,
                       Map<Long, List<Long>> postIds, Map<Long, Long> currentDeptIds,
                       Map<Long, List<Long>> roleIds) {
        user.setPostIds(postIds.getOrDefault(user.getId(), List.of()));
        user.setExtraRoleIds(roleIds.getOrDefault(user.getId(), List.of()));
        OrgIds orgIds = resolveOrgIds(currentDeptIds.get(user.getId()), deptMap);
        user.setCompanyId(orgIds.companyId());
        user.setSubsidiaryId(orgIds.subsidiaryId());
        userMapper.updateById(user);
    }

    /**
     * 批量解析「用户 → 默认岗位（{@code is_default = 1}）的部门」。
     *
     * <p><b>只给用户管理列表的「所属部门」列用</b>：列表展示的是后台给这个人设的归属部门，
     * 与他自己切换的登录岗位无关。token 签发、候选人圈选、数据权限请用
     * {@link #currentDeptIdByUser}，口径是当前登录岗位。
     *
     * <p>没有默认岗位时退回当前登录岗位，再退回全部在岗岗位里最早的一条（脏数据兜底）。
     */
    public Map<Long, Long> defaultDeptIdByUser(List<Long> userIds) {
        return resolveDeptIdByUser(userIds, true);
    }

    /**
     * 批量解析「用户 → 当前登录岗位（{@code is_current = 1}）的部门」。
     *
     * <p>组织归属 / 数据权限 / token 里 {@code dept_id} 的口径：用户切到哪个岗位，
     * 就按哪个岗位的部门算。没有当前岗位时退回默认岗位 —— 迁移前的存量数据只有
     * {@code is_default}，不回退的话这些人重算公司 / 子公司时会被清空。
     * 两个都没有的用户不会出现在结果里，属于「无组织归属」。
     */
    public Map<Long, Long> currentDeptIdByUser(List<Long> userIds) {
        return resolveDeptIdByUser(userIds, false);
    }

    /**
     * @param preferDefault {@code true} 默认岗位优先，{@code false} 当前登录岗位优先；
     *                      首选标记取不到部门时按另一个标记兜底
     */
    private Map<Long, Long> resolveDeptIdByUser(List<Long> userIds, boolean preferDefault) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<SysmUserPost> candidates = userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .in(SysmUserPost::getUserId, userIds)
                .eq(SysmUserPost::getStatus, 1)
                .and(wrapper -> wrapper
                        .eq(SysmUserPost::getIsDefault, 1)
                        .or()
                        .eq(SysmUserPost::getIsCurrent, 1)));
        if (candidates.isEmpty()) {
            return Map.of();
        }
        List<Long> postIds = candidates.stream()
                .map(SysmUserPost::getPostId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (postIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> deptIdByPost = new HashMap<>();
        for (SysmPost post : postMapper.selectBatchIds(postIds)) {
            if (post.getDeptId() != null) {
                deptIdByPost.put(post.getId(), post.getDeptId());
            }
        }
        Map<Long, Long> result = new LinkedHashMap<>();
        collectDeptId(candidates, preferDefault ? SysmUserPost::getIsDefault : SysmUserPost::getIsCurrent,
                deptIdByPost, result);
        collectDeptId(candidates, preferDefault ? SysmUserPost::getIsCurrent : SysmUserPost::getIsDefault,
                deptIdByPost, result);
        return result;
    }

    private void collectDeptId(List<SysmUserPost> relations, SFunction<SysmUserPost, Integer> flagColumn,
                               Map<Long, Long> deptIdByPost, Map<Long, Long> result) {
        for (SysmUserPost relation : relations) {
            if (!Integer.valueOf(1).equals(flagColumn.apply(relation))
                    || result.containsKey(relation.getUserId())) {
                continue;
            }
            Long deptId = deptIdByPost.get(relation.getPostId());
            if (deptId != null) {
                result.put(relation.getUserId(), deptId);
            }
        }
    }

    /**
     * 单个用户的默认岗位部门 —— 只用于用户管理列表展示
     */
    public Long defaultDeptId(Long userId) {
        if (userId == null) {
            return null;
        }
        return defaultDeptIdByUser(List.of(userId)).get(userId);
    }

    /**
     * 单个用户的当前登录岗位部门，无在岗岗位时返回 {@code null}
     */
    public Long currentDeptId(Long userId) {
        if (userId == null) {
            return null;
        }
        return currentDeptIdByUser(List.of(userId)).get(userId);
    }

    /**
     * 保证用户在岗岗位里「有且只有一个默认岗位」和「有且只有一个当前岗位」。
     *
     * <p>默认岗位：一个都没有 → 取任职记录最早的（首次分配岗位就是这种情况）；
     * 有多个（脏数据）→ 只留最早的一个。
     *
     * <p>当前岗位：失效（离任 / 被删）时退回默认岗位，没有默认岗位再退回最早的在岗岗位。
     * 已经有一个有效当前岗位时不做任何改动 —— 管理员改默认岗位不该顺手把人踢到别的部门。
     *
     * <p>两个标记都处理完再重算冗余列：部门 / 公司 / 子公司的口径是当前登录岗位。
     */
    public void ensurePosts(Long userId) {
        if (userId == null) {
            return;
        }
        List<SysmUserPost> actives = activeRelations(userId);
        if (actives.isEmpty()) {
            // 一个岗位都不剩 —— 清掉 post_ids / 公司 / 子公司
            refreshUser(userId);
            return;
        }
        ensureSingleDefault(actives);
        // 默认标记刚变过，重新读一次再判断当前岗位的兜底来源
        ensureSingleCurrent(activeRelations(userId));
        refreshUser(userId);
    }

    private void ensureSingleDefault(List<SysmUserPost> actives) {
        List<Long> defaultIds = idsWithFlag(actives, SysmUserPost::getIsDefault);
        if (defaultIds.isEmpty()) {
            markDefault(actives.get(0).getId(), true);
        } else if (defaultIds.size() > 1) {
            // 脏数据兜底：只留最早的一条
            for (int i = 1; i < defaultIds.size(); i++) {
                markDefault(defaultIds.get(i), false);
            }
        }
    }

    private void ensureSingleCurrent(List<SysmUserPost> actives) {
        List<Long> currentIds = idsWithFlag(actives, SysmUserPost::getIsCurrent);
        if (currentIds.size() > 1) {
            for (int i = 1; i < currentIds.size(); i++) {
                markCurrent(currentIds.get(i), false);
            }
            return;
        }
        if (!currentIds.isEmpty()) {
            return;
        }
        Long fallbackId = actives.stream()
                .filter(relation -> Integer.valueOf(1).equals(relation.getIsDefault()))
                .map(SysmUserPost::getId)
                .findFirst()
                .orElse(actives.get(0).getId());
        markCurrent(fallbackId, true);
    }

    /**
     * 把某条任职记录设成默认岗位 —— 先清掉该用户其它默认标记，再置目标。
     *
     * <p>只动 {@code is_default}，<b>不改变当前登录岗位</b>：默认岗位是后台口径，
     * 用户正在用哪个岗位由 {@link #switchCurrentPost} 决定。
     *
     * <p>默认岗位只影响「用户管理列表的所属部门」这种后台展示口径；组织冗余（部门 / 公司 /
     * 子公司）按当前登录岗位算，所以这里重算一下不会有副作用，但也不会改变归属。
     *
     * <p>调用方负责保证 {@code userPostId} 属于该用户且处于在职状态。
     */
    public void switchDefaultPost(Long userId, Long userPostId) {
        if (userId == null || userPostId == null) {
            return;
        }
        userPostMapper.update(null, new LambdaUpdateWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId)
                .eq(SysmUserPost::getIsDefault, 1)
                .set(SysmUserPost::getIsDefault, 0));
        markDefault(userPostId, true);
        refreshUser(userId);
    }

    /**
     * 用户切换当前登录岗位 —— 只动 {@code is_current}，不动默认岗位。
     *
     * <p>部门 / 公司 / 子公司 / 岗位角色都按当前登录岗位算，所以切岗后要重算冗余列。
     *
     * <p>调用方负责保证 {@code userPostId} 属于该用户且处于在职状态。
     */
    public void switchCurrentPost(Long userId, Long userPostId) {
        if (userId == null || userPostId == null) {
            return;
        }
        userPostMapper.update(null, new LambdaUpdateWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId)
                .eq(SysmUserPost::getIsCurrent, 1)
                .set(SysmUserPost::getIsCurrent, 0));
        markCurrent(userPostId, true);
        refreshUser(userId);
    }

    /**
     * 清掉某条任职记录上的默认 / 当前标记 —— 记录离任或即将删除时用。
     *
     * <p>离任记录不该继续占着 {@code is_current}：先清干净，后续恢复在职时
     * 才不会跟别人抢「当前岗位」，也不会出现两个当前标记。
     */
    public void clearFlags(Long userPostId) {
        if (userPostId == null) {
            return;
        }
        userPostMapper.update(null, new LambdaUpdateWrapper<SysmUserPost>()
                .eq(SysmUserPost::getId, userPostId)
                .set(SysmUserPost::getIsDefault, 0)
                .set(SysmUserPost::getIsCurrent, 0));
    }

    private List<SysmUserPost> activeRelations(Long userId) {
        return userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .eq(SysmUserPost::getUserId, userId)
                .eq(SysmUserPost::getStatus, 1)
                .orderByAsc(SysmUserPost::getId));
    }

    private List<Long> idsWithFlag(List<SysmUserPost> relations, SFunction<SysmUserPost, Integer> column) {
        return relations.stream()
                .filter(relation -> Integer.valueOf(1).equals(column.apply(relation)))
                .map(SysmUserPost::getId)
                .toList();
    }

    private int markDefault(Long userPostId, boolean isDefault) {
        return markFlag(userPostId, SysmUserPost::getIsDefault, isDefault);
    }

    private int markCurrent(Long userPostId, boolean isCurrent) {
        return markFlag(userPostId, SysmUserPost::getIsCurrent, isCurrent);
    }

    private int markFlag(Long userPostId, SFunction<SysmUserPost, Integer> column, boolean value) {
        return userPostMapper.update(null, new LambdaUpdateWrapper<SysmUserPost>()
                .eq(SysmUserPost::getId, userPostId)
                .set(column, value ? 1 : 0));
    }

    /**
     * 从用户所属部门逐级上溯，找公司与子公司。
     *
     * <p>取的是<b>最近</b>的公司 / 子公司祖先：用户直接挂在子公司下时，
     * 子公司就是他自己的部门；用户挂在部门下时，子公司是他部门的上级。
     * 用户自己的部门就可能是公司或子公司，所以从自己这一层开始找。
     */
    private OrgIds resolveOrgIds(Long deptId, Map<Long, SysmDept> deptMap) {
        Long companyId = null;
        Long subsidiaryId = null;
        Set<Long> visited = new HashSet<>();
        Long currentId = deptId;
        while (currentId != null && !ROOT_PARENT_ID.equals(currentId) && visited.add(currentId)) {
            SysmDept dept = deptMap.get(currentId);
            if (dept == null) {
                break;
            }
            if (companyId == null && DEPT_TYPE_COMPANY.equals(dept.getDeptType())) {
                companyId = dept.getId();
            }
            if (subsidiaryId == null && DEPT_TYPE_SUBSIDIARY.equals(dept.getDeptType())) {
                subsidiaryId = dept.getId();
            }
            if (companyId != null && subsidiaryId != null) {
                break;
            }
            currentId = dept.getParentId() == null ? ROOT_PARENT_ID : dept.getParentId();
        }
        return new OrgIds(companyId, subsidiaryId);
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
     * 在职（status = 1）的任职记录：用户 id → 岗位 id 列表
     */
    private Map<Long, List<Long>> activePostIdsByUser(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<SysmUserPost> relations = userPostMapper.selectList(new LambdaQueryWrapper<SysmUserPost>()
                .in(SysmUserPost::getUserId, userIds)
                .eq(SysmUserPost::getStatus, 1)
                .orderByAsc(SysmUserPost::getPostId));
        Map<Long, List<Long>> result = new LinkedHashMap<>();
        for (SysmUserPost relation : relations) {
            result.computeIfAbsent(relation.getUserId(), k -> new ArrayList<>()).add(relation.getPostId());
        }
        return result;
    }

    /**
     * 额外角色绑定：用户 id → 角色 id 列表
     */
    private Map<Long, List<Long>> extraRoleIdsByUser(List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        List<SysmUserExtraRole> relations = userExtraRoleMapper.selectList(new LambdaQueryWrapper<SysmUserExtraRole>()
                .in(SysmUserExtraRole::getUserId, userIds)
                .orderByAsc(SysmUserExtraRole::getRoleId));
        Map<Long, List<Long>> result = new LinkedHashMap<>();
        for (SysmUserExtraRole relation : relations) {
            result.computeIfAbsent(relation.getUserId(), k -> new ArrayList<>()).add(relation.getRoleId());
        }
        return result;
    }

    /**
     * 公司 / 子公司 id
     */
    private record OrgIds(Long companyId, Long subsidiaryId) {
    }
}
