# BPM Activity 自建表设计

> **状态：已被 2026-11-22 的方案取代。** 实际落地的是
> `db/bpm-server/changelog/changelog-0.7.sql`：`biz_task` 加 `form_key` / `variables` / `operations`，
> 新建 `biz_activity`（Flowable 引擎事件写入）。本文档只作为背景与备选思路留档，字段名以 changelog-0.7 为准。

> 目标：不依赖 Flowable 的 `ACT_HI_ACTINST` / `ACT_RU_ACTINST`，用自己两张表把「流程里每个 activity」
> 从定义到执行都存下来：定义态存全类型节点快照，运行态存每一次进入节点的轨迹。

---

## 1. 现状盘点（为什么要新表）

| 位置 | 现状 | 问题 |
|------|------|------|
| `BpmnNodeParser#collect` | 只处理 `UserTask`（`SubProcess` 只当容器递归） | `startEvent` / `endEvent` / `serviceTask` / `exclusiveGateway` / `parallelGateway` / `callActivity` / 子流程本身 **全部没有落库** |
| `bpmn_process_def_node` | userTask 的审批配置表（assignee、会签、formKey、extension_json、驳回控制） | 只有 userTask；`node_id` 和 `node_key` 存的都是 `userTask.getId()`，两列重复 |
| `biz_task` | 任务投影（待办 / 已办 / 候选池） | 只有 userTask，且是「人的工作」视角，不是「流程轨迹」视角 |
| `RuntimeServiceImpl#listCompletedNodeIds`（约 893 行） | 直接查 `ACT_HI_ACTINST` | 历史等级一关（`none`）功能就废；只能拿到 Flowable 认为的节点，业务侧不可控 |
| `RuntimeServiceImpl#buildNodeHistories`（约 538 行） | 启动节点 + `biz_task` 已完成，变量快照查 `ACT_HI_VARINST` | 网关 / 服务任务在时间线上完全不可见；仍有 Flowable 历史表依赖 |

结论：**定义态缺「全类型节点 + 容器层级」，运行态缺「每个实例的节点轨迹」**。这两件事正好是两张表。

---

## 2. 设计边界

- **不改** `biz_task` / `biz_task_candidate` / `bpmn_process_def_node` / `bpmn_node_candidate` / `sys_flow_*`。
  待办列表、候选池、审批写回继续走 `biz_task`，本次不动一行代码。
- 新增两张表，职责单一：
  - `bpmn_process_def_activity` —— **定义态**：某版本 BPMN 里全部 activity 的快照（部署时写一次）。
  - `biz_activity_instance` —— **运行态**：某实例每一次进入某个 activity 的一行（事件驱动 write-through）。
- 一张可选表 `bpmn_process_def_sequence` —— 连线（流程图「已走路径」高亮 / 分支条件展示时才需要）。
- 与 `biz_task` 的分工：`biz_task` 回答「谁要处理什么」（人的工作），`biz_activity_instance` 回答
  「流程走到哪、走了多久、谁经手」。userTask 两边各一行，靠 `biz_task_id` 串起来，不重复存审批详情。

---

## 3. 表设计

### 3.1 定义态：`bpmn_process_def_activity`

```sql
--liquibase formatted sql

--changeset abel:202611221400-1 labels:bpm-activity-def context:bpm-activity-def
--comment: 流程定义 - 全部 activity 快照（含事件 / 网关 / 服务任务 / 子流程，不再只存 userTask）

CREATE TABLE bpmn_process_def_activity
(
    id                BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id         BIGINT       NOT NULL COMMENT '租户ID',
    proc_def_id       VARCHAR(128) NOT NULL COMMENT 'Flowable 流程定义id（带版本）',
    proc_def_key      VARCHAR(128) NOT NULL COMMENT '流程定义key（业务 flowKey）',
    proc_def_version  INT          NOT NULL COMMENT '流程版本号',
    flow_version_id   BIGINT       NULL COMMENT 'sys_flow_version.id，和业务版本对齐用',
    element_id        VARCHAR(128) NOT NULL COMMENT 'BPMN 元素id = Flowable activityId，运行态对齐靠它',
    element_name      VARCHAR(255) NOT NULL COMMENT '元素名称，XML 上没写 name 时用 element_id 兜底',
    element_type      VARCHAR(32)  NOT NULL COMMENT 'BPMN 原始类型：startEvent/userTask/serviceTask/exclusiveGateway/parallelGateway/subProcess/endEvent…',
    element_category  VARCHAR(16)  NOT NULL COMMENT '归类：event 事件 / task 任务 / gateway 网关 / container 容器',
    parent_element_id VARCHAR(128) NULL COMMENT '父容器元素id（子流程内的节点），顶层为 NULL',
    scope_depth       TINYINT      NOT NULL DEFAULT 0 COMMENT '嵌套层级，顶层 0',
    order_no          INT          NOT NULL DEFAULT 0 COMMENT '同层解析顺序，流程图横向排序用',
    create_time       DATETIME              DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',

    UNIQUE KEY uk_tenant_proc_element (tenant_id, proc_def_id, element_id),
    INDEX idx_tenant_proc_key (tenant_id, proc_def_key, proc_def_version),
    INDEX idx_tenant_element_type (tenant_id, element_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='流程定义 - activity 快照（全类型节点）';

--rollback DROP TABLE IF EXISTS bpmn_process_def_activity;
```

