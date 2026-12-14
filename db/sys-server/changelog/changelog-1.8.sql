--liquibase formatted sql

--changeset abel:202612131150-1 labels:flow-category-en context:flow-category-en
--comment: 流程分类字典取值英文化 —— 仅改 item_value，展示用的 item_label 保留中文

-- 字典里存的取值（item_value）就是业务表 bpm_flow_definition.category 里落的值。
-- 改成英文后，前端按 category 筛选时传英文值即可；IT 本来就是英文，不用动。
UPDATE sys_server.sys_dict_item
SET item_value = CASE item_value
                     WHEN '人事' THEN 'HR'
                     WHEN '财务' THEN 'Finance'
                     WHEN '行政' THEN 'Admin'
                     WHEN '其他' THEN 'Other'
    END,
    update_time = NOW()
WHERE dict_code = 'flow_category'
  AND item_value IN ('人事', '财务', '行政', '其他');

--rollback UPDATE sys_server.sys_dict_item
--rollback SET item_value = CASE item_value
--rollback                      WHEN 'HR' THEN '人事'
--rollback                      WHEN 'Finance' THEN '财务'
--rollback                      WHEN 'Admin' THEN '行政'
--rollback                      WHEN 'Other' THEN '其他'
--rollback     END,
--rollback     update_time = NOW()
--rollback WHERE dict_code = 'flow_category'
--rollback   AND item_value IN ('HR', 'Finance', 'Admin', 'Other');
