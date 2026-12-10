package com.tflow.app.bpm.server.mapper.sharding;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.tflow.app.bpm.server.dto.InstanceListQuery;
import com.tflow.app.bpm.server.entity.SysFlowInstance;
import com.tflow.function.mybatisplus.annot.DataPerm;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface SysFlowInstanceMapper extends BaseMapper<SysFlowInstance> {

    /**
     * 流程查询列表 —— 带数据权限的版本
     *
     * <p>数据权限的部门列用 {@code start_dept_id}（发起人所在部门，发起流程时写入的快照），
     * 「仅本人」用 {@code start_by}。范围是公司 / 子公司 / 顶级部门时，
     * 解析出来的是一整棵部门子树的 id 集合，落在这一个列上做 IN 即可。
     *
     * <p><b>SQL 在 XML 里：</b>条件里有「当前处理人」的 EXISTS 子查询，
     * 统一写在 {@code mapper/SysFlowInstanceMapper.xml}，这里只声明方法。
     *
     * <p><b>只给列表用：</b>详情 / 审批 / 待办这些按实例 id 的内部查询仍走
     * {@link BaseMapper} 的方法，不受数据权限影响 —— 否则「仅本人」的人一旦成为审批人，
     * 读别人发起的实例会直接查不到。
     *
     * <p>权限点 {@code bpm:data:instance} 没授给任何角色时按「未配置」放行，
     * 与其它模块的口径一致。
     */
    @DataPerm(permCode = "bpm:data:instance", deptColumn = "start_dept_id",
            userColumn = "start_by", table = "bpm_ru_flow_instance")
    Page<SysFlowInstance> selectPermittedPage(Page<SysFlowInstance> page,
                                              @Param("q") InstanceListQuery query);

    /**
     * 流程查询列表 —— 查历史表 {@code bpm_his_flow_instance}
     *
     * <p>归档把实例搬进历史表之后，热表里已经查不到那段时间的数据；两条 SQL
     * 共用同一段谓词（{@code <sql id="instancePredicates">}），只有 FROM 的表不同。
     *
     * <p>数据权限一样要生效 —— 冷表里也有 {@code start_dept_id} / {@code start_by}，
     * 所以注解里的 {@code table} 换成冷表名，避免「历史数据绕过数据权限」。
     */
    @DataPerm(permCode = "bpm:data:instance", deptColumn = "start_dept_id",
            userColumn = "start_by", table = "bpm_his_flow_instance")
    Page<SysFlowInstance> selectPermittedPageHis(Page<SysFlowInstance> page,
                                                 @Param("q") InstanceListQuery query);
}
