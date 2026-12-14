package com.tflow.app.bpm.server.mapper.sharding;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tflow.app.bpm.server.entity.BizTask;
import org.apache.ibatis.annotations.Param;

import java.util.Collection;

public interface BizTaskMapper extends BaseMapper<BizTask> {

    /**
     * 待认领任务：候选池里有我的那些任务。
     *
     * <p>候选编码来自登录时放进 JWT 的职务 / 职级 / 角色编码，不实时查人事表：
     * <ul>
     *   <li>候选类型 1（用户）→ 候选值 = 我的登录名</li>
     *   <li>候选类型 2（角色）→ 候选值 = 我持有的角色编码（职务带来的 + 直接授予的）</li>
     *   <li>候选类型 3（职务）→ 候选值 = 我持有的职务编码</li>
     *   <li>候选类型 4（职级）→ 候选值 = 我持有的职务等级（{@code position.pos_level}）</li>
     * </ul>
     *
     * <p>角色 / 职务 / 职级三类候选的编码形如 {@code 组织id:编码}（组织 id 是发起人所在的组织，
     * 见 {@link com.tflow.app.bpm.server.support.CandidateCodes}）。传进来的编码已经按
     * 「我的当前部门 / 顶级部门 / 公司（或子公司）」展开成同样的格式，
     * SQL 直接按值 IN 匹配，不再单独比对 {@code candidate_org_type} / {@code candidate_org_id}。
     *
     * <p>SQL 见 {@code resources/mapper/BizTaskMapper.xml}。
     */
    Page<BizTask> selectUnassignedTasks(Page<BizTask> page,
                                        @Param("username") String username,
                                        @Param("roleCodes") Collection<String> roleCodes,
                                        @Param("positionCodes") Collection<String> positionCodes,
                                        @Param("positionLevels") Collection<String> positionLevels,
                                        @Param("instanceIds") Collection<String> instanceIds);

    /**
     * 认领前置校验：当前用户在这个任务的候选池里有没有命中。
     *
     * <p>谓词与 {@link #selectUnassignedTasks} 共用 XML 里的
     * {@code claimableCandidateCondition}，两边口径必须一致 ——
     * 待认领列表能看见的任务，认领时一定校验通过；反过来也成立。
     *
     * @param taskId 任务 id（{@code bpm_ru_task.id}，不是 Flowable 的 taskId）
     * @return 命中的候选行数；0 表示不在候选范围（或任务压根没有候选行）
     */
    int countClaimableCandidates(@Param("taskId") Long taskId,
                                 @Param("username") String username,
                                 @Param("roleCodes") Collection<String> roleCodes,
                                 @Param("positionCodes") Collection<String> positionCodes,
                                 @Param("positionLevels") Collection<String> positionLevels);
}