字段取舍：

- **只要 `element_id`，不要再搞 `node_key`**。BPMN 里元素 id 就是 Flowable 的 `activityId`，也是
  `taskDefinitionKey`，一列到底；现有 `bpmn_process_def_node` 的 `node_id` / `node_key` 双列是历史包袱，新表不重复。
- **`element_category` 单独冗余**，因为按类型过滤是高频查询（时间线要不要显示网关），
  字符串枚举 `element_type` 做 range 查询难受，用 4 值归类更省索引。
- **审批人配置不进来**。`assignee_type` / 会签 / 候选池 / 按钮仍留在 `bpmn_process_def_node`，
  两张表按 `(proc_def_id, element_id)` 一一对应。合并成一张表是长期方向，但会动 `BizTaskWriter`
  的 `findNode()`，这一版不做。

### 3.2 运行态：`biz_activity_instance`

```sql
--changeset abel:202611221400-2 labels:biz-activity-instance context:biz-activity-instance
--comment: 流程运行 - activity 执行轨迹（每个实例每进入一次节点一行，替代对 ACT_HI_ACTINST 的依赖）

CREATE TABLE biz_activity_instance
(
    id                BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键（同一实例内自增顺序 = 进入顺序）',
    tenant_id         BIGINT       NOT NULL COMMENT '租户ID',

    flow_proc_inst_id VARCHAR(64)  NOT NULL COMMENT '流程实例id（Flowable，不带 PROC- 前缀）',
    flow_def_id       VARCHAR(128) NOT NULL COMMENT '流程定义id（Flowable procDefId，带版本）',
    flow_def_key      VARCHAR(64)  NULL COMMENT '流程定义key（业务 flowKey）',
    flow_version_id   BIGINT       NULL COMMENT 'sys_flow_version.id',

    def_activity_id   BIGINT       NULL COMMENT 'bpmn_process_def_activity.id；老版本没补快照时为 NULL',
    element_id        VARCHAR(128) NOT NULL COMMENT 'BPMN 元素id（快照）',
    element_name      VARCHAR(255) NOT NULL COMMENT '元素名称（快照）',
    element_type      VARCHAR(32)  NOT NULL COMMENT 'BPMN 类型（快照）',
    element_category  VARCHAR(16)  NOT NULL COMMENT '归类（快照）：event/task/gateway/container',
    parent_element_id VARCHAR(128) NULL COMMENT '所在容器元素id（子流程 / 多实例体），顶层 NULL',

    execution_id      VARCHAR(64)  NULL COMMENT 'Flowable executionId，并行分支追溯用',
    task_id           VARCHAR(64)  NULL COMMENT 'Flowable taskId（仅 userTask）',
    biz_task_id       BIGINT       NULL COMMENT 'biz_task.id（仅 userTask），审批结果 / 备注从那边取',

    visit_no          INT          NOT NULL DEFAULT 1 COMMENT '同一 element 第几次进入，驳回 / 退回重走时递增',
    mi_index          INT          NOT NULL DEFAULT 0 COMMENT '多实例（会签）内序号，0 起；非多实例为 0',
    mi_total          INT          NULL COMMENT '多实例总数（会签进度 n/m），非多实例为 NULL',

    status            TINYINT      NOT NULL COMMENT '0 进行中 / 1 已完成 / 2 已取消（终止、撤回、驳回后剩余会签）',
    assignee          VARCHAR(64)  NULL COMMENT '处理人 username（仅 userTask）',
    action            VARCHAR(32)  NULL COMMENT '处理动作：pass / reject / return（仅 userTask）',

    start_time        DATETIME     NOT NULL COMMENT '进入节点时间',
    end_time          DATETIME     NULL COMMENT '离开节点时间（进行中为 NULL）',
    duration_ms       BIGINT       NULL COMMENT '耗时毫秒，统计节点瓶颈用',

    business_key      VARCHAR(128) NULL COMMENT '业务单据key（冗余，按单据查轨迹）',
    business_type     VARCHAR(64)  NULL COMMENT '业务类型（冗余）',

    UNIQUE KEY uk_activity_visit (tenant_id, flow_proc_inst_id, element_id, visit_no, mi_index),
    INDEX idx_proc_trace (tenant_id, flow_proc_inst_id, start_time, id),
    INDEX idx_business (tenant_id, business_key),
    INDEX idx_activity_element_status (tenant_id, element_id, status),
    INDEX idx_activity_biz_task (tenant_id, biz_task_id),
    INDEX idx_activity_assignee (tenant_id, assignee, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='流程运行 - activity 执行轨迹';

--rollback DROP TABLE IF EXISTS biz_activity_instance;
```

