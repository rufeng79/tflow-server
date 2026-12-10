package com.tflow.app.sys.server.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.tflow.app.sys.api.dto.DeptTreeItem;
import com.tflow.app.sys.server.entity.SysmDept;
import com.tflow.app.sys.server.mapper.SysmDeptMapper;
import com.tflow.function.cache.api.ICache;
import com.tflow.function.common.context.TenantContextHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 部门树的缓存 —— 按租户存整棵树的扁平列表（{@code id / parentId / deptType}）。
 *
 * <p><b>为什么缓存整棵树：</b>数据权限要把「公司 / 子公司 / 顶级部门 / 本部门」展开成
 * 「该节点及其所有下级的部门 id」，候选人圈选也要按部门回溯组织链。这些计算都只需要
 * 父子关系，但每次查库都是「部门表全表扫描 + 内存拼树」；部门是低频变更、高频读取的数据，
 * 缓存在 Redis 里最划算。
 *
 * <p><b>存储结构：</b>
 * <pre>
 * key   = sys-server:dept-tree:{tenantId}
 * value = 扁平节点数组的 JSON（按 sort / id 排好序）
 * </pre>
 *
 * <p><b>失效：</b>部门增删改 / 导入之后调用 {@link #evictAfterCommit()} ——
 * 事务提交后再删，避免提交前被别的线程读回来又写进缓存。TTL 30 分钟兜底。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SysmDeptCache {

    private static final String KEY_PREFIX = "sys-server:dept-tree:";

    private static final String LOCK_SUFFIX = ":lock";

    private static final long CACHE_TTL_MINUTES = 30;

    private static final long LOCK_WAIT_SECONDS = 3;

    private static final long LOCK_LEASE_SECONDS = 10;

    private static final TypeReference<List<DeptTreeItem>> TREE_TYPE = new TypeReference<>() {
    };

    private final ICache cache;
    private final RedissonClient redissonClient;
    private final SysmDeptMapper deptMapper;
    private final JsonMapper jsonMapper;

    /**
     * 整棵部门树（扁平、已排序）；拿不到租户上下文时直接查库
     */
    public List<DeptTreeItem> list() {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            return loadFromDb();
        }
        String key = key(tenantId);
        List<DeptTreeItem> cached = readCache(key);
        if (cached != null) {
            return cached;
        }

        RLock lock = redissonClient.getLock(key + LOCK_SUFFIX);
        boolean locked = false;
        try {
            locked = lock.tryLock(LOCK_WAIT_SECONDS, LOCK_LEASE_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            if (locked) {
                // 双重检查：等锁期间可能已经被别的实例填好了
                List<DeptTreeItem> filled = readCache(key);
                if (filled != null) {
                    return filled;
                }
            }
            List<DeptTreeItem> tree = loadFromDb();
            if (locked) {
                writeCache(key, tree);
            }
            return tree;
        } finally {
            if (locked) {
                try {
                    if (lock.isHeldByCurrentThread()) {
                        lock.unlock();
                    }
                } catch (IllegalMonitorStateException e) {
                    log.debug("部门树缓存锁租期已过，跳过解锁: key={}", key);
                }
            }
        }
    }

    /**
     * 当前租户的部门树缓存失效
     *
     * <p>有事务时挂到 afterCommit：提交前就删的话，别的请求会把旧数据又读回来写进缓存。
     */
    public void evictAfterCommit() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict();
                }
            });
            return;
        }
        evict();
    }

    /**
     * 立即失效
     */
    public void evict() {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            return;
        }
        cache.del(key(tenantId));
        log.debug("已清理租户 {} 的部门树缓存", tenantId);
    }

    /**
     * 查库并转成扁平节点（排序与部门管理页保持一致的 {@code sort, id}）
     */
    private List<DeptTreeItem> loadFromDb() {
        List<SysmDept> depts = deptMapper.selectList(new LambdaQueryWrapper<SysmDept>()
                .orderByAsc(SysmDept::getSort)
                .orderByAsc(SysmDept::getId));
        List<DeptTreeItem> items = new ArrayList<>(depts.size());
        for (SysmDept dept : depts) {
            DeptTreeItem item = new DeptTreeItem();
            item.setId(dept.getId());
            // 顶级部门的 parent_id 可能是 null 也可能是 0，统一成 0，调用方不用判两种
            item.setParentId(dept.getParentId() == null ? 0L : dept.getParentId());
            item.setDeptName(dept.getDeptName());
            item.setDeptCode(dept.getDeptCode());
            item.setDeptType(dept.getDeptType());
            item.setSort(dept.getSort());
            items.add(item);
        }
        return List.copyOf(items);
    }

    private List<DeptTreeItem> readCache(String key) {
        String raw = cache.get(key);
        if (raw == null) {
            return null;
        }
        try {
            List<DeptTreeItem> items = jsonMapper.readValue(raw, TREE_TYPE);
            return items == null ? List.of() : List.copyOf(items);
        } catch (JacksonException e) {
            log.warn("部门树缓存解析失败，按未命中处理: key={}", key, e);
            return null;
        }
    }

    private void writeCache(String key, List<DeptTreeItem> tree) {
        try {
            cache.setEx(key, jsonMapper.writeValueAsString(tree), CACHE_TTL_MINUTES, TimeUnit.MINUTES);
        } catch (JacksonException e) {
            log.warn("部门树缓存写入失败: key={}", key, e);
        }
    }

    private String key(Long tenantId) {
        return KEY_PREFIX + tenantId;
    }

    /**
     * 部门 id 集合的全部下级（含自身），按部门树逐层展开
     *
     * @param rootIds 起点（通常是范围对应的公司 / 子公司 / 顶级部门）
     * @return 去重后的部门 id；入参为空时返回空集合
     */
    public Set<Long> descendants(Set<Long> rootIds) {
        Set<Long> result = new LinkedHashSet<>();
        if (rootIds == null || rootIds.isEmpty()) {
            return result;
        }
        List<DeptTreeItem> tree = list();
        java.util.Map<Long, List<Long>> childrenByParent = new java.util.HashMap<>();
        for (DeptTreeItem item : tree) {
            if (item.getId() == null) {
                continue;
            }
            Long parentId = item.getParentId() == null ? 0L : item.getParentId();
            childrenByParent.computeIfAbsent(parentId, key -> new ArrayList<>()).add(item.getId());
        }
        for (Long rootId : rootIds) {
            if (rootId == null) {
                continue;
            }
            java.util.Deque<Long> stack = new java.util.ArrayDeque<>();
            stack.push(rootId);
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
        }
        return result;
    }
}
