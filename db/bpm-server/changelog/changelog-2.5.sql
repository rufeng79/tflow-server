--liquibase formatted sql

--changeset abel:202612131150-1 labels:flow-category-en context:flow-category-en
--comment: 存量流程定义的分类改英文 —— 与 flow_category 字典取值保持一致，否则按 category 筛选匹配不到老流程

-- 与 sys-server 的 changelog-1.8 配对执行：字典取值改成 HR/Finance/Admin/Other 后，
-- 存量流程定义里还是中文值，不一起改的话新筛选条件查不到旧数据。
UPDATE bpm_flow_definition
SET category = CASE category
                   WHEN '人事' THEN 'HR'
                   WHEN '财务' THEN 'Finance'
                   WHEN '行政' THEN 'Admin'
                   WHEN '其他' THEN 'Other'
    END
WHERE category IN ('人事', '财务', '行政', '其他');

--rollback UPDATE bpm_flow_definition
--rollback SET category = CASE category
--rollback                    WHEN 'HR' THEN '人事'
--rollback                    WHEN 'Finance' THEN '财务'
--rollback                    WHEN 'Admin' THEN '行政'
--rollback                    WHEN 'Other' THEN '其他'
--rollback     END
--rollback WHERE category IN ('HR', 'Finance', 'Admin', 'Other');