关键设计点：

1. **`element_name` / `element_type` 必须快照，不能只靠 `def_activity_id` 关联查。**
   `BpmnNodeConfigWriter#deleteByVersion` 会在同业务版本重新部署时把旧节点配置删掉，
   定义表跟着删的话，历史轨迹就展示不出节点名了。轨迹表自带快照，定义表怎么重建都不影响历史。
2. **`visit_no` + `mi_index` 解决「一个节点多行」。**
   - 会签：同一 `element_id` 并行 5 个人，5 行，`mi_index` 0..4，`mi_total` 5。
   - 驳回 / 退回重走：同一 `element_id` 第二次进来 `visit_no=2`。
   - 唯一键 `(tenant_id, flow_proc_inst_id, element_id, visit_no, mi_index)` 就是「一次进入」的身份。
3. **审批详情不进来**（`remark` / 表单数据 / 变量快照）。`action` 只存动作码，够画时间线；
   要详情时 `biz_task_id` join 过去，或者继续查 Flowable 变量（保持你现在的做法）。
   想彻底脱离 Flowable 再补 `form_data_json` 列，属于第二阶段。
4. **`duration_ms` 冗余**。节点耗时排行直接 `avg(duration_ms)`，不用每次算 `TIMESTAMPDIFF`，
   也避免时区 / 函数差异。
5. **不建外键**，和 `biz_task` 一致（跨表 join 靠索引，删实例时由应用层按 `flow_proc_inst_id` 清）。

### 3.3 可选：`bpmn_process_def_sequence`（连线）

只有要做「流程图已走路径高亮」或者展示分支条件时才需要：

```sql
--changeset abel:202611221400-3 labels:bpm-activity-sequence context:bpm-activity-sequence
--comment: 流程定义 - 连线快照（流程图已走路径高亮 / 分支条件展示用）

CREATE TABLE bpmn_process_def_sequence
(
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY COMMENT '主键',
    tenant_id          BIGINT       NOT NULL COMMENT '租户ID',
    proc_def_id        VARCHAR(128) NOT NULL COMMENT 'Flowable 流程定义id（带版本）',
    element_id         VARCHAR(128) NOT NULL COMMENT '连线自身的 BPMN 元素id',
    source_element_id  VARCHAR(128) NOT NULL COMMENT '起点元素id',
    target_element_id  VARCHAR(128) NOT NULL COMMENT '终点元素id',
    element_name       VARCHAR(255) NULL COMMENT '连线名称（分支名）',
    condition_expr     VARCHAR(512) NULL COMMENT '条件表达式 ${amount > 1000}',
    is_default         TINYINT      NOT NULL DEFAULT 0 COMMENT '是否默认分支',
    order_no           INT          NOT NULL DEFAULT 0 COMMENT '同起点上的顺序',

    UNIQUE KEY uk_tenant_proc_flow (tenant_id, proc_def_id, element_id),
    INDEX idx_tenant_flow_source (tenant_id, proc_def_id, source_element_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='流程定义 - 连线快照';

--rollback DROP TABLE IF EXISTS bpmn_process_def_sequence;
```

