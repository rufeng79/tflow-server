package com.tflow.template.${appNameCombination}.server.demo.dto;

import com.tflow.function.mybatisplus.bo.DataPermRule;
import lombok.Data;

import java.util.List;
import java.util.Set;

/**
 * 「我是谁 + 我的数据范围」—— 权限自检页的数据源。
 *
 * <p>真实业务里通常不需要这个接口，这里单独做一个是为了让示例「看得见」：
 * 四个层级的权限里，只有数据权限的结果是隐形的（它藏在 SQL 的 WHERE 里），
 * 不给个入口很难判断「是我没权限，还是库里本来就没数据」。
 */
@Data
public class PermissionProfileResponse {

    private Long userId;

    private String username;

    private Long tenantId;

    private Long companyId;

    private Long subsidiaryId;

    private Long topDeptId;

    private Long deptId;

    private Long currentPostId;

    /**
     * 当前岗位带来的角色，格式 {@code 角色id:范围:部门id,部门id}
     */
    private Set<String> postRoleCodes;

    /**
     * 额外授予的角色，格式同上（优先级高于岗位角色）
     */
    private Set<String> userRoleCodes;

    /**
     * 数据权限解析结果；{@code null} 表示「没配 → 不过滤」
     */
    private DataScope dataScope;

    /**
     * 数据范围
     */
    @Data
    public static class DataScope {

        /**
         * SELF / DEPT / TOP_DEPT / SUBSIDIARY / COMPANY
         */
        private String level;

        /**
         * 部门范围（{@code level = SELF} 时为空）
         */
        private List<Long> deptIds;

        /**
         * 用户范围（仅 {@code level = SELF} 时有值）
         */
        private Long userId;

        public static DataScope of(DataPermRule rule) {
            DataScope scope = new DataScope();
            scope.setLevel(rule.level().name());
            scope.setDeptIds(rule.deptIds());
            scope.setUserId(rule.userId());
            return scope;
        }
    }
}