---

## 4. 表关系

```
sys_flow_definition ──1:n── sys_flow_version ──1:n── sys_form
                                   │
                                   │ (proc_def_id + version)
                                   ▼
                    bpmn_process_def_activity  ←──1:1──  bpmn_process_def_node(userTask 审批配置)
                                   │
                                   │ def_activity_id
                                   ▼
sys_flow_instance ───1:n──→ biz_activity_instance ←──1:1──→ biz_task(userTask)
                                   │                              │
                                   └── biz_task_id ───────────────┘
```

---

## 5. 写入路径

### 5.1 定义态（部署时）

新增 `BpmnActivityConfigWriter`，在 `BpmnNodeConfigWriter.write()` 同一个部署流程里调用：

- 从 `BpmnModel` 递归遍历 `getFlowElements()`，**不再只认 `UserTask`**：
  `StartEvent` / `EndEvent` / `UserTask` / `ServiceTask` / `ScriptTask` / `ExclusiveGateway` /
  `ParallelGateway` / `InclusiveGateway` / `CallActivity` / `SubProcess` 全收，`SubProcess` 递归进去继续收。
- `element_category` 映射：`*Event` → `event`，`*Task` → `task`，`*Gateway` → `gateway`，`SubProcess` → `container`。
- `parent_element_id` / `scope_depth`：递归时带上下文，子流程里的节点挂到子流程 id 上。
- 重部署同版本：先按 `(proc_def_key, proc_def_version)` 删旧快照，和 `deleteByVersion` 一致。
- **存量补数据**：写个一次性 `Runner`，遍历 `ACT_RE_PROCDEF`（按 key 取每个 key 的全部版本，或只取最新）
  → `repositoryService.getBpmnModel` → 重新写快照。没补的老流程 `def_activity_id` 为 NULL，
  但轨迹表自带快照字段，展示不受影响。

### 5.2 运行态（事件驱动）

新增 `ActivityInstanceEventListener`（引擎级，注册方式和 `BizTaskEventListener` 一样，
在 `BizTaskEngineConfigurer#configure` 里一起 `listeners.add(...)`），外加 `ActivityInstanceWriter` 写库：

| Flowable 事件 | 动作 |
|---|---|
| `ACTIVITY_STARTED` | insert：`status=0`、`start_time` 取事件时间、`visit_no = 同实例同 element 的 max+1`、`mi_index = 同实例同 element 且 status=0 的已有条数`、`mi_total` 从变量 `nrOfInstances` 取（取不到就 NULL） |
| `ACTIVITY_COMPLETED` | update：`status=1`、`end_time`、`duration_ms` |
| `ACTIVITY_CANCELLED` | update：`status=2`、`end_time`、`duration_ms` |
| `TASK_CREATED` | update：`task_id` / `biz_task_id` / `assignee`（复用 `BizTaskWriter#onTaskCreated` 已有的写入时机，在同一监听器里补一行 update） |
| `TASK_COMPLETED` | update：`action`（`pass`/`reject`/`return`，取自 `complete()` 的 `action` 变量，和 `BizTaskWriter` 同一取值逻辑） |
| `PROCESS_COMPLETED` / 终止 / 撤回 | `update ... set status=2, end_time=now() where flow_proc_inst_id=? and status=0`，收尾残留的进行中行 |

异常策略**和 `BizTaskWriter` 保持一致**：`isFailOnException()` 返回 `false`，
写库包 `try/catch` 打 `log.error`。轨迹写失败不该让流程挂掉，但要留日志能兜。

> 关于「一次进入」的标识：优先用 `(element_id, visit_no, mi_index)` 这套自有组合键，
> 因为 Flowable 的 `activityInstanceId`（`Task_1:1` 这种）在事件回调里拿到的方式各版本不一致。
> 并行会签的 `ACTIVITY_STARTED` 在引擎单线程内是串行触发的，`count(status=0)` 取 `mi_index` 可靠；
> 万一撞唯一键，兜底方案是把 `execution_id` 纳入唯一键。

---

## 6. 这套表能直接支持的查询

```sql
-- 1) 流程时间线（替代 ACT_HI_ACTINST）
SELECT element_name, element_type, element_category, status, assignee, action,
       start_time, end_time, duration_ms
FROM biz_activity_instance
WHERE tenant_id = ? AND flow_proc_inst_id = ?
ORDER BY start_time, id;

-- 2) 流程图「已走过的节点」高亮
SELECT DISTINCT element_id
FROM biz_activity_instance
WHERE tenant_id = ? AND flow_proc_inst_id = ? AND status = 1;

-- 3) 节点瓶颈排行（哪个审批环节最慢）
SELECT element_id, element_name, COUNT(*) cnt, AVG(duration_ms) avg_ms, MAX(duration_ms) max_ms
FROM biz_activity_instance
WHERE tenant_id = ? AND flow_def_key = ? AND status = 1 AND element_category = 'task'
GROUP BY element_id, element_name
ORDER BY avg_ms DESC;

-- 4) 会签进度（当前节点 3/5 已处理）
SELECT element_id, element_name, mi_total,
       SUM(CASE WHEN status = 1 THEN 1 ELSE 0 END) done_cnt
FROM biz_activity_instance
WHERE tenant_id = ? AND flow_proc_inst_id = ? AND status IN (0, 1) AND mi_total IS NOT NULL
GROUP BY element_id, element_name, mi_total;

-- 5) 某张单据完整轨迹（跨实例，含被驳回重发）
SELECT flow_proc_inst_id, element_name, assignee, action, start_time
FROM biz_activity_instance
WHERE tenant_id = ? AND business_key = ?
ORDER BY start_time, id;
```

---

## 7. 落地清单

| 类型 | 文件 | 说明 |
|---|---|---|
| 新增 | `db/bpm-server/changelog/changelog-0.7.sql` | 上面三段 changeset（含 rollback） |
| 新增 | `entity/BpmnProcessDefActivity.java` + `mapper/` | `@TableName("bpmn_process_def_activity")`，`tenantId` 用 `@TableField(fill = INSERT)` |
| 新增 | `entity/BizActivityInstance.java` + `mapper/` | 同上，注意 `startTime` 等 camelCase 自动映射 |
| 新增 | `support/BpmnActivityConfigWriter.java` | 全类型节点解析 + 写快照 + 按版本清旧 |
| 新增 | `support/ActivityInstanceWriter.java` | 事件 → 轨迹行的写库逻辑 |
| 新增 | `support/ActivityInstanceEventListener.java` | 引擎事件监听，`isFailOnException() = false` |
| 改 | `support/BizTaskEngineConfigurer.java` | `configure` 里多 add 一个监听器（现在是读旧列表再 add，安全） |
| 改（可选） | `service/impl/RuntimeServiceImpl.java` | `listCompletedNodeIds` / `buildNodeHistories` 改查 `biz_activity_instance`；变量快照仍走 Flowable 或改存 `form_data_json` |
| 新增（一次性） | `support/ActivitySnapshotRepairRunner.java` | 存量已部署流程补定义快照 |

---

## 8. 风险与待定

1. **历史等级**：现在 `RuntimeServiceImpl` 还有两处读 Flowable 历史表（节点轨迹 893 行、变量快照 608 行）。
   这张表能替掉前者；后者（节点提交时的变量快照）要彻底脱钩得加 `form_data_json` 列。建议第二阶段再说。
2. **表体积**：一行 = 一次节点进入。一个实例 10 个节点 × 1 万实例/月 = 10 万行/月，可控；
   但网关也记会放大 2~3 倍。嫌大就监听时跳过 `element_category = 'gateway'`（配置开关），
   或者完结 90 天后归档到 `biz_activity_instance_his`。
3. **命名待定**：运行态用 `biz_activity_instance`（和 `biz_task` 一族）还是 `sys_flow_activity`
   （和 `sys_flow_instance` 一族，语义上更像流程镜像）。我倾向 `biz_activity_instance`：
   它和 `biz_task` 是同一层投影，`sys_` 留给「流程主数据」。
4. **要不要合并 `bpmn_process_def_node`**：长期看审批配置应该并进 `bpmn_process_def_activity`
   （一个节点一行，不再按类型分表）。但会改 `BpmnNodeConfigWriter` / `BizTaskWriter#findNode`，
   这一版不动，先让两张表 1:1 跑起来。
5. **并行分支的 `visit_no`**：极少数情况（异步任务多线程操作同一实例）下 `max+1` 可能撞唯一键，
   兜底是把 `execution_id` 加进唯一键。
